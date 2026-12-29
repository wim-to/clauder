package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.Review
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.TaskStatus

class RemoteThreadsTest {
    private val now = java.time.Instant.parse("2026-11-23T12:00:00Z").toEpochMilli()
    private val project = RemoteProject("chan_1", "Clauder", "2026-11-23T11:00:00Z")

    private val projects = """{"data":[
        {"id":"chan_1","name":"Clauder","last_activity_at":"2026-11-23T11:00:00Z","archived_at":null},
        {"id":"chan_2","name":"Old","last_activity_at":"2026-10-01T11:00:00Z","archived_at":null},
        {"id":"chan_3","name":"Gone","last_activity_at":"2026-11-23T11:00:00Z","archived_at":"2026-11-23T10:00:00Z"}
    ],"next_cursor":null}"""

    private fun root(id: String, status: String, session: String?, extra: String = "") = """{"id":"$id","thread_status":"$status",
        "thread_waits_on_live_prompt":false,"thread_any_session_working":false,"created_at":"2026-11-23T10:00:00.123456Z",
        "bound_sessions":[${session?.let { """{"id":"$it","status":"idle","status_bucket":"completed","title":"Title $id"}""" } ?: ""}]$extra}"""

    private val threads = """{"sections":[
        {"status":"needs_input","count":1,"data":[${root("t1", "needs_input", "session_A")}]},
        {"status":"resolved","count":1,"data":[${root("t2", "resolved", "session_B")}]},
        {"status":"working","count":1,"data":[${root("t3", "working", null, ",\"thread_preview\":\"Preview\"")}]},
        {"status":"idle","count":1,"data":[${root("t4", "idle", "session_D")}]}
    ],"items":[],"rows_by_id":{},"truncated":false}"""

    @Test
    fun `a thread claude_ai lists twice gives one row`() {
        val twice = """{"sections":[
            {"status":"needs_input","count":1,"data":[${root("t1", "needs_input", "session_A")}]},
            {"status":"working","count":1,"data":[${root("t1", "needs_input", "session_A")}]}
        ]}"""
        val keys = RemoteThreads.rows(RemoteThreads.threads(twice, project), now).map { it.key }
        assertEquals(listOf("claudeai:t1"), keys)
        val flat = """{"data":[${root("t1", "needs_input", "session_A")},${root("t1", "needs_input", "session_A")}]}"""
        assertEquals(listOf("claudeai:t1"), RemoteThreads.rows(RemoteThreads.threads(flat, project), now).map { it.key })
    }

    @Test
    fun `recent projects that aren't archived are read`() {
        assertEquals(listOf("chan_1"), RemoteThreads.projects(projects, now).map { it.id })
        assertEquals(emptyList<RemoteProject>(), RemoteThreads.projects("not json", now))
    }

    @Test
    fun `projects come newest first, whatever order claude_ai lists them in`() {
        val body = """{"data":[
            {"id":"chan_none","name":"No date"},
            {"id":"chan_old","name":"Old","last_activity_at":"${java.time.Instant.ofEpochMilli(now - 3_600_000)}"},
            {"id":"chan_new","name":"New","last_activity_at":"${java.time.Instant.ofEpochMilli(now - 60_000)}"}
        ]}"""
        assertEquals(listOf("chan_new", "chan_old", "chan_none"), RemoteThreads.projects(body, now).map { it.id })
    }

    @Test
    fun `thread roots from every section, with their sessions and state`() {
        val list = RemoteThreads.threads(threads, project)
        assertEquals(listOf("t1", "t2", "t3", "t4"), list.map { it.id })
        assertEquals(listOf(SessionState.Waiting, SessionState.Done, SessionState.Running, SessionState.Idle), list.map { it.state })
        assertEquals(listOf("session_A"), list[0].sessionIds)
        assertEquals("Title t1", list[0].title)
        assertEquals("Preview", list[2].title)
        assertEquals("2026-11-23T10:00:00.123456Z", list[0].updatedAt)
    }

    @Test
    fun `only thread_status and the bound sessions' buckets decide, no other flag`() {
        val idle = RemoteThread("x", project, null, "idle", sessionIds = emptyList(), updatedAt = null)
        assertEquals(SessionState.Idle, idle.state)
        assertEquals(SessionState.Idle, idle.copy(openDecisions = 1).state)
        assertNull(idle.copy(status = "new_kind").state)
        assertEquals(SessionState.Ended, idle.copy(status = "archived").state)
    }

    @Test
    fun `project threads become rows only while they wait or work`() {
        val out = RemoteThreads.rows(RemoteThreads.threads(threads, project), now)
        assertEquals(setOf("claudeai:t1", "claudeai:t3"), out.map { it.key }.toSet())
        val t1 = out.first { it.key == "claudeai:t1" }
        assertEquals(SessionState.Waiting, t1.state)
        assertEquals("https://claude.ai/code/session_A", t1.url)
        assertEquals("Clauder", t1.project)
        assertTrue(t1.items.isEmpty())
        assertTrue(RemoteThreads.isRemoteOnly(t1))
        assertNull(out.first { it.key == "claudeai:t3" }.url)
    }

    @Test
    fun `projects keep their chat and activity marks`() {
        val body = """{"data":[{"id":"chan_1","name":"Clauder","last_activity_at":"2026-11-23T11:00:00Z","archived_at":null,
            "last_timeline_seq":42,"last_message_seq":99,"has_unread":true,"icon":"calendar","color":"green"}]}"""
        val p = RemoteThreads.projects(body, now).single()
        assertEquals("42", p.chatMark)
        assertEquals("2026-11-23T11:00:00Z/99", p.threadsMark)
        assertTrue(p.hasUnread)
        assertEquals("calendar", p.icon)
        assertEquals("green", p.color)
        // A thread's row carries its project's icon and colour, and they survive a restart.
        val snapshot = RemoteSnapshot(RemoteThreads.threads(threads, p), now, GOOD, listOf(p))
        val row = RemoteThreads.rows(snapshot, includeInactive = true).first { it.projectId == "chan_1" }
        assertEquals("calendar", row.projectIcon)
        assertEquals("green", row.projectColor)
        assertEquals(snapshot, RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(snapshot)))
    }

    @Test
    fun `session links use the session_ form claude_ai opens, whatever prefix the id has`() {
        assertEquals("https://claude.ai/code/session_abc", RemoteThreads.sessionUrl("cse_abc"))
        assertEquals("https://claude.ai/code/session_abc", RemoteThreads.sessionUrl("session_abc"))
        assertEquals("https://claude.ai/code/session_abc", RemoteThreads.sessionUrl("abc"))
    }

    @Test
    fun `a row finds its claude_ai thread, by thread id or by a bound session`() {
        val snapshot = RemoteSnapshot(RemoteThreads.threads(threads, project), now, GOOD, listOf(project))
        assertEquals("t1", RemoteThreads.threadFor(snapshot, "claudeai:t1")?.id)
        assertEquals("t1", RemoteThreads.threadFor(snapshot, "claudeai:session:cse_A")?.id)
        assertEquals("t4", RemoteThreads.threadFor(snapshot, "claudeai:session:session_D")?.id)
        assertNull(RemoteThreads.threadFor(snapshot, "claudeai:session:cse_unknown"))
        assertNull(RemoteThreads.threadFor(snapshot, "claudeai:t404"))
        assertNull(RemoteThreads.threadFor(null, "claudeai:t1"))
    }

    @Test
    fun `mark resolved resolves the thread on claude_ai and shows it done at once`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        var answer = CallResult(200, "{}")
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String) = CallResult(404, "")
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
            override suspend fun patch(path: String, json: String): CallResult {
                sent += path to json
                return answer
            }
        }
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(RemoteThreads.threads(threads, project), now, GOOD, listOf(project)))
        // A thread's row resolves that thread.
        val after = ClaudeAiSync.resolve(calls, null, "claudeai:t1")!!
        assertEquals(listOf("v1/code/channels/chan_1/threads/t1" to "{\"resolved\":true}"), sent)
        assertEquals(GOOD, calls.organization)
        assertEquals(SessionState.Done, after.threads.first { it.id == "t1" }.state)
        assertEquals(after, ClaudeAiSync.snapshot.value)
        // Resolved, a row only claude.ai knows is no longer shown.
        assertEquals(listOf("claudeai:t3"), RemoteThreads.rows(after).map { it.key })
        // claude.ai refusing, or a thread it doesn't list, changes nothing.
        answer = CallResult(403, "{}")
        assertNull(ClaudeAiSync.resolve(calls, GOOD, "claudeai:t3"))
        assertNull(ClaudeAiSync.resolve(calls, GOOD, "claudeai:nope"))
        assertEquals(SessionState.Running, ClaudeAiSync.snapshot.value!!.threads.first { it.id == "t3" }.state)
        ClaudeAiSync.clear()
    }

    @Test
    fun `putting a resolved thread back opens it on claude_ai and shows it idle`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        var answer = CallResult(200, "{}")
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String) = CallResult(404, "")
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
            override suspend fun patch(path: String, json: String): CallResult {
                sent += path to json
                return answer
            }
        }
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(RemoteThreads.threads(threads, project), now, GOOD, listOf(project)))
        val resolved = ClaudeAiSync.resolve(calls, null, "claudeai:t1")!!
        assertEquals(resolved.threads.first { it.id == "t1" }.sessionIds.size, resolved.dismissed.size)
        sent.clear()
        // A refusal leaves it resolved.
        answer = CallResult(403, "{}")
        assertNull(ClaudeAiSync.reopen(calls, null, "claudeai:t1"))
        assertEquals(SessionState.Done, ClaudeAiSync.snapshot.value!!.threads.first { it.id == "t1" }.state)
        answer = CallResult(200, "{}")
        val after = ClaudeAiSync.reopen(calls, null, "claudeai:t1")!!
        assertEquals("v1/code/channels/chan_1/threads/t1" to "{\"resolved\":false}", sent.last())
        assertEquals(SessionState.Idle, after.threads.first { it.id == "t1" }.state)
        // Its sessions are no longer set aside.
        assertTrue(after.dismissed.isEmpty())
        // Not a project's thread: nothing is sent.
        sent.clear()
        assertNull(ClaudeAiSync.reopen(calls, null, "claudeai:session:session_P"))
        assertTrue(sent.isEmpty())
        ClaudeAiSync.clear()
    }

    private fun session(id: String, bucket: String) = RemoteSession(
        id = id, title = "S $id", status = "active", bucket = bucket, worker = "idle",
        connection = "connected", statusLine = null, lastEventAt = "2026-11-23T11:30:00Z",
    )

    private fun thread(status: String, session: String) =
        RemoteThread("t9", project, "T", status, sessionIds = listOf(session), updatedAt = null)

    private fun bare(status: String?, bucket: String?, worker: String? = "idle") = RemoteSession(
        id = "session_x", title = null, status = status, bucket = bucket, worker = worker,
        connection = "connected", statusLine = null, lastEventAt = null,
    )

    @Test
    fun `a session's status is read literally from its fields`() {
        assertEquals(ThreadStatus.Archived, bare("archived", "working", "running").apiStatus)
        assertEquals(ThreadStatus.Failed, bare("active", "failed").apiStatus)
        assertEquals(ThreadStatus.NeedsInput, bare("active", "blocked", "requires_action").apiStatus)
        assertEquals(ThreadStatus.NeedsInput, bare("active", "blocked").apiStatus)
        assertEquals(ThreadStatus.ReadyForReview, bare("active", "review_ready").apiStatus)
        assertEquals(ThreadStatus.Completed, bare("active", "completed").apiStatus)
        assertEquals(ThreadStatus.Working, bare("active", "working").apiStatus)
        assertEquals(ThreadStatus.Idle, bare("active", null, "running").apiStatus)
        assertEquals(ThreadStatus.Idle, bare("paused", null).apiStatus)
        assertEquals(ThreadStatus.Idle, bare("active", null).apiStatus)
    }

    @Test
    fun `a thread's status is its own, whatever the session list says`() {
        val asking = session("session_9", "blocked").copy(worker = "requires_action")
        assertEquals(ThreadStatus.NeedsYou, RemoteThreads.threadStatus(thread("needs_input", "session_9")))
        assertEquals(ThreadStatus.Resolved, RemoteThreads.threadStatus(thread("resolved", "session_9")))
        assertEquals(ThreadStatus.Archived, RemoteThreads.threadStatus(thread("archived", "session_9")))
        // A bound session in the session list that works or asks doesn't change the thread's row.
        val rows = RemoteThreads.rows(listOf(thread("idle", "session_9")), now, listOf(asking), includeInactive = true)
        assertEquals(listOf(ThreadStatus.Idle), rows.map { it.apiStatus })
        val working = RemoteThreads.rows(listOf(thread("idle", "session_9")), now, listOf(session("session_9", "working")), includeInactive = true)
        assertEquals(listOf(ThreadStatus.Idle), working.map { it.apiStatus })
    }

    @Test
    fun `an idle thread whose bound session waits for review shows as ready for review`() {
        val rows = RemoteThreads.rows(listOf(thread("idle", "cse_9").copy(buckets = listOf("review_ready"))), now, listOf(session("session_9", "review_ready")))
        assertEquals(listOf("claudeai:t9"), rows.map { it.key })
        assertEquals(ThreadStatus.ReadyForReview, rows.single().apiStatus)
    }

    @Test
    fun `a failed thread waits on the person, also in notifications and widgets`() {
        val rows = RemoteThreads.rows(listOf(thread("failed", "session_9")), now)
        assertEquals(listOf(ThreadStatus.Failed), rows.map { it.apiStatus })
        assertEquals(SessionState.Waiting, rows.single().state)
    }

    @Test
    fun `a finished thread whose pull request merges by itself is landing`() {
        val pr = PullRequest(5, "https://github.com/a/b/pull/5", PrState.Open, null, Review.Approved, autoMerge = true)
        fun status(threadStatus: String, bucket: String?, pr: PullRequest) = RemoteThreads.rows(
            listOf(thread(threadStatus, "session_9").copy(buckets = listOfNotNull(bucket), prKey = "a/b#5")), now,
            pullRequests = mapOf("a/b#5" to pr), includeInactive = true,
        ).single().apiStatus
        assertEquals(ThreadStatus.Landing, status("idle", "review_ready", pr))
        assertEquals(ThreadStatus.Landing, status("idle", null, pr))
        assertEquals(ThreadStatus.ReadyForReview, status("idle", "review_ready", pr.copy(autoMerge = false)))
        // While Claude works or asks, that comes first, and a merged one is done.
        assertEquals(ThreadStatus.Working, status("working", null, pr))
        assertEquals(ThreadStatus.NeedsYou, status("needs_input", null, pr))
        assertEquals(ThreadStatus.Resolved, status("resolved", null, pr))
        assertEquals(ThreadStatus.Idle, status("idle", null, pr.copy(state = PrState.Merged)))
        // Nothing to do, so no notification and no place in the widgets.
        val board = RemoteThreads.rows(
            listOf(thread("idle", "session_9").copy(buckets = listOf("review_ready"), prKey = "a/b#5")), now, pullRequests = mapOf("a/b#5" to pr),
        )
        assertEquals(emptyList<TaskList>(), board)
    }

    @Test
    fun `a plain session whose pull request merges by itself is landing too`() {
        val pr = PullRequest(5, "https://github.com/a/b/pull/5", PrState.Open, null, queued = true)
        val rows = RemoteThreads.rows(
            emptyList(), now, listOf(plain("session_p", "2026-12-03T10:00:00Z").copy(prRef = "a/b#5")),
            pullRequests = mapOf("a/b#5" to pr), includeInactive = true,
        )
        assertEquals(listOf(ThreadStatus.Landing), rows.map { it.apiStatus })
    }

    @Test
    fun `the thread root's buckets fill in what thread_status has no value for, resolved wins`() {
        val t = thread("idle", "session_9")
        assertEquals(ThreadStatus.Failed, t.copy(buckets = listOf("failed")).apiStatus)
        assertEquals(ThreadStatus.NeedsYou, t.copy(buckets = listOf("blocked")).apiStatus)
        assertEquals(ThreadStatus.Working, t.copy(buckets = listOf("working")).apiStatus)
        assertEquals(ThreadStatus.NeedsYou, t.copy(buckets = listOf("blocked", "review_ready")).apiStatus)
        assertEquals(ThreadStatus.Resolved, t.copy(status = "resolved", buckets = listOf("blocked")).apiStatus)
        assertEquals(ThreadStatus.Failed, t.copy(status = "failed").apiStatus)
        assertEquals(ThreadStatus.Idle, t.copy(buckets = listOf("completed")).apiStatus)
    }

    @Test
    fun `timeline thread roots read like the sectioned list, plain chat messages left out`() {
        val body = """{"data":[${root("t1", "working", "session_A")},{"id":"m1","thread_root_id":null,"body":"hi"},
            {"id":"t5","thread_status":"idle","has_unread":true,"bound_sessions":[{"id":"cse_5","status_bucket":"review_ready"}]}]}"""
        val list = RemoteThreads.threads(body, project)
        assertEquals(listOf("t1", "t5"), list.map { it.id })
        assertEquals(listOf("completed"), list[0].buckets)
        assertEquals(SessionState.Waiting, list[1].state)
        assertTrue(list[1].hasUnread)
    }

    @Test
    fun `an open thread between turns shows on the Sessions screen, not in notifications`() {
        val idle = listOf(thread("idle", "session_9"))
        val sessions = listOf(session("session_9", "completed"))
        assertEquals(emptyList<TaskList>(), RemoteThreads.rows(idle, now, sessions))
        val shown = RemoteThreads.rows(idle, now, sessions, includeInactive = true)
        assertEquals(listOf("claudeai:t9"), shown.map { it.key })
        assertEquals(SessionState.Idle, shown.single().state)
        // Resolved stays out of notifications, and shows on the Sessions screen as Resolved.
        assertEquals(emptyList<TaskList>(), RemoteThreads.rows(listOf(thread("resolved", "session_9")), now, sessions))
        assertEquals(
            listOf(ThreadStatus.Resolved),
            RemoteThreads.rows(listOf(thread("resolved", "session_9")), now, sessions, includeInactive = true).map { it.apiStatus },
        )
    }

    @Test
    fun `a resolved thread stays hidden whatever its session says`() {
        val rows = RemoteThreads.rows(listOf(thread("resolved", "session_9")), now, listOf(session("session_9", "review_ready")))
        assertEquals(emptyList<TaskList>(), rows)
    }

    private fun plain(id: String, lastEventAt: String) = RemoteSession(
        id = id, title = "Plain $id", status = "active", bucket = "review_ready", worker = "idle",
        connection = "connected", statusLine = null, lastEventAt = lastEventAt,
    )

    private fun resolveCalls(sessionBody: String?, sent: MutableList<Pair<String, String>>) = object : ClaudeAiCalls {
        override var organization: String? = null
        override suspend fun get(path: String) =
            if (sessionBody != null && path.startsWith("v1/code/sessions/")) CallResult(200, sessionBody) else CallResult(404, "")
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        override suspend fun patch(path: String, json: String): CallResult {
            sent += path to json
            return CallResult(200, "{}")
        }
        override suspend fun post(path: String, json: String): CallResult {
            sent += path to json
            return CallResult(200, "{}")
        }
    }

    @Test
    fun `a session row whose thread claude_ai didn't list resolves that thread through the session`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        val body = """{"response_shape":{"id":"session_X","created_for_hearth_channel_id":"chan_9",
            "hearth_binding":{"channel_id":"chan_9","thread":{"root_message_id":"cmsg_42"}}}}"""
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(emptyList(), now, GOOD, sessions = listOf(plain("session_X", "2026-11-23T11:00:00Z"))))
        assertEquals(listOf("claudeai:session:session_X"), RemoteThreads.rows(ClaudeAiSync.snapshot.value).map { it.key })
        val after = ClaudeAiSync.resolve(resolveCalls(body, sent), GOOD, "claudeai:session:session_X")!!
        assertEquals(listOf("v1/code/channels/chan_9/threads/cmsg_42" to "{\"resolved\":true}"), sent)
        assertEquals(emptyList<String>(), RemoteThreads.rows(after).map { it.key })
        ClaudeAiSync.clear()
    }

    @Test
    fun `a plain session is archived on claude_ai and set aside on the phone until a newer event`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(emptyList(), now, GOOD, sessions = listOf(plain("session_P", "2026-11-23T11:00:00Z"))))
        val after = ClaudeAiSync.resolve(resolveCalls("""{"response_shape":{"id":"session_P"}}""", sent), GOOD, "claudeai:session:session_P")!!
        assertEquals(listOf("v1/code/sessions/session_P/archive" to "{}"), sent)
        assertEquals(emptyList<String>(), RemoteThreads.rows(after).map { it.key })
        // Kept across reads while nothing new happens, and saved with the snapshot.
        val same = RemoteThreads.stillDismissed(after.dismissed, after.sessions)
        assertEquals(mapOf("P" to "2026-11-23T11:00:00Z"), same)
        assertEquals(after, RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(after)))
        // A newer event brings the row back.
        val newer = listOf(plain("session_P", "2026-11-23T11:05:00Z"))
        val later = after.copy(sessions = newer, dismissed = RemoteThreads.stillDismissed(after.dismissed, newer))
        assertEquals(listOf("claudeai:session:session_P"), RemoteThreads.rows(later).map { it.key })
        // A session claude.ai doesn't list can't be resolved.
        assertNull(ClaudeAiSync.resolve(resolveCalls(null, sent), GOOD, "claudeai:session:session_Z"))
        ClaudeAiSync.clear()
    }

    @Test
    fun `a snapshot reads back the same from JSON`() {
        val p = project.copy(chatMark = "4", threadsMark = "m", hasUnread = true)
        val snapshot = RemoteSnapshot(RemoteThreads.threads(threads, p), now, GOOD, listOf(p))
        assertEquals(snapshot, RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(snapshot)))
        assertNull(RemoteThreads.snapshotFromJson("nope"))
    }

    private fun row(key: String, state: SessionState) = TaskList(
        key = key, title = "Row $key", url = null, state = state, seq = 0, updatedAt = "2026-11-23T11:30:00Z",
        tasks = listOf(TaskItem("1", "a", TaskStatus.Pending)),
    )

    @Test
    fun `changes name new states and rows that are gone`() {
        val a = row("claudeai:a", SessionState.Running)
        val b = row("claudeai:b", SessionState.Waiting)
        val c = row("claudeai:c", SessionState.Waiting)
        val changes = RemoteThreads.changes(listOf(a, b, c), listOf(a, b.copy(state = SessionState.Done)))
        assertEquals(listOf(b to b.copy(state = SessionState.Done)), changes.shown)
        assertEquals(listOf("claudeai:c"), changes.gone)
        val added = RemoteThreads.changes(emptyList(), listOf(c))
        assertEquals(listOf<Pair<TaskList?, TaskList>>(null to c), added.shown)
    }

    @Test
    fun `a project whose activity didn't change keeps the threads read before`() = runBlocking {
        val marked = """{"data":[{"id":"chan_1","name":"Clauder","last_activity_at":"2026-11-23T11:00:00Z","archived_at":null,"last_message_seq":7}]}"""
        val asked = mutableListOf<String>()
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult {
                asked += path
                return if (path.startsWith("v1/code/channels?")) CallResult(200, marked) else CallResult(200, threads)
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val first = ClaudeAiSync.read(calls, GOOD, now)!!
        asked.clear()
        val second = ClaudeAiSync.read(calls, GOOD, now + 60_000, first)!!
        // Only the project's pull request list is read again (it holds CI, which changes no activity mark).
        assertEquals(listOf("v1/code/channels?scope=joined&include_archived=true&limit=200&include_needs_attention_thread_count=true", "v1/code/sessions?limit=100&statuses=active&statuses=paused&statuses=failed", "v1/code/channels/chan_1/pull_requests?limit=50"), asked)
        assertEquals(first.threads.map { it.id }, second.threads.map { it.id })
        asked.clear()
        ClaudeAiSync.read(calls, GOOD, now + ClaudeAiSync.FULL_READ_MS + 1, first)
        assertEquals(4, asked.size)
        assertTrue(asked.any { it.contains("thread_roots_only") })
    }

    @Test
    fun `a project whose unread flag changed reads its threads again`() = runBlocking {
        var unread = true
        val asked = mutableListOf<String>()
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult {
                asked += path
                val body = """{"data":[{"id":"chan_1","name":"Clauder","last_activity_at":"2026-11-23T11:00:00Z","archived_at":null,
                    "last_message_seq":7,"has_unread":$unread}]}"""
                return if (path.startsWith("v1/code/channels?")) CallResult(200, body) else CallResult(200, threads)
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val first = ClaudeAiSync.read(calls, GOOD, now)!!
        // Reading a thread in the Claude app changes no activity mark, only the unread flag.
        unread = false
        asked.clear()
        ClaudeAiSync.read(calls, GOOD, now + 60_000, first)
        assertTrue(asked.any { it.contains("thread_roots_only") })
    }

    @Test
    fun `a kept thread list is read again once it is old, however often sync runs`() = runBlocking {
        val marked = """{"data":[{"id":"chan_1","name":"Clauder","last_activity_at":"2026-11-23T11:00:00Z","archived_at":null,"last_message_seq":7}]}"""
        val asked = mutableListOf<String>()
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult {
                asked += path
                return if (path.startsWith("v1/code/channels?")) CallResult(200, marked) else CallResult(200, """{"sections":[]}""")
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        // A sync every minute: each one passes the one before.
        var snapshot = ClaudeAiSync.read(calls, GOOD, now)!!
        var reads = 0
        for (minute in 1..ClaudeAiSync.FULL_READ_MS / 60_000 + 1) {
            asked.clear()
            snapshot = ClaudeAiSync.read(calls, GOOD, now + minute * 60_000, snapshot)!!
            if (asked.any { it.startsWith("v1/code/channels/chan_1/timeline?") }) reads++
        }
        assertEquals(1, reads)
    }

    @Test
    fun `a thread list that fails to load keeps the threads read before`() = runBlocking {
        var fail = false
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult = when {
                path.startsWith("v1/code/channels?") -> CallResult(200, projects)
                path.startsWith("v1/code/channels/chan_1/timeline?") -> if (fail) CallResult(500, "") else CallResult(200, threads)
                else -> CallResult(404, "")
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val first = ClaudeAiSync.read(calls, GOOD, now)!!
        fail = true
        val second = ClaudeAiSync.read(calls, GOOD, now + ClaudeAiSync.FULL_READ_MS + 1, first)!!
        assertEquals(first.threads.map { it.id }, second.threads.map { it.id })
    }

    @Test
    fun `a working session no known thread has makes every thread list be read once`() = runBlocking {
        val marked = """{"data":[{"id":"chan_1","name":"Clauder","last_activity_at":"2026-11-23T11:00:00Z","archived_at":null,"last_message_seq":7}]}"""
        var newSession = false
        val asked = mutableListOf<String>()
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult {
                asked += path
                val sessions = if (newSession) {
                    """{"data":[{"id":"session_NEW","status":"active","status_bucket":"working","worker_status":"running",
                        "last_event_at":"2026-11-23T11:59:00Z"}]}"""
                } else {
                    """{"data":[]}"""
                }
                return when {
                    path.startsWith("v1/code/channels?") -> CallResult(200, marked)
                    path.startsWith("v1/code/sessions?") -> CallResult(200, sessions)
                    else -> CallResult(200, """{"sections":[]}""")
                }
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val first = ClaudeAiSync.read(calls, GOOD, now)!!
        // A new thread starts: the project's marks don't move, but a session no thread has works.
        newSession = true
        asked.clear()
        val second = ClaudeAiSync.read(calls, GOOD, now + 60_000, first)!!
        assertTrue(asked.any { it.startsWith("v1/code/channels/chan_1/timeline?") })
        // Still unbound after that look: a plain session, not looked for again.
        asked.clear()
        ClaudeAiSync.read(calls, GOOD, now + 120_000, second)
        assertFalse(asked.any { it.startsWith("v1/code/channels/chan_1/timeline?") })
    }

    @Test
    fun `sync tries the kept organization, then the list, and keeps the one that answers`() = runBlocking {
        val asked = mutableListOf<String>()
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult {
                asked += "$organization $path"
                return when {
                    path == "api/organizations" -> CallResult(200, """[{"uuid":"$OLD"},{"uuid":"$GOOD"}]""")
                    path.startsWith("v1/code/channels?") -> if (organization == GOOD) CallResult(200, projects) else CallResult(400, "{}")
                    path.startsWith("v1/code/channels/chan_1/timeline") -> CallResult(200, threads)
                    else -> CallResult(404, "{}")
                }
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val snapshot = ClaudeAiSync.read(calls, OLD, now)!!
        assertEquals(GOOD, snapshot.organization)
        assertEquals(4, snapshot.threads.size)
        assertEquals(now, snapshot.fetchedAtMillis)
        assertEquals(
            listOf(
                "$OLD v1/code/channels?scope=joined&include_archived=true&limit=200&include_needs_attention_thread_count=true",
                "$OLD api/organizations",
                "$GOOD v1/code/channels?scope=joined&include_archived=true&limit=200&include_needs_attention_thread_count=true",
                "$GOOD v1/code/sessions?limit=100&statuses=active&statuses=paused&statuses=failed",
                "$GOOD v1/code/channels/chan_1/timeline?limit=200&thread_roots_only=true",
                // What the shown threads delivered, and the project's pull requests.
                "$GOOD v1/code/channels/chan_1/threads/t1/outputs",
                "$GOOD v1/code/channels/chan_1/threads/t3/outputs",
                "$GOOD v1/code/channels/chan_1/pull_requests?limit=50",
            ),
            asked,
        )
    }

    @Test
    fun `no organization answering means no snapshot`() = runBlocking {
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String) = CallResult(401, "{}")
            override suspend fun stream(path: String, millis: Long) = CallResult(401, "")
        }
        assertNull(ClaudeAiSync.read(calls, null, now))
    }

    @Test
    fun `signing out forgets the snapshot and when the last read ran`() = runBlocking {
        var asked = 0
        val calls = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult {
                asked++
                return CallResult(404, "")
            }
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        val now = 1_800_000_000_000L
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(RemoteSnapshot(emptyList(), now, GOOD))
        ClaudeAiSync.refresh(calls, GOOD, now)
        val first = asked
        assertTrue(first > 0)
        // A second read within the minute is skipped.
        ClaudeAiSync.refresh(calls, GOOD, now + 1_000)
        assertEquals(first, asked)
        // After signing out nothing is left, and the next account's first read is not skipped.
        ClaudeAiSync.clear()
        assertNull(ClaudeAiSync.snapshot.value)
        ClaudeAiSync.refresh(calls, null, now + 2_000)
        assertTrue(asked > first)
        ClaudeAiSync.clear()
    }

    private companion object {
        const val OLD = "11111111-2222-4333-8444-555555555555"
        const val GOOD = "0b2c6a1e-3f4d-4e5a-9b8c-7d6e5f4a3b2c"
    }

    @Test
    fun `one session that failed doesn't fail a thread where another works or asks`() {
        fun status(vararg buckets: String) = RemoteThreads.threadStatus(thread("idle", "session_9").copy(buckets = buckets.toList()))
        assertEquals(ThreadStatus.Failed, status("failed"))
        assertEquals(ThreadStatus.Working, status("failed", "working"))
        assertEquals(ThreadStatus.NeedsYou, status("failed", "blocked"))
        assertEquals(ThreadStatus.Failed, RemoteThreads.threadStatus(thread("failed", "session_9").copy(buckets = listOf("working"))))
    }

    @Test
    fun `a thread put back has its project's threads read again`() {
        val failed = thread("resolved", "session_9").copy(buckets = listOf("failed"))
        val mark = RemoteThreads.THREADS_READ_MARK + project.id
        val after = RemoteThreads.reopened(RemoteSnapshot(listOf(failed), now, GOOD, listOf(project), readAt = mapOf(mark to now, "x" to now)), failed.id)
        assertEquals(ThreadStatus.Idle, RemoteThreads.threadStatus(after.threads.single()))
        assertEquals(setOf("x"), after.readAt.keys)
    }

    @Test
    fun `a thread's sessions tell when its status may have changed`() {
        val threads = listOf(thread("idle", "cse_9"))
        val before = listOf(session("session_9", "working"), session("session_1", "working"))
        assertFalse(RemoteThreads.sessionsMoved(threads, before, before))
        assertTrue(RemoteThreads.sessionsMoved(threads, before, listOf(session("session_9", "blocked"), before[1])))
        assertTrue(RemoteThreads.sessionsMoved(threads, before, listOf(before[1])))
        assertFalse(RemoteThreads.sessionsMoved(threads, before, listOf(before[0], session("session_1", "blocked"))))
    }
}
