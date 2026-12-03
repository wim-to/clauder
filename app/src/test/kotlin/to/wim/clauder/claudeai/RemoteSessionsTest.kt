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

    private fun backgroundTasks(seq: Int, vararg ids: String) =
        """{"event_id":"b$seq","event_type":"system","sequence_num":$seq,"payload":{"type":"system","subtype":"background_tasks_changed",
        "tasks":[${ids.joinToString(",") { """{"task_id":"$it","task_type":"local_bash","description":"./gradlew test"}""" }}]}}"""

    @Test
    fun `background tasks still running come from the latest list of them`() {
        fun body(vararg events: String) = """{"data":[${events.joinToString(",")}],"next_cursor":null}"""
        assertEquals(1, RemoteSessions.progress(body(backgroundTasks(3, "b1"))).backgroundTasks)
        assertEquals(0, RemoteSessions.progress(body(backgroundTasks(4), backgroundTasks(3, "b1"))).backgroundTasks)
        assertEquals(2, RemoteSessions.progress(body(backgroundTasks(2), backgroundTasks(5, "b1", "b2"))).backgroundTasks)
        assertNull(RemoteSessions.progress(events(1 to checklistCall(checklist))).backgroundTasks)
    }

    @Test
    fun `a session with background work running is busy, though claude ai calls it idle`() {
        val idle = RemoteSessions.sessions(list)[1].copy(worker = "idle")
        assertEquals(SessionState.Running, idle.copy(backgroundTasks = 1).state)
        assertEquals(SessionState.Running, idle.copy(bucket = "completed", backgroundTasks = 1).state)
        assertEquals(SessionState.Idle, idle.copy(backgroundTasks = 0).state)
        assertEquals(SessionState.Idle, idle.copy(backgroundTasks = 1, connection = "disconnected").state)
        assertEquals(SessionState.Waiting, idle.copy(bucket = "blocked", backgroundTasks = 1).state)
        assertEquals(SessionState.Ended, idle.copy(status = "archived", backgroundTasks = 1).state)
        val read = idle.withProgress(RemoteSessions.progress("""{"data":[${backgroundTasks(1, "b1")}]}"""))
        assertEquals(1, read.backgroundTasks)
        assertEquals(1, idle.withProgressOf(read).backgroundTasks)
        assertEquals(1, RemoteSessions.fromJson(RemoteSessions.toJson(read))?.backgroundTasks)
        assertNull(RemoteSessions.fromJson(RemoteSessions.toJson(idle))?.backgroundTasks)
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
                path.contains("thread_roots_only") -> CallResult(200, threads)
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
            listOf("plain", "bound", "chat").map { "v1/code/sessions/session_$it/events?limit=100&sort_order=desc&exclude_types=stream_event&exclude_types=tool_progress&exclude_types=keep_alive" },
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
        val rows = RemoteThreads.rows(snapshot)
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

    private fun decisionCall(question: String) =
        """{"type":"tool_use","name":"mcp__hearthbot__request_decision","input":{"question":"$question","options":[{"label":"A","consequence":"a"}],"recommended":0}}"""

    private fun replyCall(text: String, outputs: String = "[]") =
        """{"type":"tool_use","name":"mcp__hearthbot__post_message","input":{"text":${org.json.JSONObject.quote(text)},"attached_outputs":$outputs}}"""

    private fun rateLimitEvent(seq: Int, status: String, resets: String) =
        """{"event_id":"r$seq","event_type":"rate_limit_event","sequence_num":$seq,"payload":{"type":"rate_limit_event","rate_limit_info":{"status":"$status","resetsAt":$resets}}}"""

    @Test
    fun `events give the question, the reply, its page, the model and a rate limit`() {
        val reset = now / 1000 + 3600
        val body = """{"data":[
            {"event_id":"m","event_type":"assistant","sequence_num":1,"payload":{"type":"assistant","message":{"model":"claude-opus-5-5","content":[]}}},
            {"event_id":"d","event_type":"message","sequence_num":2,"payload":{"type":"assistant","message":{"content":[${decisionCall("Merge now or wait?")}]}}},
            {"event_id":"p","event_type":"message","sequence_num":3,"payload":{"type":"assistant","message":{"content":[${replyCall(
                "**PR is open:** [#70](https://github.com/x/y/pull/70).\n\nMore text.",
                """[{"kind":"file","ref":"/mnt/project-files/a.md"},{"kind":"link","ref":"https://github.com/x/y/pull/70","title":"PR #70"}]""",
            )}]}}},
            ${rateLimitEvent(4, "rejected", reset.toString())}
        ]}"""
        val progress = RemoteSessions.progress(body)
        assertEquals("Merge now or wait?", progress.question)
        assertEquals("PR is open: #70. More text.", progress.reply)
        assertEquals("https://github.com/x/y/pull/70", progress.link)
        assertEquals("PR #70", progress.linkTitle)
        assertEquals("claude-opus-5-5", progress.model)
        assertEquals(reset * 1000, progress.rateLimitUntil)
    }

    @Test
    fun `a later allowed rate limit event lifts the pause, and resets read in any unit`() {
        val iso = "\"2026-12-02T11:00:00Z\""
        assertEquals(now + 3_600_000, RemoteSessions.progress("""{"data":[${rateLimitEvent(1, "rejected", iso)}]}""").rateLimitUntil)
        assertEquals(now, RemoteSessions.progress("""{"data":[${rateLimitEvent(1, "rejected", now.toString())}]}""").rateLimitUntil)
        val lifted = """{"data":[${rateLimitEvent(1, "rejected", iso)},${rateLimitEvent(2, "allowed", iso)}]}"""
        assertNull(RemoteSessions.progress(lifted).rateLimitUntil)
        val session = RemoteSessions.sessions(list).first().copy(rateLimitUntil = now + 1)
        assertTrue(session.rateLimited(now))
        assertTrue(!session.rateLimited(now + 1))
    }

    @Test
    fun `only links and published pages are opened from a reply`() {
        assertNull(RemoteSessions.outputLink(org.json.JSONArray("""[{"kind":"file","ref":"https://x"},{"kind":"link","ref":"http://x"}]""")))
        assertEquals("https://a" to null, RemoteSessions.outputLink(org.json.JSONArray("""[{"kind":"frame","ref":"https://a"}]""")))
    }

    @Test
    fun `rows show the open decision, else the reply, and carry page, model and pause`() = runBlocking {
        val decisionThreads = """{"sections":[{"status":"needs_input","count":1,"data":[{"id":"t1","thread_status":"needs_input",
            "has_unread":true,"open_decisions":[{"id":"cmsg_d"}],
            "created_at":"2026-12-02T09:00:00Z","bound_sessions":[{"id":"session_bound","title":"Thread title"}]}]}]}"""
        val replyEvents = """{"data":[
            {"event_id":"d","event_type":"message","sequence_num":1,"payload":{"content":[${decisionCall("Which colour?")}]}},
            {"event_id":"p","event_type":"message","sequence_num":2,"payload":{"content":[${replyCall("Pick a colour on the card.", """[{"kind":"link","ref":"https://p"}]""")}]}},
            {"event_id":"m","event_type":"assistant","sequence_num":3,"payload":{"message":{"model":"claude-sonnet-5-5"}}},
            ${rateLimitEvent(4, "rejected", (now / 1000 + 600).toString())}
        ]}"""
        val listUnread = list.replace(""""id":"session_plain",""", """"id":"session_plain","unread":true,""")
        val calls = object : ClaudeAiCalls {
            override var organization: String? = "org"
            override suspend fun get(path: String): CallResult = when {
                path.startsWith("v1/code/channels?") -> CallResult(200, project)
                path.contains("thread_roots_only") -> CallResult(200, decisionThreads)
                path.startsWith("v1/code/sessions?") -> CallResult(200, listUnread)
                path.contains("/events") -> CallResult(200, replyEvents)
                else -> CallResult(404, "")
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val snapshot = ClaudeAiSync.read(calls, "org", now)!!
        val rows = RemoteThreads.rows(snapshot)
        val thread = rows.single { it.key == "claudeai:t1" }
        assertEquals(SessionState.Waiting, thread.state)
        assertEquals("Which colour?", thread.need)
        assertEquals(
            to.wim.clauder.tasks.Decision("Which colour?", listOf(to.wim.clauder.tasks.DecisionOption("A", "a")), 0),
            thread.decision,
        )
        assertEquals("https://p", thread.link)
        assertEquals("claude-sonnet-5-5", thread.model)
        assertEquals(to.wim.clauder.tasks.Doing.Kind.RateLimited, thread.doing?.kind)
        assertEquals("Line session_bound", thread.summary)
        // A plain session has no decision cards: it shows the reply.
        val plain = rows.single { it.key == "claudeai:session:session_plain" }
        assertEquals("Pick a colour on the card.", plain.need)
        assertNull(plain.decision)
        // With the decision answered, the thread shows the reply instead.
        val answered = snapshot.copy(threads = snapshot.threads.map { it.copy(openDecisions = 0) })
        assertEquals("Pick a colour on the card.", RemoteThreads.rows(answered).single { it.key == "claudeai:t1" }.need)
        assertNull(RemoteThreads.rows(answered).single { it.key == "claudeai:t1" }.decision)
        // All of it survives a restart.
        assertEquals(snapshot.copy(dismissed = snapshot.dismissed), RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(snapshot)))
    }

    @Test
    fun `decision options keep their label, consequence and the recommended one`() {
        val body = """{"data":[{"event_id":"d","event_type":"message","sequence_num":1,"payload":{"content":[
            {"type":"tool_use","name":"mcp__hearthbot__request_decision","input":{"question":"Ship?",
             "options":[{"label":"Yes","consequence":"It ships."},{"consequence":"no label"},{"label":"Wait"}],"recommended":1}}
        ]}}]}"""
        val progress = RemoteSessions.progress(body)
        assertEquals("Ship?", progress.question)
        assertEquals(
            listOf(to.wim.clauder.tasks.DecisionOption("Yes", "It ships."), to.wim.clauder.tasks.DecisionOption("Wait", null)),
            progress.decisionOptions,
        )
        assertEquals(1, progress.decisionRecommended)
        // A recommendation outside the options is dropped.
        assertNull(RemoteSessions.progress(body.replace("\"recommended\":1", "\"recommended\":5")).decisionRecommended)
        assertEquals(emptyList<to.wim.clauder.tasks.DecisionOption>(), RemoteSessions.decisionOptions(null))
    }
}
