package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.tasks.SessionState

class ProjectOverviewTest {
    private val quiet = RemoteProject("chan_q", "Quiet", "2026-12-02T11:00:00Z")
    private val busy = RemoteProject("chan_b", "Busy", "2026-12-01T09:00:00Z", hasUnread = true)
    private val asking = RemoteProject("chan_a", "Asking", "2026-11-30T09:00:00Z")

    private fun thread(id: String, project: RemoteProject, status: String, sessions: List<String> = emptyList(), at: String? = null, unread: Boolean = false, buckets: List<String> = emptyList()) =
        RemoteThread(id, project, "Thread $id", status, waitsOnPrompt = false, anyWorking = false, sessionIds = sessions, updatedAt = at, hasUnread = unread, buckets = buckets)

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
        val busyRow = ProjectOverview.project(snapshot, "chan_b")!!
        assertEquals(1, busyRow.waiting)
        assertEquals(1, busyRow.working)
        assertEquals(2, busyRow.open)
        val quietRow = ProjectOverview.project(snapshot, "chan_q")!!
        assertEquals(0, quietRow.waiting)
        assertEquals(1, quietRow.open)
    }

    @Test
    fun `threads sort by section, then newest first, with the session's steps title`() {
        val list = ProjectOverview.threads(snapshot, "chan_b")
        // Working comes before Ready for review, as in the Claude app's thread list.
        assertEquals(listOf("b1", "b2", "b3"), list.map { it.id })
        assertEquals(ThreadStatus.Working, list[0].status)
        assertEquals(ThreadStatus.ReadyForReview, list[1].status)
        assertEquals("Fix the widget", list[1].title)
        assertEquals("https://claude.ai/code/session_waits", list[1].url)
        assertNull(list[0].url)
    }

    @Test
    fun `unread comes straight from has_unread on the project or its threads`() {
        val byId = ProjectOverview.projects(snapshot).associateBy { it.id }
        assertTrue(byId.getValue("chan_b").unread)
        assertTrue(byId.getValue("chan_a").unread)
        assertTrue(!byId.getValue("chan_q").unread)
        assertTrue(ProjectOverview.threads(snapshot, "chan_a").single().unread)
    }

    @Test
    fun `nothing without a snapshot`() {
        assertEquals(emptyList<ProjectOverview.Project>(), ProjectOverview.projects(null))
        assertEquals(emptyList<ProjectOverview.Thread>(), ProjectOverview.threads(null, "chan_b"))
    }

    @Test
    fun `a thread row carries the thread's key and state for the row actions`() {
        val row = ProjectOverview.threads(snapshot, "chan_a").single().row
        assertEquals("claudeai:a1", row.key)
        assertEquals(SessionState.Waiting, row.state)
    }
}
