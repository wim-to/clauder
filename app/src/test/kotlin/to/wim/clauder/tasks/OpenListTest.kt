package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.tasks.OpenList.Part
import to.wim.clauder.tasks.OpenList.Row
import to.wim.clauder.tasks.OpenList.View

class OpenListTest {
    private fun list(
        key: String,
        status: ThreadStatus,
        updatedAt: String = "2026-12-02T14:00:00Z",
        projectId: String? = "chan_a",
        repo: String? = null,
    ) = TaskList(
        key, key, null, status.state, 1, updatedAt, tasks = emptyList(), status = status,
        project = projectId?.let { "Name $it" }, projectId = projectId, repo = repo,
    )

    private fun project(id: String, lastActivityAt: String? = null) =
        ProjectOverview.Project(id, "Name $id", waiting = 0, working = 0, open = 0, unread = false, lastActivityAt = lastActivityAt)

    private val waitOld = list("waitOld", ThreadStatus.NeedsYou, "2026-11-30T10:00:00Z")
    private val waitNew = list("waitNew", ThreadStatus.NeedsInput, "2026-12-02T14:30:00Z")
    private val review = list("review", ThreadStatus.ReadyForReview, "2026-12-02T15:00:00Z")
    private val failed = list("failed", ThreadStatus.Failed, "2026-12-02T16:00:00Z", projectId = "chan_b")
    private val idle = list("idle", ThreadStatus.Idle, "2026-12-02T17:00:00Z")
    private val working = list("working", ThreadStatus.Working, "2026-12-02T18:00:00Z")
    private val resolved = list("resolved", ThreadStatus.Resolved)
    private val archived = list("archived", ThreadStatus.Archived)
    private val all = listOf(archived, resolved, working, idle, failed, review, waitNew, waitOld)

    @Test
    fun `what waits comes first, then what to review, then what failed`() {
        val content = OpenList.content(all)
        assertEquals(listOf("waitNew", "waitOld", "review", "failed"), content.urgent.map { it.key })
        assertEquals(listOf("idle"), content.idle.map { it.key })
        assertEquals(listOf("working"), content.working.map { it.key })
        assertEquals(listOf("resolved"), content.checked.map { it.key })
    }

    @Test
    fun `the count leaves out threads Claude works on and checked-off ones`() {
        assertEquals(5, OpenList.content(all).openCount)
        assertEquals(0, OpenList.content(listOf(working, resolved, archived)).openCount)
    }

    @Test
    fun `open threads have no header, the other parts do, and checked-off ones start folded`() {
        assertEquals(
            listOf(
                Row.Thread(Part.Open, waitNew, 0, 4),
                Row.Thread(Part.Open, waitOld, 1, 4),
                Row.Thread(Part.Open, review, 2, 4),
                Row.Thread(Part.Open, failed, 3, 4),
                Row.Header(Part.Idle, 1),
                Row.Thread(Part.Idle, idle, 0, 1),
                Row.Header(Part.Working, 1),
                Row.Thread(Part.Working, working, 0, 1),
                Row.Header(Part.Checked, 1, open = false),
            ),
            OpenList.rows(OpenList.content(all)),
        )
    }

    @Test
    fun `with nothing open it says so first, with how many threads still run`() {
        assertEquals(
            listOf(Row.AllDone(1), Row.Header(Part.Working, 1), Row.Thread(Part.Working, working, 0, 1)),
            OpenList.rows(OpenList.content(listOf(working))),
        )
        assertEquals(listOf(Row.AllDone(0)), OpenList.rows(OpenList.content(emptyList())))
        // An idle thread is still open.
        assertTrue(OpenList.rows(OpenList.content(listOf(idle))).none { it is Row.AllDone })
    }

    @Test
    fun `unfolded, checked-off threads show the newest five and then show more`() {
        val content = OpenList.content((1..8).map { list("d$it", ThreadStatus.Resolved, "2026-12-0${9 - it}T10:00:00Z") }.shuffled())
        val rows = OpenList.rows(content, setOf(Part.Checked))
        assertEquals(listOf("d1", "d2", "d3", "d4", "d5"), OpenList.shownLists(rows).map { it.key })
        assertEquals(Row.Thread(Part.Checked, content.checked[4], 4, 5), rows[rows.size - 2])
        assertEquals(Row.More(Part.Checked, 3), rows.last())
        val every = OpenList.rows(content, setOf(Part.Checked), whole = setOf(Part.Checked))
        assertEquals(8, OpenList.shownLists(every).size)
        assertTrue(every.none { it is Row.More })
        val five = OpenList.content(content.checked.take(5))
        assertTrue(OpenList.rows(five, setOf(Part.Checked)).none { it is Row.More })
    }

    private val prOpen = list("prOpen", ThreadStatus.Resolved, "2026-12-01T10:00:00Z").copy(pr = pr(1, PrState.Open))
    private val prMerged = list("prMerged", ThreadStatus.Idle, "2026-12-02T10:00:00Z", projectId = "chan_b").copy(pr = pr(2, PrState.Merged))
    private val page = list("page", ThreadStatus.Working).copy(outputs = listOf(OutputLink("https://claude.ai/artifact/1", "Page")))

    private fun pr(number: Int, state: PrState) = PullRequest(number, "https://github.com/x/y/pull/$number", state, null)

    @Test
    fun `the threads don't list what they delivered, which has its own two views`() {
        val content = OpenList.content(listOf(prOpen, prMerged, page))
        val threads = OpenList.rows(View.Threads, content, setOf(Part.Checked))
        assertEquals(OpenList.rows(content, setOf(Part.Checked)), threads)
        assertTrue(threads.none { it is Row.Pr || it is Row.Output })
        assertTrue(OpenList.rows(View.PullRequests, content).all { it is Row.Pr })
        assertEquals(listOf(Row.Output(content.outputs.single(), 0, 1)), OpenList.rows(View.Library, content))
    }

    @Test
    fun `an open pull request comes before a newer one that is merged`() {
        val rows = OpenList.rows(View.PullRequests, OpenList.content(listOf(prOpen, prMerged)))
        assertEquals(listOf(1, 2), rows.filterIsInstance<Row.Pr>().map { it.item.pr.number })
        assertEquals(listOf(0 to 2, 1 to 2), rows.filterIsInstance<Row.Pr>().map { it.index to it.count })
    }

    @Test
    fun `without anything delivered both views say so`() {
        val content = OpenList.content(listOf(idle))
        assertEquals(listOf(Row.Nothing(View.PullRequests)), OpenList.rows(View.PullRequests, content))
        assertEquals(listOf(Row.Nothing(View.Library)), OpenList.rows(View.Library, content))
        // Threads that are all checked off or gone say so in their own way.
        assertEquals(listOf(Row.AllDone(0)), OpenList.rows(View.Threads, OpenList.content(emptyList())))
    }

    @Test
    fun `a project's views hold only what its own threads delivered`() {
        val content = OpenList.content(OpenList.of(listOf(prOpen, prMerged, page), "chan_b"))
        assertEquals(listOf(2), OpenList.rows(View.PullRequests, content).filterIsInstance<Row.Pr>().map { it.item.pr.number })
        assertEquals(listOf(Row.Nothing(View.Library)), OpenList.rows(View.Library, content))
    }

    @Test
    fun `what a thread delivered stays while its Undo shows`() {
        val content = OpenList.content(emptyList(), delivered = listOf(prMerged))
        assertEquals(0, content.openCount)
        assertEquals(listOf(2), content.prs.map { it.pr.number })
    }

    @Test
    fun `select all leaves out folded threads`() {
        val content = OpenList.content(all)
        assertTrue("resolved" !in OpenList.shownLists(OpenList.rows(content)).map { it.key })
        assertTrue("resolved" in OpenList.shownLists(OpenList.rows(content, setOf(Part.Checked))).map { it.key })
    }

    @Test
    fun `row keys are unique`() {
        val lists = all + (1..7).map {
            list("b$it", ThreadStatus.Resolved).copy(pr = pr(it, PrState.Merged), outputs = listOf(OutputLink("https://claude.ai/artifact/$it", null)))
        }
        val keys = View.entries.flatMap { OpenList.rows(it, OpenList.content(lists), Part.entries.toSet()) }.map(OpenList::key)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `a filter shows only its project, and without one everything shows`() {
        assertEquals(listOf("failed"), OpenList.of(all, "chan_b").map { it.key })
        assertEquals(all, OpenList.of(all, null))
    }

    @Test
    fun `every project is a filter with its open count, the latest activity first`() {
        val projects = listOf(
            project("chan_a", "2026-12-01T10:00:00Z"),
            project("chan_b", "2026-12-02T10:00:00Z"),
            project("chan_quiet", null),
        )
        val groups = OpenList.groups(all, projects)
        assertEquals(listOf("chan_b" to 1, "chan_a" to 4, "chan_quiet" to 0), groups.map { it.id to it.open })
        // Checking off doesn't move a filter.
        val left = all.filter { it.key != "failed" }
        assertEquals(groups.map { it.id }, OpenList.groups(left, projects).map { it.id })
    }

    @Test
    fun `plain sessions filter on their repository, and one without a repository on nothing`() {
        val session = list("s", ThreadStatus.Idle, projectId = null, repo = "clauder")
        val other = list("t", ThreadStatus.NeedsInput, projectId = null, repo = "clauder")
        val bare = list("u", ThreadStatus.Idle, projectId = null)
        val lists = listOf(session, other, bare, idle)
        val groups = OpenList.groups(lists, listOf(project("chan_a")))
        assertEquals(listOf("Name chan_a" to 1, "clauder" to 2), groups.map { it.name to it.open })
        assertNull(groups.last().projectId)
        assertEquals(listOf("s", "t"), OpenList.of(lists, groups.last().id).map { it.key })
        assertNull(OpenList.groupId(bare))
    }

    @Test
    fun `a project missing from claude_ai's project list still gets its filter from its threads`() {
        val groups = OpenList.groups(all, listOf(project("chan_a")))
        assertEquals(listOf("chan_a", "chan_b"), groups.map { it.id })
        assertEquals("chan_b", groups.last().projectId)
    }

    @Test
    fun `a filter for a project that is gone falls away once claude_ai was read`() {
        val groups = OpenList.groups(all, emptyList())
        assertEquals("chan_a", OpenList.filter("chan_a", groups, read = true))
        assertNull(OpenList.filter("chan_gone", groups, read = true))
        // A shortcut opens the app before anything is read: the filter waits for it.
        assertEquals("chan_gone", OpenList.filter("chan_gone", emptyList(), read = false))
        assertNull(OpenList.filter(null, groups, read = true))
    }
}
