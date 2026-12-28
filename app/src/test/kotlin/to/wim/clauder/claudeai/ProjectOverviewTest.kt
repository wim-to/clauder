package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.ProjectLook

class ProjectOverviewTest {
    private fun project(snapshot: RemoteSnapshot?, id: String) = ProjectOverview.projects(snapshot).firstOrNull { it.id == id }

    private fun threads(snapshot: RemoteSnapshot?, id: String) = OpenList.of(RemoteThreads.rows(snapshot, includeInactive = true), id)

    private val quiet = RemoteProject("chan_q", "Quiet", "2026-12-02T11:00:00Z")
    private val busy = RemoteProject("chan_b", "Busy", "2026-12-01T09:00:00Z", hasUnread = true)
    private val asking = RemoteProject("chan_a", "Asking", "2026-11-30T09:00:00Z")

    private fun thread(id: String, project: RemoteProject, status: String, sessions: List<String> = emptyList(), at: String? = null, unread: Boolean = false, buckets: List<String> = emptyList()) =
        RemoteThread(id, project, "Thread $id", status, sessionIds = sessions, updatedAt = at, hasUnread = unread, buckets = buckets)

    private val snapshot = RemoteSnapshot(
        threads = listOf(
            thread("q1", quiet, "idle"),
            thread("q2", quiet, "resolved"),
            thread("b1", busy, "working", at = "2026-12-01T09:00:00Z"),
            thread("b2", busy, "idle", listOf("cse_waits"), at = "2026-12-01T08:00:00Z", buckets = listOf("review_ready")),
            thread("b3", busy, "resolved", at = "2026-12-01T10:00:00Z"),
            thread("a1", asking, "needs_input", unread = true),
        ),
        fetchedAtMillis = 0,
        organization = "org",
        projects = listOf(quiet, busy, asking),
        sessions = listOf(
            RemoteSession("session_waits", "Session title", "idle", "review_ready", null, null, null, null, stepsTitle = "Fix the widget"),
        ),
    )

    @Test
    fun `projects that wait for you come first, then working, then by activity`() {
        val list = ProjectOverview.projects(snapshot)
        assertEquals(listOf("chan_b", "chan_a", "chan_q"), list.map { it.id })
    }

    @Test
    fun `counts use the bound session's state, and leave resolved threads out of open`() {
        val busyRow = project(snapshot, "chan_b")!!
        // Ready for review is counted on its own, as on the Sessions screen, not as waiting on you.
        assertEquals(0, busyRow.waiting)
        assertEquals(1, busyRow.review)
        assertEquals(1, busyRow.working)
        assertEquals(1, project(snapshot, "chan_a")!!.waiting)
        assertEquals(2, busyRow.open)
        val quietRow = project(snapshot, "chan_q")!!
        assertEquals(0, quietRow.waiting)
        assertEquals(1, quietRow.open)
    }

    @Test
    fun `a project's threads are the Sessions rows of that project, with the session's steps title`() {
        val list = threads(snapshot, "chan_b").associateBy { it.key }
        assertEquals(setOf("claudeai:b1", "claudeai:b2", "claudeai:b3"), list.keys)
        assertEquals(ThreadStatus.Working, list.getValue("claudeai:b1").apiStatus)
        assertEquals(ThreadStatus.ReadyForReview, list.getValue("claudeai:b2").apiStatus)
        assertEquals("Fix the widget", list.getValue("claudeai:b2").title)
        assertEquals("https://claude.ai/code/session_waits", list.getValue("claudeai:b2").url)
        assertNull(list.getValue("claudeai:b1").url)
        assertTrue(list.values.all { it.projectId == "chan_b" })
    }

    @Test
    fun `unread comes straight from has_unread on the project or its threads`() {
        val byId = ProjectOverview.projects(snapshot).associateBy { it.id }
        assertTrue(byId.getValue("chan_b").unread)
        assertTrue(byId.getValue("chan_a").unread)
        assertTrue(!byId.getValue("chan_q").unread)
        assertTrue(threads(snapshot, "chan_a").single().unread)
    }

    @Test
    fun `nothing without a snapshot`() {
        assertEquals(emptyList<ProjectOverview.Project>(), ProjectOverview.projects(null))
        assertEquals(emptyList<TaskList>(), threads(null, "chan_b"))
    }

    @Test
    fun `a thread row carries the thread's key and state for the row actions`() {
        val row = threads(snapshot, "chan_a").single()
        assertEquals("claudeai:a1", row.key)
        assertEquals(SessionState.Waiting, row.state)
    }

    @Test
    fun `a project carries the icon and colour picked in claude ai, and when it last changed`() {
        val tinted = RemoteProject("chan_t", "Tinted", "2026-12-02T11:00:00Z", icon = "calendar", color = "blue")
        val project = ProjectOverview.projects(snapshot.copy(projects = listOf(tinted))).single()
        assertEquals(ProjectLook(ProjectLook.Glyph.Calendar, ProjectLook.Tint.Blue), project.look)
        assertEquals(java.time.Instant.parse("2026-12-02T11:00:00Z").toEpochMilli(), project.lastActivityMillis)
        assertNull(project.copy(lastActivityAt = "later").lastActivityMillis)
    }
}
