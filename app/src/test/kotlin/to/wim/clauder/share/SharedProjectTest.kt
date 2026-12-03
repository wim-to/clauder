package to.wim.clauder.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.claudeai.RemoteProject
import to.wim.clauder.claudeai.RemoteSnapshot
import to.wim.clauder.claudeai.RemoteThread
import to.wim.clauder.share.SharedProject.Mark
import to.wim.clauder.tasks.ProjectLook

class SharedProjectTest {
    @Test
    fun `a waiting count beats the spinner, and the spinner beats the dot`() {
        assertEquals(Mark.Waiting, SharedProject.markOf(waiting = 2, working = 1, unread = true))
        assertEquals(Mark.Working, SharedProject.markOf(waiting = 0, working = 1, unread = true))
        assertEquals(Mark.Unread, SharedProject.markOf(waiting = 0, working = 0, unread = true))
        assertEquals(Mark.None, SharedProject.markOf(waiting = 0, working = 0, unread = false))
    }

    @Test
    fun `a project row carries its mark, counts, look, time and link`() {
        val project = ProjectOverview.Project(
            id = "chan_1", name = "Clauder", waiting = 0, working = 2, open = 3, unread = true,
            lastActivityAt = "2026-12-03T10:00:00Z", look = ProjectLook(ProjectLook.Glyph.Code, ProjectLook.Tint.Blue),
        )
        val shared = SharedProject.of(project)
        assertEquals(Mark.Working, shared.mark)
        assertArrayEquals(
            arrayOf<Any>("chan_1", "Clauder", "working", 0, 2, 1, "code", "blue", 1_796_292_000_000L, "https://claude.ai/code/project/chan_1"),
            shared.row(),
        )
    }

    @Test
    fun `columns stay in the order Assistant reads them`() {
        assertArrayEquals(
            arrayOf("id", "name", "mark", "waiting", "working", "unread", "icon", "color", "last_activity", "url"),
            SharedProject.COLUMNS,
        )
        assertEquals(listOf("waiting", "working", "unread", "none"), Mark.entries.map { it.value })
    }

    @Test
    fun `no time reads as zero`() {
        val project = ProjectOverview.Project("chan_1", "P", 0, 0, 0, false, null)
        assertEquals(0L, SharedProject.of(project).lastActivity)
        assertEquals(Mark.None, SharedProject.of(project).mark)
    }

    @Test
    fun `projects keep the Projects screen's order`() {
        val quiet = RemoteProject("chan_q", "Quiet", "2026-12-02T11:00:00Z", hasUnread = true)
        val asking = RemoteProject("chan_a", "Asking", "2026-11-30T09:00:00Z")
        val snapshot = RemoteSnapshot(
            threads = listOf(
                RemoteThread("a1", asking, "Thread", "needs_input", waitsOnPrompt = false, anyWorking = false, sessionIds = emptyList(), updatedAt = null),
            ),
            fetchedAtMillis = 0,
            organization = "org",
            projects = listOf(quiet, asking),
        )
        val shared = SharedProject.all(ProjectOverview.projects(snapshot))
        assertEquals(listOf("chan_a" to Mark.Waiting, "chan_q" to Mark.Unread), shared.map { it.id to it.mark })
        assertEquals(1, shared.first().waiting)
    }
}
