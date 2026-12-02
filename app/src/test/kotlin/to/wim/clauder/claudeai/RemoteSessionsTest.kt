package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskStatus

class RemoteSessionsTest {
    private val now = java.time.Instant.parse("2026-12-02T10:00:00Z").toEpochMilli()

    private fun session(id: String, bucket: String?, worker: String? = "idle", status: String = "active", at: String = "2026-12-02T09:50:00Z") =
        """{"id":"$id","title":"Title $id","status":"$status","status_bucket":${bucket?.let { "\"$it\"" } ?: "null"},
        "worker_status":${worker?.let { "\"$it\"" } ?: "null"},"connection_status":"connected","status_line":"Line $id","last_event_at":"$at"}"""

    private val list = """{"data":[
        ${session("session_plain", "blocked")},
        ${session("session_bound", null, "running")},
        ${session("session_chat", null, "running")},
        ${session("session_done", "completed")},
        ${session("session_old", null, "running", "archived")}
    ],"next_cursor":null,"resume_token":"r"}"""

    private val checklist = "Fix it\n\n✓ Read code\n✱ Write   fix\n○ Open PR"

    private fun events(vararg calls: Pair<Int, String>) = """{"data":[${calls.joinToString(",") { (seq, call) ->
        """{"event_id":"e$seq","event_type":"message","sequence_num":$seq,"payload":{"type":"assistant","message":{"content":[$call]}}}"""
    }}],"next_cursor":null}"""

    private fun checklistCall(text: String) =
        """{"type":"tool_use","name":"mcp__hearthbot__update_progress_checklist","input":{"text":${org.json.JSONObject.quote(text)}}}"""

    @Test
    fun `states come from the bucket first, then the worker`() {
        val sessions = RemoteSessions.sessions(list)
        assertEquals(
            listOf(SessionState.Waiting, SessionState.Running, SessionState.Running, SessionState.Done, SessionState.Ended),
            sessions.map { it.state },
        )
        assertEquals(SessionState.Waiting, sessions[0].copy(bucket = "review_ready").state)
        assertEquals(SessionState.Idle, sessions[1].copy(worker = "idle").state)
        assertEquals(SessionState.Idle, sessions[1].copy(connection = "disconnected").state)
        assertEquals("Line session_plain", sessions[0].statusLine)
        assertEquals(emptyList<RemoteSession>(), RemoteSessions.sessions("nope"))
    }

    @Test
    fun `the latest checklist wins, by sequence number`() {
        val body = events(
            5 to checklistCall(checklist),
            2 to checklistCall("Old\n\n○ Gone"),
            3 to """{"type":"tool_use","name":"TodoWrite","input":{"todos":[{"content":"Tidy","status":"in_progress"},{"content":"x","status":"odd"}]}}""",
            4 to """{"type":"text","text":"✓ not a step"}""",
        )
        val progress = RemoteSessions.progress(body)
        assertEquals("Fix it", progress.title)
        assertEquals(
            listOf(
                TaskItem("plan:1", "Read code", TaskStatus.Completed),
                TaskItem("plan:2", "Write fix", TaskStatus.InProgress),
                TaskItem("plan:3", "Open PR", TaskStatus.Pending),
            ),
            progress.steps,
        )
        assertEquals(listOf(TaskItem("todo:1", "Tidy", TaskStatus.InProgress)), progress.todos)
        assertEquals(RemoteSessions.Progress(null, emptyList(), emptyList()), RemoteSessions.progress("{}"))
    }

    private val project = """{"data":[{"id":"chan_1","name":"Clauder","last_activity_at":"2026-12-02T09:00:00Z","archived_at":null,
        "channel_session_id":"session_chat"}]}"""
    private val threads = """{"sections":[{"status":"working","count":1,"data":[{"id":"t1","thread_status":"working",
        "created_at":"2026-12-02T09:00:00Z","bound_sessions":[{"id":"session_bound","title":"Thread title"}]}]}]}"""

    private fun calls(eventsOk: Boolean = true, asked: MutableList<String> = mutableListOf()) = object : ClaudeAiCalls {
        override var organization: String? = "org"
        override suspend fun get(path: String): CallResult {
            asked += path
            return when {
                path.startsWith("v1/code/channels?") -> CallResult(200, project)
                path.contains("/threads") -> CallResult(200, threads)
                path.startsWith("v1/code/sessions?") -> CallResult(200, list)
                path.contains("/events") -> if (eventsOk) CallResult(200, events(1 to checklistCall(checklist))) else CallResult(500, "")
                else -> CallResult(404, "")
            }
        }
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
    }

    @Test
    fun `a read brings sessions with their steps, and only active ones are read`() = runBlocking {
        val asked = mutableListOf<String>()
        val snapshot = ClaudeAiSync.read(calls(asked = asked), "org", now)!!
        assertEquals(5, snapshot.sessions.size)
        assertEquals(
            listOf("v1/code/sessions/session_plain/events?limit=100", "v1/code/sessions/session_bound/events?limit=100", "v1/code/sessions/session_chat/events?limit=100"),
            asked.filter { it.contains("/events") },
        )
        assertEquals(3, snapshot.sessions.first().steps.size)
        assertEquals("2026-12-02T09:50:00Z", snapshot.sessions.first().progressMark)

        // Nothing new since: no events are read again.
        asked.clear()
        val again = ClaudeAiSync.read(calls(asked = asked), "org", now + 1000, snapshot)!!
        assertTrue(asked.none { it.contains("/events") })
        assertEquals(3, again.sessions.first().steps.size)

        // The snapshot survives a restart.
        val restored = RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(again))!!
        assertEquals(again.sessions, restored.sessions)
        assertEquals(listOf("session_chat"), restored.projects.single().ownSessionIds)
    }

    @Test
    fun `a failed events read is tried again next time`() = runBlocking {
        val first = ClaudeAiSync.read(calls(eventsOk = false), "org", now)!!
        assertNull(first.sessions.first().progressMark)
        val asked = mutableListOf<String>()
        ClaudeAiSync.read(calls(asked = asked), "org", now + 1000, first)
        assertTrue(asked.any { it.contains("session_plain/events") })
    }

    @Test
    fun `rows for threads get their steps, plain sessions get rows, project chats don't`() = runBlocking {
        val snapshot = ClaudeAiSync.read(calls(), "org", now)!!
        val rows = RemoteThreads.overlay(emptyList(), snapshot)
        val thread = rows.single { it.key == "claudeai:t1" }
        assertEquals("Fix it", thread.title)
        assertEquals("Clauder", thread.project)
        assertEquals(3, thread.steps.size)
        val plain = rows.single { it.key == "claudeai:session:session_plain" }
        assertEquals(SessionState.Waiting, plain.state)
        assertEquals("https://claude.ai/code/session_plain", plain.url)
        assertEquals("Line session_plain", plain.summary)
        // The project chat's session, the done and the archived one get no row.
        assertEquals(setOf("claudeai:t1", "claudeai:session:session_plain"), rows.map { it.key }.toSet())
    }
}
