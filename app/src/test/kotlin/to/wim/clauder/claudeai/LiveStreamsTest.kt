package to.wim.clauder.claudeai

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `only real events count as a change`() {
        assertTrue(LiveStreams.isChange("event: session_activity"))
        assertTrue(LiveStreams.isChange("data: {\"type\":\"channel_message\"}\r"))
        assertTrue(LiveStreams.isChange("data: {\"thread_root_id\":\"cmsg_1\"}"))
        assertFalse(LiveStreams.isChange("event: ping"))
        assertFalse(LiveStreams.isChange("data: {\"type\":\"heartbeat\"}"))
        assertFalse(LiveStreams.isChange(": keep-alive"))
        assertFalse(LiveStreams.isChange("data: ping"))
        assertFalse(LiveStreams.isChange(""))
    }

    private fun calls(results: Map<String, Pair<Long, StreamWait>>) = object : ClaudeAiCalls {
        override var organization: String? = null
        override suspend fun get(path: String) = CallResult(404, "")
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        override suspend fun awaitEvent(path: String, millis: Long): StreamWait {
            val (after, result) = results.getValue(path)
            delay(after)
            return result
        }
    }

    @Test
    fun `the first stream with an event ends the wait`() = runBlocking {
        val calls = calls(mapOf("a" to (10_000L to StreamWait.Quiet), "b" to (10L to StreamWait.Changed)))
        val started = System.currentTimeMillis()
        assertEquals(StreamWait.Changed, LiveStreams.waitAny(calls, listOf("a", "b"), 10_000))
        assertTrue(System.currentTimeMillis() - started < 5_000)
    }

    @Test
    fun `quiet streams wait it out, failed ones say so`() = runBlocking {
        assertEquals(StreamWait.Quiet, LiveStreams.waitAny(calls(mapOf("a" to (10L to StreamWait.Quiet), "b" to (5L to StreamWait.Failed))), listOf("a", "b"), 100))
        assertEquals(StreamWait.Failed, LiveStreams.waitAny(calls(mapOf("a" to (5L to StreamWait.Failed))), listOf("a"), 100))
        assertEquals(StreamWait.Failed, LiveStreams.waitAny(calls(emptyMap()), emptyList(), 100))
    }
}
