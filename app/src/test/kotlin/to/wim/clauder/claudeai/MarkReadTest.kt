package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkReadTest {
    private val GOOD = "11111111-2222-3333-4444-555555555555"
    private val now = java.time.Instant.parse("2026-11-23T12:00:00Z").toEpochMilli()
    private val project = RemoteProject("chan_1", "Clauder", "2026-11-23T11:00:00Z")
    private val thread = RemoteThread(
        "cmsg_7", project, "Thread", "needs_input", waitsOnPrompt = true, anyWorking = false,
        sessionIds = listOf("cse_A"), updatedAt = "2026-11-23T11:00:00Z", hasUnread = true,
    )

    private fun plain(id: String, lastEventAt: String, unread: Boolean = true) = RemoteSession(
        id = id, title = "Plain $id", status = "active", bucket = "review_ready", worker = "idle",
        connection = "connected", statusLine = null, lastEventAt = lastEventAt, unread = unread,
    )

    private val snapshot = RemoteSnapshot(
        listOf(thread), now, GOOD, listOf(project),
        sessions = listOf(plain("session_A", "2026-11-23T11:00:00Z", unread = false), plain("session_P", "2026-11-23T11:10:00Z")),
    )

    private fun calls(answer: Int, sent: MutableList<Pair<String, String>>) = object : ClaudeAiCalls {
        override var organization: String? = null
        override suspend fun get(path: String) = CallResult(404, "")
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        override suspend fun post(path: String, json: String): CallResult {
            sent += path to json
            return CallResult(answer, "{}")
        }
    }

    @Test
    fun `a project thread is marked read through its sessions and its project`() {
        assertEquals(
            listOf(
                "v1/code/sessions/cse_A/mark_read" to "{}",
                "v1/code/channels/chan_1/mark_read" to "{\"thread_id\":\"cmsg_7\"}",
            ),
            MarkRead.calls(snapshot, "claudeai:cmsg_7"),
        )
    }

    @Test
    fun `a plain session is marked read on its own`() {
        assertEquals(
            listOf("v1/code/sessions/session_P/mark_read" to "{}"),
            MarkRead.calls(snapshot, "claudeai:session:session_P"),
        )
        assertEquals(emptyList<Pair<String, String>>(), MarkRead.calls(snapshot, "claudeai:unknown"))
    }

    @Test
    fun `mark read calls claude_ai and drops the dot at once`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(snapshot)
        val row = RemoteThreads.rows(snapshot).first { it.key == "claudeai:session:session_P" }
        assertTrue(row.unread)
        val (after, accepted) = ClaudeAiSync.markRead(calls(200, sent), GOOD, row)
        assertTrue(accepted)
        assertEquals(listOf("v1/code/sessions/session_P/mark_read" to "{}"), sent)
        assertFalse(RemoteThreads.rows(after).first { it.key == row.key }.unread)
        assertEquals(after, RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(after!!)))
        ClaudeAiSync.clear()
    }

    @Test
    fun `a refused mark read still drops the dot here, and says so`() = runBlocking {
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(snapshot)
        val row = RemoteThreads.rows(snapshot).first { it.key == "claudeai:cmsg_7" }
        val (after, accepted) = ClaudeAiSync.markRead(calls(404, mutableListOf()), GOOD, row)
        assertFalse(accepted)
        assertFalse(RemoteThreads.rows(after).first { it.key == row.key }.unread)
        ClaudeAiSync.clear()
    }

    @Test
    fun `a read mark lasts until the row changes or claude_ai agrees`() {
        val row = RemoteThreads.rows(snapshot).first { it.key == "claudeai:session:session_P" }
        val marked = RemoteThreads.markSeen(snapshot, row)
        // Same row, still unread on claude.ai: the mark stays.
        assertEquals(marked.seen, RemoteThreads.stillSeen(marked.seen, RemoteThreads.rows(marked.copy(seen = emptyMap()))))
        // A newer event: the dot comes back.
        val newer = marked.copy(sessions = listOf(plain("session_A", "2026-11-23T11:00:00Z", unread = false), plain("session_P", "2026-11-23T11:20:00Z")))
        assertTrue(RemoteThreads.rows(newer).first { it.key == row.key }.unread)
        assertEquals(emptyMap<String, String>(), RemoteThreads.stillSeen(marked.seen, RemoteThreads.rows(newer.copy(seen = emptyMap()))))
        // claude.ai reads it as read too: the mark is no longer needed.
        val agreed = marked.copy(sessions = listOf(plain("session_P", "2026-11-23T11:10:00Z", unread = false)))
        assertEquals(emptyMap<String, String>(), RemoteThreads.stillSeen(marked.seen, RemoteThreads.rows(agreed.copy(seen = emptyMap()))))
    }
}
