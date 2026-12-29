package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import to.wim.clauder.tasks.AlertLedger
import to.wim.clauder.tasks.AlertMark
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.ThreadStatus

/** What a read may never do: lose good data, bring back what changed meanwhile, or mix accounts. */
class SyncIntegrityTest {
    private val now = java.time.Instant.parse("2026-12-04T12:00:00Z").toEpochMilli()
    private val org = "11111111-1111-1111-1111-111111111111"
    private val other = "22222222-2222-2222-2222-222222222222"
    private val orgList = """[{"uuid":"$org"},{"uuid":"$other"}]"""

    private fun projects(seq: Int = 1) =
        """{"data":[{"id":"chan_1","name":"P","last_activity_at":"2026-12-04T11:00:00Z","last_message_seq":$seq}]}"""

    private val roots = """{"data":[{"id":"t1","thread_status":"needs_input","thread_preview":"One","has_unread":true,
        "last_reply_at":"2026-12-04T11:00:00Z","bound_sessions":[{"id":"cse_A"}]}]}"""
    private val sessionList = """{"data":[{"id":"session_A","title":"One","status":"active","last_event_at":"2026-12-04T11:00:00Z"},
        {"id":"session_P","title":"Plain","status":"active","worker_status":"running","last_event_at":"2026-12-04T11:00:00Z"}]}"""

    /** claude.ai with one project, one waiting thread and one plain session; [change] overrides answers. */
    private inner class Site(var change: suspend Site.(String) -> CallResult? = { null }) : ClaudeAiCalls {
        override var organization: String? = null
        val asked = mutableListOf<String>()
        var written = CallResult(200, "{}")
        override suspend fun get(path: String): CallResult {
            asked += path
            return change(path) ?: when {
                path == ClaudeAi.Paths.ORGANIZATIONS -> CallResult(200, orgList)
                path.startsWith("v1/code/channels?") -> CallResult(200, projects())
                path.startsWith("v1/code/sessions?") -> CallResult(200, sessionList)
                path.contains("thread_roots_only") -> CallResult(200, roots)
                else -> CallResult(200, """{"data":[]}""")
            }
        }
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        override suspend fun patch(path: String, json: String) = written
        override suspend fun post(path: String, json: String) = written
    }

    private fun first(): RemoteSnapshot = runBlocking { ClaudeAiSync.refresh(Site(), org, now, minGapMillis = 0)!! }

    @Before
    fun reset() = ClaudeAiSync.clear()

    @After
    fun forget() = ClaudeAiSync.clear()

    @Test
    fun `a passing failure of the saved organization never moves the app to another one`() = runBlocking {
        val failures = listOf(
            CallResult(error = "SocketTimeoutException"), CallResult(500, ""), CallResult(503, "{}"), CallResult(429, "{}"),
            CallResult(403, "<html>Just a moment...</html>"),
        )
        failures.forEach { failure ->
            val site = Site { path -> if (path.startsWith("v1/code/channels?") && organization == org) failure else null }
            assertNull("$failure", ClaudeAiSync.read(site, org, now))
        }
    }

    @Test
    fun `an answer that can't be read keeps what was read before`() = runBlocking {
        val before = first()
        assertEquals(1, before.threads.size)
        assertEquals(2, before.sessions.size)
        // A sign-in page of a public network, or an answer cut off halfway.
        for (damaged in listOf("<html>Sign in to Wi-Fi</html>", """{"data":[{"id":"chan_1","na""", "")) {
            assertNull(ClaudeAiSync.read(Site { if (it.startsWith("v1/code/channels?")) CallResult(200, damaged) else null }, org, now + 1, before))
            val noThreads = Site { if (it.contains("thread_roots_only")) CallResult(200, damaged) else null }
            assertEquals(listOf("t1"), ClaudeAiSync.read(noThreads, org, now + 1, before)!!.threads.map { it.id })
            val noSessions = Site { if (it.startsWith("v1/code/sessions?")) CallResult(200, damaged) else null }
            assertEquals(before.sessions.map { it.id }, ClaudeAiSync.read(noSessions, org, now + 1, before)!!.sessions.map { it.id })
        }
    }

    @Test
    fun `a new session is looked for again when a thread list didn't answer`() = runBlocking {
        val broken = Site { if (it.contains("thread_roots_only")) CallResult(500, "") else null }
        val before = ClaudeAiSync.read(broken, org, now)!!
        assertEquals(emptyList<String>(), before.readAt.keys.filter { it.startsWith(RemoteThreads.UNBOUND_MARK) })
        val after = ClaudeAiSync.read(Site(), org, now + 60_000, before)!!
        assertEquals(listOf("t1"), after.threads.map { it.id })
    }

    @Test
    fun `a thread resolved while a read runs stays resolved`() = runBlocking {
        first()
        val site = Site { path ->
            // The list was made before the person resolved the thread.
            if (path.contains("thread_roots_only")) assertNotNull(ClaudeAiSync.resolve(Site(), org, "claudeai:t1"))
            null
        }
        val after = ClaudeAiSync.refresh(site, org, now + 60_000, minGapMillis = 0)!!
        assertEquals(SessionState.Done, after.threads.single().state)
        assertEquals(after, ClaudeAiSync.snapshot.value)
        // The next read starts from claude.ai's own answer again.
        assertEquals(SessionState.Waiting, ClaudeAiSync.refresh(Site(), org, now + 120_000, minGapMillis = 0)!!.threads.single().state)
    }

    @Test
    fun `a thread marked read while a read runs stays read`() = runBlocking {
        first()
        val site = Site { path ->
            if (path.contains("thread_roots_only")) assertNotNull(ClaudeAiSync.markRead(Site(), org, "claudeai:t1"))
            null
        }
        assertEquals(false, ClaudeAiSync.refresh(site, org, now + 60_000, minGapMillis = 0)!!.threads.single().hasUnread)
    }

    @Test
    fun `a read that ends after signing out or in shows and returns nothing`() = runBlocking {
        val site = Site { path ->
            if (path.contains("thread_roots_only")) ClaudeAiSync.clear()
            null
        }
        assertNull(ClaudeAiSync.refresh(site, org, now, minGapMillis = 0))
        assertNull(ClaudeAiSync.snapshot.value)
        // Nor does it count as a failed read of the new account.
        val failing = Site { ClaudeAiSync.clear(); CallResult(500, "") }
        assertNull(ClaudeAiSync.refresh(failing, org, now, minGapMillis = 0))
        assertEquals(0, ClaudeAiSync.failedReads)
    }

    @Test
    fun `outputs that didn't answer are read again next time`() = runBlocking {
        val broken = Site { if (it.endsWith("/outputs")) CallResult(500, "") else null }
        val before = ClaudeAiSync.read(broken, org, now)!!
        // Not at once: live following reads every few seconds, and claude.ai may be busy.
        val soon = Site()
        val between = ClaudeAiSync.read(soon, org, now + 5_000, before)!!
        assertTrue(soon.asked.none { it.endsWith("/outputs") })
        val site = Site()
        ClaudeAiSync.read(site, org, now + 60_000, between)
        assertTrue(site.asked.any { it.endsWith("/outputs") })
    }

    @Test
    fun `without a network a plain session is not shown as resolved`() = runBlocking {
        first()
        val offline = Site { CallResult(error = "UnknownHostException") }.apply { written = CallResult(error = "UnknownHostException") }
        assertNull(ClaudeAiSync.resolve(offline, org, "claudeai:session:session_P"))
        assertEquals(emptyMap<String, String>(), ClaudeAiSync.snapshot.value!!.dismissed)
        // Found on claude.ai, but the archive call itself didn't get through.
        val dropped = Site { CallResult(200, "{}") }.apply { written = CallResult(error = "SocketTimeoutException") }
        assertNull(ClaudeAiSync.resolve(dropped, org, "claudeai:session:session_P"))
    }

    @Test
    fun `what was stored for an earlier sign-in is not put back after a switch`() = runBlocking {
        val earlier = ClaudeAiSync.generation
        val saved = first()
        ClaudeAiSync.clear()
        ClaudeAiSync.restore(saved, earlier)
        assertNull(ClaudeAiSync.snapshot.value)
        // A read, resolve or mark-as-read that began before the switch changes nothing either.
        assertNull(ClaudeAiSync.refresh(Site(), org, now, minGapMillis = 0, generation = earlier))
        ClaudeAiSync.restore(saved)
        assertNull(ClaudeAiSync.resolve(Site(), org, "claudeai:t1", earlier))
        assertNull(ClaudeAiSync.markRead(Site(), org, "claudeai:t1", earlier))
        assertEquals(saved, ClaudeAiSync.snapshot.value)
    }

    @Test
    fun `a clock that was set back doesn't stop the reads`() = runBlocking {
        first()
        assertNotNull(ClaudeAiSync.refresh(Site(), org, now - 60 * 60_000L))
        val project = RemoteProject("p", "P", null, threadsMark = "1")
        assertEquals(false, RemoteThreads.keepsThreads(project, project, readAt = now, nowMillis = now - 1))
    }

    @Test
    fun `an answer without a list keeps what was read before`() = runBlocking {
        val before = first()
        val strange = CallResult(200, """{"message":"try later"}""")
        val noThreads = Site { if (it.contains("thread_roots_only")) strange else null }
        assertEquals(listOf("t1"), ClaudeAiSync.read(noThreads, org, now + ClaudeAiSync.FULL_READ_MS + 1, before)!!.threads.map { it.id })
        val noSessions = Site { if (it.startsWith("v1/code/sessions?")) strange else null }
        assertEquals(before.sessions.map { it.id }, ClaudeAiSync.read(noSessions, org, now + 1, before)!!.sessions.map { it.id })
    }

    @Test
    fun `the chat of a project that isn't shown is no Code session`() = runBlocking {
        val archived = """{"data":[{"id":"chan_1","name":"P","last_activity_at":"2026-12-04T11:00:00Z","last_message_seq":1},
            {"id":"chan_2","name":"Old","archived_at":"2026-12-01T11:00:00Z","last_activity_at":"2026-12-01T11:00:00Z","channel_session_id":"cse_P"}]}"""
        val site = Site { if (it.startsWith("v1/code/channels?")) CallResult(200, archived) else null }
        assertEquals(listOf("session_A"), ClaudeAiSync.read(site, org, now)!!.sessions.map { it.id })
    }

    @Test
    fun `a project's own chat, or a session claude_ai says nothing about, is never archived`() = runBlocking {
        val answers = listOf(CallResult(200, """{"id":"session_P","created_for_hearth_channel_id":"chan_2"}"""), CallResult(500, ""))
        for (answer in answers) {
            ClaudeAiSync.clear()
            first()
            val posted = mutableListOf<String>()
            val site = Site { if (it.startsWith("v1/code/sessions/")) answer else null }
            val calls = object : ClaudeAiCalls by site {
                override suspend fun post(path: String, json: String): CallResult {
                    posted += path
                    return CallResult(200, "{}")
                }
            }
            ClaudeAiSync.resolve(calls, org, "claudeai:session:session_P")
            assertEquals(emptyList<String>(), posted)
        }
    }

    @Test
    fun `a thread whose project went quiet doesn't come back as a plain session`() = runBlocking {
        val before = first()
        val quiet = """{"data":[{"id":"chan_1","name":"P","last_activity_at":"2026-11-20T11:00:00Z","last_message_seq":1}]}"""
        val site = Site { if (it.startsWith("v1/code/channels?")) CallResult(200, quiet) else null }
        val second = ClaudeAiSync.read(site, org, now + 1, before)!!
        assertEquals(listOf("session_P"), second.sessions.map { it.id })
        // Remembered, also after a restart, until the project is listed again.
        val third = ClaudeAiSync.read(site, org, now + 2, RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(second)))!!
        assertEquals(listOf("session_P"), third.sessions.map { it.id })
        val back = ClaudeAiSync.read(Site(), org, now + 3, third)!!
        assertEquals(listOf("session_A", "session_P"), back.sessions.map { it.id })
        assertEquals(listOf("t1"), back.threads.map { it.id })
    }

    @Test
    fun `check off of a plain session fails when the sign-in ended`() = runBlocking {
        first()
        val ended = CallResult(401, """{"error":{"type":"authentication_error"}}""")
        assertNull(ClaudeAiSync.resolve(Site { if (it.startsWith("v1/code/sessions/")) ended else null }, org, "claudeai:session:session_P"))
    }

    @Test
    fun `a refresh someone asked for reads every thread list again`() = runBlocking {
        // An unread thread would have its project read again anyway.
        val before = first().let { s -> s.copy(threads = s.threads.map { it.copy(hasUnread = false) }) }
        val site = Site()
        ClaudeAiSync.read(site, org, now + 1, before)
        assertTrue(site.asked.none { it.contains("thread_roots_only") })
        ClaudeAiSync.read(site, org, now + 2, before, everything = true)
        assertTrue(site.asked.any { it.contains("thread_roots_only") })
    }

    private fun sessionOfProject(id: String) = CallResult(200, """{"id":"session_P","hearth_binding":{"channel_id":"$id","thread_id":"cmsg_9"}}""")

    @Test
    fun `after a new sign-in a thread of a project that isn't listed is no plain session`() = runBlocking {
        val site = Site { if (it == ClaudeAi.Paths.session("session_P")) sessionOfProject("chan_old") else null }
        val read = ClaudeAiSync.read(site, org, now)!!
        assertEquals(listOf("session_A"), read.sessions.map { it.id })
        // Known from then on, also without asking again.
        val next = Site()
        assertEquals(listOf("session_A"), ClaudeAiSync.read(next, org, now + 60_000, read)!!.sessions.map { it.id })
        assertTrue(ClaudeAi.Paths.session("session_P") !in next.asked)
    }

    @Test
    fun `a new thread whose list didn't answer waits for the next read, a plain session shows and is asked once`() = runBlocking {
        val broken = Site {
            when {
                it.contains("thread_roots_only") -> CallResult(500, "")
                it == ClaudeAi.Paths.session("session_A") -> CallResult(200, """{"id":"session_A","created_for_hearth_channel_id":"chan_1"}""")
                else -> null
            }
        }
        val before = ClaudeAiSync.read(broken, org, now)!!
        assertEquals(listOf("session_P"), before.sessions.map { it.id })
        val site = Site()
        val after = ClaudeAiSync.read(site, org, now + 60_000, before)!!
        assertEquals(setOf("session_A", "session_P"), after.sessions.map { it.id }.toSet())
        assertTrue(ClaudeAi.Paths.session("session_P") !in site.asked)
    }

    @Test
    fun `a thread isn't marked read when its latest message couldn't be read`() = runBlocking {
        first()
        assertNull(ClaudeAiSync.markRead(Site { CallResult(429, "") }, org, "claudeai:t1"))
        assertEquals(true, ClaudeAiSync.snapshot.value!!.threads.single().hasUnread)
    }

    @Test
    fun `an organization with projects goes before one without`() = runBlocking {
        val site = Site { if (it.startsWith("v1/code/channels?") && organization == org) CallResult(200, """{"data":[]}""") else null }
        assertEquals(other, ClaudeAiSync.read(site, null, now)!!.organization)
        val none = Site { if (it.startsWith("v1/code/channels?")) CallResult(200, """{"data":[]}""") else null }
        assertEquals(org, ClaudeAiSync.read(none, null, now)!!.organization)
        assertEquals(org, none.organization)
    }

    /** One read's row of a project thread that waits without a decision card, whose session has [events]. */
    private fun waiting(bucket: String, vararg events: String, last: Int): TaskList = runBlocking {
        val session = """{"id":"session_A","title":"One","status":"active","status_bucket":"$bucket","last_event_at":"2026-12-04T11:0$last:00Z"}"""
        val site = Site {
            when {
                it.startsWith("v1/code/sessions?") -> CallResult(200, """{"data":[$session]}""")
                it.contains("/events") -> CallResult(200, """{"data":[${events.joinToString(",")}]}""")
                else -> null
            }
        }
        RemoteThreads.rows(ClaudeAiSync.read(site, org, now)).single()
    }

    private fun claude(seq: Int, call: String) =
        """{"sequence_num":$seq,"event_type":"message","payload":{"type":"assistant","message":{"content":[$call]}}}"""
    private fun bash(id: String) = """{"type":"tool_use","id":"$id","name":"Bash","input":{"command":"ls"}}"""
    private fun result(seq: Int, id: String) =
        """{"sequence_num":$seq,"event_type":"message","payload":{"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"$id","content":"ok"}]}}}"""
    private fun post(text: String) = """{"type":"tool_use","name":"mcp__hearthbot__post_message","input":{"text":"$text"}}"""
    private fun person(seq: Int) = """{"sequence_num":$seq,"event_type":"message","payload":{"type":"user","message":{"content":"ok"}}}"""

    private fun soundsAfter(first: TaskList, next: TaskList): Pair<Boolean, Boolean> {
        val mark = AlertLedger.show(null, first, AlertLedger.decide(null, first, null, 0).second, showing = false).mark
        val (sound, after) = AlertLedger.decide(first, next, mark, 10 * 60_000L)
        return sound to AlertLedger.show(first, next, after, showing = false).shown
    }

    @Test
    fun `a second permission or message of a project thread alerts, though no read saw Claude work in between`() {
        val first = waiting("blocked", claude(1, post("Started")), claude(2, bash("a")), last = 1)
        assertEquals(ThreadStatus.NeedsYou, first.apiStatus)
        val second = waiting("blocked", claude(1, post("Started")), claude(2, bash("a")), result(3, "a"), claude(4, bash("b")), last = 5)
        assertEquals(true to true, soundsAfter(first, second))
        // The person's own answer, still waiting a moment later, is no new question.
        assertEquals(false to false, soundsAfter(first, waiting("blocked", claude(1, post("Started")), claude(2, bash("a")), person(3), last = 5)))
        val asks = waiting("idle", claude(1, post("Which one?")), last = 1)
        assertEquals(true to true, soundsAfter(asks, waiting("idle", claude(1, post("Which one?")), person(2), claude(3, post("Which one?")), last = 5)))
        // A wake that posts nothing neither.
        assertEquals(false to false, soundsAfter(asks, waiting("idle", claude(1, post("Which one?")), claude(3, bash("a")), last = 5)))
        val blocked = waiting("blocked", claude(1, post("Which one?")), last = 1)
        assertEquals(false to false, soundsAfter(blocked, waiting("blocked", claude(1, post("Which one?")), claude(3, bash("a")), result(4, "a"), last = 5)))
    }

    @Test
    fun `an organization that didn't answer is never passed over for an empty one, and an empty one isn't kept`() = runBlocking {
        val busy = Site { if (it.startsWith("v1/code/channels?")) (if (organization == org) CallResult(429, "") else CallResult(200, """{"data":[]}""")) else null }
        assertNull(ClaudeAiSync.read(busy, null, now))
        val kept = mutableListOf<String>()
        val empty = Site { if (it.startsWith("v1/code/channels?")) CallResult(200, """{"data":[]}""") else null }
        assertNotNull(ClaudeAiSync.refresh(empty, null, now, { kept += it }, minGapMillis = 0))
        assertEquals(emptyList<String>(), kept)
    }

    @Test
    fun `looking up sessions stops when claude_ai is busy`() = runBlocking {
        val site = Site { if (it.startsWith("v1/code/sessions/") || it.contains("thread_roots_only")) CallResult(429, "") else null }
        ClaudeAiSync.read(site, org, now)
        assertEquals(1, site.asked.count { it == ClaudeAi.Paths.session("session_A") || it == ClaudeAi.Paths.session("session_P") })
    }

    @Test
    fun `the next of two calls made together is a new question, one that ends by itself isn't`() {
        val both = waiting("blocked", claude(1, bash("a")), claude(2, bash("b")), last = 1)
        assertEquals(true to true, soundsAfter(both, waiting("blocked", claude(1, bash("a")), claude(2, bash("b")), result(3, "a"), last = 5)))
        assertEquals(false to false, soundsAfter(both, waiting("blocked", claude(1, bash("a")), claude(2, bash("b")), result(3, "b"), last = 5)))
    }

    @Test
    fun `a helper that asks twice asks anew, though its own call stays open`() {
        fun helper(seq: Int, call: String) =
            """{"sequence_num":$seq,"event_type":"message","payload":{"type":"assistant","parent_tool_use_id":"task","message":{"content":[$call]}}}"""
        val first = waiting("blocked", claude(1, bash("task")), helper(2, bash("a")), last = 1)
        val second = waiting("blocked", claude(1, bash("task")), helper(2, bash("a")), result(3, "a"), helper(4, bash("b")), last = 5)
        assertEquals(true to true, soundsAfter(first, second))
    }

    @Test
    fun `an earlier question that still stands after a permission doesn't sound again`() {
        val permission = waiting("blocked", claude(1, post("Which one?")), claude(3, bash("a")), last = 1)
        val back = waiting("idle", claude(1, post("Which one?")), claude(3, bash("a")), result(4, "a"), last = 5)
        assertEquals(false, soundsAfter(permission, back).first)
    }

    @Test
    fun `an ended session of a thread doesn't hide that the other one asks again`() {
        fun two(vararg events: String, last: Int): TaskList = runBlocking {
            fun session(id: String, bucket: String, at: String) =
                """{"id":"$id","title":"One","status":"active","status_bucket":"$bucket","last_event_at":"$at"}"""
            val site = Site {
                when {
                    it.startsWith("v1/code/sessions?") -> CallResult(
                        200,
                        """{"data":[${session("session_A", "blocked", "2026-12-04T11:0$last:00Z")},${session("session_B", "completed", "2026-12-04T10:00:00Z")}]}""",
                    )
                    it.contains("/events") -> CallResult(200, """{"data":[${events.joinToString(",")}]}""")
                    else -> null
                }
            }
            val read = ClaudeAiSync.read(site, org, now)!!
            val threads = read.threads.map { it.copy(sessionIds = listOf("session_A", "session_B")) }
            RemoteThreads.rows(threads, now, read.sessions, read.projects).single()
        }
        val first = two(claude(1, bash("a")), last = 1)
        assertEquals(true to true, soundsAfter(first, two(claude(1, bash("a")), result(2, "a"), claude(3, bash("b")), last = 5)))
    }

    @Test
    fun `a session that waits is read before many that work`() = runBlocking {
        val sessions = (1..12).map { """{"id":"session_$it","status":"active","status_bucket":"${if (it == 12) "blocked" else "working"}","last_event_at":"2026-12-04T11:01:00Z"}""" }
        val site = Site { if (it.startsWith("v1/code/sessions?")) CallResult(200, """{"data":[${sessions.joinToString(",")}]}""") else null }
        val read = ClaudeAiSync.read(site, org, now)!!
        assertEquals(true, read.sessions.single { it.id == "session_12" }.eventsRead)
        // The next read takes the ones that were passed over.
        val next = ClaudeAiSync.read(site, org, now, read)!!
        assertEquals(emptyList<String>(), next.sessions.filterNot { it.eventsRead }.map { it.id })
    }

    @Test
    fun `events that weren't read tell nothing about a new question`() {
        val first = waiting("blocked", claude(1, post("Which one?")), last = 1)
        val unread = first.copy(asked = null)
        val mark = AlertLedger.decide(null, unread, AlertMark(asked = null), 0).second
        assertEquals(false, AlertLedger.decide(unread, first, mark, 10 * 60_000L).first)
    }

    @Test
    fun `the stored organization gives way when it is empty and another has projects`() = runBlocking {
        val nothing = CallResult(200, """{"data":[]}""")
        val site = Site { if (organization == org && (it.startsWith("v1/code/channels?") || it.startsWith("v1/code/sessions?"))) nothing else null }
        assertEquals(other, ClaudeAiSync.read(site, org, now)!!.organization)
        // Sessions of its own, or no other with projects: it stays.
        val sessionsOnly = Site { if (organization == org && it.startsWith("v1/code/channels?")) nothing else null }
        assertEquals(org, ClaudeAiSync.read(sessionsOnly, org, now)!!.organization)
        val alone = Site { if (it.startsWith("v1/code/channels?") || it.startsWith("v1/code/sessions?")) nothing else null }
        assertEquals(org, ClaudeAiSync.read(alone, org, now)!!.organization)
        assertEquals(org, alone.organization)
    }

    @Test
    fun `one refused look-up doesn't stop the others`() = runBlocking {
        val refusal = CallResult(403, """{"type":"error","error":{"type":"permission_error"}}""")
        val site = Site { if (it.startsWith("v1/code/sessions/") && !it.contains("/events")) refusal else null }
        val read = ClaudeAiSync.read(site, org, now)!!
        val again = Site()
        ClaudeAiSync.read(again, org, now + 60_000, read)
        assertTrue(ClaudeAi.Paths.session("session_P") !in again.asked)
    }
}
