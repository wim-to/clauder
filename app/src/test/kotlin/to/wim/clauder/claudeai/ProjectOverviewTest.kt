package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.SessionState

class ProjectOverviewTest {
    private val quiet = RemoteProject("chan_q", "Quiet", "2026-12-02T11:00:00Z")
    private val busy = RemoteProject("chan_b", "Busy", "2026-12-01T09:00:00Z", hasUnread = true)
    private val asking = RemoteProject("chan_a", "Asking", "2026-11-30T09:00:00Z")

    private fun thread(id: String, project: RemoteProject, status: String, sessions: List<String> = emptyList(), at: String? = null, unread: Boolean = false) =
        RemoteThread(id, project, "Thread $id", status, waitsOnPrompt = false, anyWorking = false, sessionIds = sessions, updatedAt = at, hasUnread = unread)

    private val snapshot = RemoteSnapshot(
        threads = listOf(
            thread("q1", quiet, "idle"),
            thread("q2", quiet, "resolved"),
            thread("b1", busy, "working", at = "2026-12-01T09:00:00Z"),
            thread("b2", busy, "idle", listOf("cse_waits"), at = "2026-12-01T08:00:00Z"),
            thread("b3", busy, "resolved", at = "2026-12-01T10:00:00Z"),
            thread("a1", asking, "needs_input", unread = true),
        ),
        fetchedAtMillis = 0,
        organization = "org",
        projects = listOf(quiet, busy, asking),
        sessions = listOf(
            RemoteSession("session_waits", "Session title", "idle", "needs_input", null, null, null, null, stepsTitle = "Fix the widget"),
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
        assertTrue(busyRow.unread)
        val quietRow = ProjectOverview.project(snapshot, "chan_q")!!
        assertEquals(0, quietRow.waiting)
        assertEquals(1, quietRow.open)
        assertEquals(false, quietRow.unread)
    }

    @Test
    fun `a project is unread when one of its threads is`() {
        assertTrue(ProjectOverview.project(snapshot, "chan_a")!!.unread)
    }

    @Test
    fun `a read thread has no dot, even when its session's own flag still says unread`() {
        val read = snapshot.copy(
            threads = listOf(thread("r1", quiet, "resolved", listOf("session_seen"))),
            sessions = listOf(RemoteSession("session_seen", "Seen", "idle", "completed", null, null, null, null, unread = true)),
        )
        assertEquals(false, ProjectOverview.threads(read, "chan_q").single().unread)
        assertEquals(false, ProjectOverview.project(read, "chan_q")!!.unread)
        val unread = read.copy(threads = read.threads.map { it.copy(hasUnread = true) })
        assertTrue(ProjectOverview.threads(unread, "chan_q").single().unread)
    }

    @Test
    fun `threads sort by state, then newest first, with the session's steps title`() {
        val list = ProjectOverview.threads(snapshot, "chan_b")
        assertEquals(listOf("b2", "b1", "b3"), list.map { it.id })
        assertEquals(SessionState.Waiting, list[0].state)
        assertEquals("Fix the widget", list[0].title)
        assertEquals("https://claude.ai/code/session_waits", list[0].url)
        assertNull(list[1].url)
    }

    @Test
    fun `nothing without a snapshot`() {
        assertEquals(emptyList<ProjectOverview.Project>(), ProjectOverview.projects(null))
        assertEquals(emptyList<ProjectOverview.Thread>(), ProjectOverview.threads(null, "chan_b"))
    }
}
