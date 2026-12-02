package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.Review
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

class PullRequestsTest {
    private val ref = PrRef("wimvdon", "clauder", 63)

    @Test
    fun `a pull request is found in a subscribe call and in links`() {
        assertEquals(ref, PullRequests.fromSubscribe(JSONObject("""{"owner":"wimvdon","repo":"clauder","pullNumber":63}""")))
        assertNull(PullRequests.fromSubscribe(JSONObject("""{"owner":"wimvdon","repo":"clauder"}""")))
        assertEquals(
            listOf(ref, PrRef("a", "b", 2)),
            PullRequests.inText("See https://github.com/wimvdon/clauder/pull/63 and https://github.com/a/b/pull/2/checks"),
        )
        assertEquals(ref, PrRef.fromKey(ref.key))
        assertEquals("https://github.com/wimvdon/clauder/pull/63", ref.url)
    }

    @Test
    fun `the lookup answer gives state, checks and review`() {
        val open = PullRequests.status("""{"pull_request":{"state":"open","merged":false,"ci_status":"failure","review_decision":"APPROVED"}}""", ref)
        assertEquals(PullRequest(63, ref.url, PrState.Open, CiState.Failed, Review.Approved), open)

        val merged = PullRequests.status("""{"state":"closed","merged_at":"2026-12-02T10:00:00Z"}""", ref)
        assertEquals(PrState.Merged, merged?.state)

        val runs = PullRequests.status(
            """{"state":"OPEN","checks":[{"status":"completed","conclusion":"success"},{"status":"in_progress","conclusion":null}]}""",
            ref,
        )
        assertEquals(CiState.Running, runs?.ci)

        val rollup = PullRequests.status("""{"state":"open","statusCheckRollup":{"state":"SUCCESS"}}""", ref)
        assertEquals(CiState.Passed, rollup?.ci)

        assertNull(PullRequests.status("""{"title":"no state"}""", ref))
        assertNull(PullRequests.status("not json", ref))
    }

    @Test
    fun `a project list links pull requests to threads`() {
        val listed = PullRequests.listed(
            """{"data":[
                {"thread_id":"cmsg_7","url":"https://github.com/wimvdon/clauder/pull/63","state":"open","ci_status":"pending"},
                {"pull_request":{"number":5,"repo":"a/b","state":"closed"}},
                {"note":"no pull request"}
            ]}""",
        )
        assertEquals(2, listed.size)
        assertEquals(setOf("cmsg_7"), listed[0].ids)
        assertEquals(CiState.Running, listed[0].pr?.ci)
        assertEquals(PrRef("a", "b", 5), listed[1].ref)
        assertEquals(PrState.Closed, listed[1].pr?.state)
        assertEquals(emptyList<PullRequests.Listed>(), PullRequests.listed("oops"))
    }

    @Test
    fun `alerts come for new CI failures and merges only`() {
        val open = PullRequest(1, "u1", PrState.Open, CiState.Running)
        val before = mapOf("a" to open, "b" to open, "c" to open.copy(ci = CiState.Failed))
        val after = mapOf(
            "a" to open.copy(ci = CiState.Failed),
            "b" to open.copy(state = PrState.Merged),
            "c" to open.copy(ci = CiState.Failed),
            "new" to open.copy(ci = CiState.Failed),
        )
        val alerts = PullRequests.alerts(before, after)
        assertEquals(listOf(PullRequests.Alert.Kind.CiFailed, PullRequests.Alert.Kind.Merged), alerts.map { it.kind })
    }

    @Test
    fun `json keeps a pull request`() {
        val pr = PullRequest(63, ref.url, PrState.Open, CiState.Passed, Review.ChangesRequested)
        assertEquals(pr, PullRequests.fromJson(PullRequests.toJson(pr)))
    }

    private val project = RemoteProject("chan_1", "Clauder", "2026-12-02T10:00:00Z")
    private val now = java.time.Instant.parse("2026-12-02T12:00:00Z").toEpochMilli()

    private fun calls(answers: Map<String, String>, asked: MutableList<String>) = object : ClaudeAiCalls {
        override var organization: String? = null
        override suspend fun get(path: String): CallResult {
            asked += path
            return answers[path]?.let { CallResult(200, it) } ?: CallResult(404, "")
        }
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
    }

    @Test
    fun `extras read outputs, the project list and each pull request for shown threads`() = runBlocking {
        val working = RemoteThread(
            "cmsg_7", project, "Working", "working", waitsOnPrompt = false, anyWorking = true,
            sessionIds = listOf("cse_A"), updatedAt = "2026-12-02T11:00:00Z",
        )
        val done = working.copy(id = "cmsg_8", status = "resolved", anyWorking = false)
        val outputs = ClaudeAi.Paths.threadOutputs("chan_1", "cmsg_7")
        val answers = mapOf(
            outputs to """{"data":[{"kind":"frame","ref":"https://claude.ai/artifact/x","title":"Mockup"},
                {"kind":"link","ref":"https://github.com/wimvdon/clauder/pull/63"},{"kind":"file","ref":"/mnt/project-files/a.md"}]}""",
            ClaudeAi.Paths.pullRequest("wimvdon", "clauder", 63) to """{"state":"open","ci_status":"success"}""",
        )
        val asked = mutableListOf<String>()
        val snapshot = RemoteSnapshot(listOf(working, done), now, "org", listOf(project))
        val read = ClaudeAiExtras.read(calls(answers, asked), snapshot, now)

        val thread = read.threads.first { it.id == "cmsg_7" }
        assertEquals(listOf("https://claude.ai/artifact/x"), thread.outputs.map { it.url })
        assertEquals("wimvdon/clauder#63", thread.prKey)
        assertEquals(CiState.Passed, read.pullRequests["wimvdon/clauder#63"]?.ci)
        assertTrue(ClaudeAi.Paths.threadOutputs("chan_1", "cmsg_8") !in asked)
        assertTrue(ClaudeAi.Paths.projectPullRequests("chan_1") in asked)

        val row = RemoteThreads.rows(read).single()
        assertEquals(63, row.pr?.number)
        assertEquals(listOf("Mockup"), row.outputs.map { it.title })

        // A minute later nothing is read again: the thread didn't change and the pull request is fresh.
        asked.clear()
        ClaudeAiExtras.read(calls(answers, asked), read, now + 30_000)
        assertEquals(emptyList<String>(), asked)

        // Kept between app starts.
        val restored = RemoteThreads.snapshotFromJson(RemoteThreads.snapshotToJson(read))
        assertEquals(read.pullRequests, restored?.pullRequests)
        assertEquals(read.threads.first().outputs, restored?.threads?.first()?.outputs)
        assertEquals(read.readAt, restored?.readAt)
    }

    @Test
    fun `a session's events name the pull request it watches`() {
        val body = """{"data":[
            {"sequence_num":1,"payload":{"content":[{"type":"tool_use","name":"mcp__hearthbot__post_message","input":{"text":"Opened https://github.com/a/b/pull/9"}}]}},
            {"sequence_num":2,"payload":{"content":[{"type":"tool_use","name":"mcp__claude-code-remote__subscribe_pr_activity","input":{"owner":"wimvdon","repo":"clauder","pullNumber":63}}]}}
        ]}"""
        assertEquals("wimvdon/clauder#63", RemoteSessions.progress(body).prRef)
        val linkedOnly = """{"data":[{"sequence_num":1,"payload":{"content":[{"type":"tool_use","name":"mcp__hearthbot__post_message","input":{"text":"Opened https://github.com/a/b/pull/9"}}]}}]}"""
        assertEquals("a/b#9", RemoteSessions.progress(linkedOnly).prRef)
    }

    @Test
    fun `a pull request alert opens its thread, even an idle one, and the pull request only without one`() {
        val pr = PullRequest(63, ref.url, PrState.Merged, CiState.Passed, null)
        val alert = PullRequests.Alert(pr, PullRequests.Alert.Kind.Merged)
        val thread = TaskList(
            key = "k", title = "Fix links", url = "https://claude.ai/code/session_abc", state = SessionState.Idle,
            seq = 0, updatedAt = "t", tasks = emptyList(), pr = pr,
        )
        val other = thread.copy(key = "o", url = "https://claude.ai/code/session_other", pr = null)

        assertEquals(thread, PullRequests.threadFor(alert, listOf(other, thread)))
        assertEquals("https://claude.ai/code/session_abc", PullRequests.openUrl(alert, thread))
        assertNull(PullRequests.threadFor(alert, listOf(other)))
        assertEquals(ref.url, PullRequests.openUrl(alert, null))
        assertEquals(ref.url, PullRequests.openUrl(alert, thread.copy(url = null)))
    }
}
