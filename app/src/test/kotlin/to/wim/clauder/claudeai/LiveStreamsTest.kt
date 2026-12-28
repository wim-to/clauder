package to.wim.clauder.claudeai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

class LiveStreamsTest {
    private fun row(key: String, projectId: String? = null) =
        TaskList(key, "t", null, SessionState.Running, 0, "2026-12-02T12:00:00Z", emptyList(), projectId = projectId)

    @Test
    fun `threads listen on their project's stream, plain sessions on their own`() {
        val paths = LiveStreams.paths(
            listOf(
                row("claudeai:cmsg_1", "chan_1"),
                row("claudeai:cmsg_2", "chan_1"),
                row("claudeai:session:session_P"),
                row("other"),
            ),
        )
        assertEquals(
            listOf(ClaudeAi.Paths.channelStream("chan_1"), ClaudeAi.Paths.sessionEventStream("session_P")),
            paths,
        )
    }

    @Test
    fun `reads the event name from either line form`() {
        assertEquals("session_activity", LiveStreams.eventName("event: session_activity"))
        assertEquals("channel_message", LiveStreams.eventName("data: {\"type\":\"channel_message\"}\r"))
        assertEquals("thread_resolved", LiveStreams.eventName("data: {\"event_type\":\"thread_resolved\"}"))
        assertNull(LiveStreams.eventName("data: {\"thread_root_id\":\"cmsg_1\"}"))
        assertNull(LiveStreams.eventName(": keep-alive"))
        assertNull(LiveStreams.eventName("data: ping"))
        assertNull(LiveStreams.eventName(""))
    }

    @Test
    fun `only status events start a read`() {
        val project = LiveStreams.eventsFor(ClaudeAi.Paths.channelStream("chan_1"))
        listOf("thread_starting", "thread_session_bound", "channel_message_updated", "thread_resolved", "session_activity", "channel_message")
            .forEach { assertTrue(it, it in project) }
        assertFalse("session_partial_reply" in project)
        assertFalse("session_recent_tools" in project)
        val session = LiveStreams.eventsFor(ClaudeAi.Paths.sessionEventStream("session_P"))
        assertEquals(setOf("session_update"), session)
    }

    @Test
    fun `project streams start at the tail`() {
        assertEquals("v1/code/channels/chan_1/messages/stream?from=tail", ClaudeAi.Paths.channelStream("chan_1"))
    }

    @Test
    fun `a dropped stream waits longer each time, up to a minute`() {
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L), (1..7).map { LiveStreams.backoff(it) })
    }

    @Test
    fun `an open stream reads every few minutes, none every 15 seconds`() {
        assertEquals(3 * 60_000L, LiveStreams.readEvery(connected = true, screenOn = true))
        assertEquals(15_000L, LiveStreams.readEvery(connected = false, screenOn = true))
        // With the screen off nobody is looking: fewer reads, but never slower than with streams.
        assertEquals(3 * 60_000L, LiveStreams.readEvery(connected = true, screenOn = false))
        assertEquals(60_000L, LiveStreams.readEvery(connected = false, screenOn = false))
        assertEquals(4_000L, LiveStreams.minGap(screenOn = true))
        assertEquals(10_000L, LiveStreams.minGap(screenOn = false))
    }

    /** Each path opens (or not) and sends [events] with a small pause, then stays open. */
    private fun calls(events: Map<String, List<String>>, opens: Set<String> = events.keys) = object : ClaudeAiCalls {
        override var organization: String? = null
        val opened = mutableListOf<String>()
        override suspend fun get(path: String) = CallResult(404, "")
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        override suspend fun listen(path: String, onOpen: () -> Unit, onEvent: (String) -> Unit) {
            synchronized(opened) { opened += path }
            if (path !in opens) return
            onOpen()
            events[path].orEmpty().forEach {
                delay(10)
                onEvent(it)
            }
            delay(60_000)
        }
    }

    @Test
    fun `a status event ends the wait, other events don't`() = runBlocking {
        val calls = calls(mapOf("v1/code/channels/a/messages/stream?from=tail" to listOf("session_partial_reply", "thread_resolved")))
        val scope = CoroutineScope(Dispatchers.Default)
        val listener = LiveListener(calls, scope)
        listener.follow(listOf("v1/code/channels/a/messages/stream?from=tail"))
        assertTrue(listener.awaitChange(5_000))
        assertTrue(listener.connected)
        listener.close()
        scope.cancel()
    }

    @Test
    fun `tool calls on a session stream don't start a read`() = runBlocking {
        val path = ClaudeAi.Paths.sessionEventStream("session_P")
        val scope = CoroutineScope(Dispatchers.Default)
        val listener = LiveListener(calls(mapOf(path to listOf("client_event", "ephemeral_event"))), scope)
        listener.follow(listOf(path))
        assertFalse(listener.awaitChange(300))
        listener.close()
        scope.cancel()
    }

    @Test
    fun `a stream that won't open is not connected and is tried again`() = runBlocking {
        val calls = calls(mapOf("v1/code/channels/a/messages/stream?from=tail" to emptyList()), opens = emptySet())
        val scope = CoroutineScope(Dispatchers.Default)
        val listener = LiveListener(calls, scope)
        listener.follow(listOf("v1/code/channels/a/messages/stream?from=tail"))
        assertFalse(listener.awaitChange(2_500))
        assertFalse(listener.connected)
        assertEquals(2, synchronized(calls.opened) { calls.opened.size })
        listener.close()
        scope.cancel()
    }

    @Test
    fun `one open stream of two is not enough to read less often`() = runBlocking {
        val a = "v1/code/channels/a/messages/stream?from=tail"
        val b = "v1/code/channels/b/messages/stream?from=tail"
        val scope = CoroutineScope(Dispatchers.Default)
        val listener = LiveListener(calls(mapOf(a to emptyList(), b to emptyList()), opens = setOf(a)), scope)
        listener.follow(listOf(a, b))
        assertFalse(listener.awaitChange(300))
        assertFalse(listener.connected)
        listener.close()
        scope.cancel()
    }

    @Test
    fun `rows beyond the streams that fit are read every 15 seconds`() {
        fun row(project: String) = TaskList(key = "claudeai:t$project", title = "t", url = null, state = SessionState.Running, seq = 0, updatedAt = "", tasks = emptyList(), projectId = project)
        assertTrue(LiveStreams.covers((1..LiveStreams.MAX_STREAMS).map { row("p$it") }))
        assertFalse(LiveStreams.covers((1..LiveStreams.MAX_STREAMS + 1).map { row("p$it") }))
    }

    @Test
    fun `a stream that closes as soon as it opens is opened again ever more slowly`() = runBlocking {
        val path = "v1/code/channels/a/messages/stream?from=tail"
        val opened = java.util.concurrent.atomic.AtomicInteger()
        val closing = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String) = CallResult(404, "")
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
            override suspend fun listen(path: String, onOpen: () -> Unit, onEvent: (String) -> Unit) {
                opened.incrementAndGet()
                onOpen()
            }
        }
        val scope = CoroutineScope(Dispatchers.Default)
        // Pauses a thousand times shorter than real, so the test takes a moment.
        val listener = LiveListener(closing, scope, pause = { delay(it / 1000) })
        listener.follow(listOf(path))
        delay(100)
        listener.close()
        scope.cancel()
        // 2 + 4 + 8 + 16 + 32 + 60 "seconds" pass in about 120 ms; without a growing pause it would be about 50 opens.
        assertTrue("opened ${opened.get()} times", opened.get() <= 8)
    }
}
