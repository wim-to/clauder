package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.ThreadStatus.Section

class ThreadStatusTest {
    private fun list(key: String, status: ThreadStatus, need: String? = null) = TaskList(
        "claudeai:$key", key, null, status.state, 1, "2026-12-03T10:00:00Z",
        tasks = listOf(TaskItem("1", "t", TaskStatus.Pending)), status = status, need = need,
    )

    @Test
    fun `each status has the section the Claude app files it under`() {
        assertEquals(Section.WaitingOnYou, ThreadStatus.NeedsYou.section)
        assertEquals(Section.WaitingOnYou, ThreadStatus.RequiresAction.section)
        assertEquals(Section.ReadyForReview, ThreadStatus.ReadyForReview.section)
        assertEquals(Section.Working, ThreadStatus.Working.section)
        assertEquals(Section.Idle, ThreadStatus.Idle.section)
        assertEquals(Section.Idle, ThreadStatus.Paused.section)
        assertEquals(Section.Failed, ThreadStatus.Failed.section)
        assertEquals(Section.Resolved, ThreadStatus.Resolved.section)
        assertEquals(Section.Resolved, ThreadStatus.Completed.section)
        assertNull(ThreadStatus.Archived.section)
    }

    @Test
    fun `a bare state maps to its plainest status`() {
        SessionState.entries.forEach { assertEquals(it, ThreadStatus.of(it).state) }
    }

    @Test
    fun `the summary counts waiting on you, ready for review and working apart`() {
        val summary = Summary.from(
            listOf(
                list("a", ThreadStatus.Working),
                list("b", ThreadStatus.NeedsYou),
                list("c", ThreadStatus.ReadyForReview),
                list("d", ThreadStatus.RequiresAction),
                list("e", ThreadStatus.Idle),
                list("f", ThreadStatus.Resolved),
            ),
            emptySet(),
            0L,
        )
        assertEquals(2, summary.waiting)
        assertEquals(1, summary.review)
        assertEquals(1, summary.working)
        assertEquals(listOf("b", "d", "c", "a"), summary.active.map { it.title })
    }

    @Test
    fun `a waiting thread alerts again when its status changes`() {
        val question = list("a", ThreadStatus.NeedsYou, need = "Which one?")
        val permission = question.copy(status = ThreadStatus.RequiresAction)
        assertTrue(NotificationPlan.alertsAgain(question, permission, 0L))
        assertFalse(NotificationPlan.alertsAgain(question, question.copy(seq = 2), 0L))
    }

    @Test
    fun `a notification asks for input or permission as the Claude app does`() {
        assertEquals(LiveUpdate.Ask.Input, LiveUpdate.from(list("a", ThreadStatus.NeedsYou))!!.ask)
        assertEquals(LiveUpdate.Ask.Permission, LiveUpdate.from(list("a", ThreadStatus.RequiresAction))!!.ask)
        assertNull(LiveUpdate.from(list("a", ThreadStatus.ReadyForReview))!!.ask)
        assertNull(LiveUpdate.from(list("a", ThreadStatus.Working))!!.ask)
    }
}
