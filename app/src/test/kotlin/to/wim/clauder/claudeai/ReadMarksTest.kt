package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class ReadMarksTest {
    @Test
    fun `the newest message in a thread is the read mark`() {
        val body = """{"root":{"id":"cmsg_root","created_at":"2026-12-03T10:00:00Z"},
            "data":[{"id":"cmsg_b","created_at":"2026-12-03T10:05:00Z"},{"id":"cmsg_a","created_at":"2026-12-03T10:01:00Z"}],
            "next_cursor":null}"""
        assertEquals("cmsg_b", ReadMarks.latestMessageId(body, "cmsg_root"))
    }

    @Test
    fun `a thread without replies is read up to its root`() {
        assertEquals("cmsg_root", ReadMarks.latestMessageId("""{"data":[]}""", "cmsg_root"))
        assertEquals("cmsg_root", ReadMarks.latestMessageId("not json", "cmsg_root"))
    }

    @Test
    fun `the newest session event gives the event id`() {
        assertEquals("e9", ReadMarks.latestEventId("""{"data":[{"event_id":"e9","sequence_num":9},{"event_id":"e8"}]}"""))
        assertNull(ReadMarks.latestEventId("""{"data":[]}"""))
    }

    @Test
    fun `the bodies are the Claude app's own`() {
        val thread = JSONObject(ReadMarks.threadBody("cmsg_t", "cmsg_m"))
        assertEquals("cmsg_t", thread.getString("thread_id"))
        assertEquals("cmsg_m", thread.getString("last_read_message_id"))
        assertEquals("e1", JSONObject(ReadMarks.sessionBody("e1")).getString("event_id"))
    }

    private val project = RemoteProject("chan_p", "Clauder", "2026-12-03T10:00:00Z")
    private val thread = RemoteThread(
        id = "cmsg_t", project = project, title = "T", status = "idle", waitsOnPrompt = false,
        anyWorking = false, sessionIds = listOf("cse_1"), updatedAt = "2026-12-03T10:05:00Z", hasUnread = true,
    )

    private class Calls(val answers: Map<String, CallResult>) : ClaudeAiCalls {
        override var organization: String? = null
        val posts = mutableListOf<Pair<String, String>>()
        override suspend fun get(path: String) = answers[path] ?: CallResult(404)
        override suspend fun stream(path: String, millis: Long) = CallResult(404)
        override suspend fun post(path: String, json: String): CallResult {
            posts += path to json
            return answers["POST $path"] ?: CallResult(200, "{}")
        }
    }

    @Test
    fun `mark as read sends the thread's read mark and clears its dot`() = runBlocking {
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(listOf(thread), 0, "org", listOf(project)))
        val calls = Calls(
            mapOf(
                "v1/code/channels/chan_p/threads/cmsg_t?limit=50" to
                    CallResult(200, """{"data":[{"id":"cmsg_r","created_at":"2026-12-03T10:05:00Z"}]}"""),
            ),
        )
        val after = ClaudeAiSync.markRead(calls, "org", RemoteThreads.KEY_PREFIX + "cmsg_t")
        assertEquals(listOf("v1/code/channels/chan_p/mark_read"), calls.posts.map { it.first })
        assertEquals("cmsg_r", JSONObject(calls.posts.single().second).getString("last_read_message_id"))
        assertFalse(after!!.threads.single().hasUnread)
        ClaudeAiSync.clear()
    }

    @Test
    fun `a refused mark keeps the dot`() = runBlocking {
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(listOf(thread), 0, "org", listOf(project)))
        val calls = Calls(mapOf("POST v1/code/channels/chan_p/mark_read" to CallResult(400)))
        assertNull(ClaudeAiSync.markRead(calls, "org", RemoteThreads.KEY_PREFIX + "cmsg_t"))
        assertTrue(ClaudeAiSync.snapshot.value!!.threads.single().hasUnread)
        ClaudeAiSync.clear()
    }
}
