package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class ChipTest {
    private fun list(key: String, status: ThreadStatus, vararg statuses: TaskStatus) = TaskList(
        key = "claudeai:$key", title = key, url = "https://claude.ai/code/session_$key", state = status.state, seq = 1, updatedAt = "t",
        tasks = statuses.mapIndexed { i, s -> TaskItem("${i + 1}", "task ${i + 1}", s) }, status = status,
    )

    @Test
    fun `the summary chip names how many wait on you when any do`() {
        val summary = Summary.from(listOf(list("a", ThreadStatus.NeedsYou), list("b", ThreadStatus.Working), list("c", ThreadStatus.ReadyForReview)), emptySet(), 0L)
        assertEquals(Chip.WaitingOnYou(1), Chip.forSummary(summary))
    }

    @Test
    fun `then how many are ready for review`() {
        val summary = Summary.from(listOf(list("a", ThreadStatus.ReadyForReview), list("b", ThreadStatus.Working)), emptySet(), 0L)
        assertEquals(Chip.ReadyForReview(1), Chip.forSummary(summary))
    }

    @Test
    fun `otherwise the summary chip says how many are working`() {
        val summary = Summary.from(listOf(list("a", ThreadStatus.Working)), emptySet(), 0L)
        assertEquals(Chip.Working(1), Chip.forSummary(summary))
    }

    @Test
    fun `a session's chip shows its steps while working`() {
        val update = LiveUpdate.from(list("a", ThreadStatus.Working, TaskStatus.Completed, TaskStatus.InProgress, TaskStatus.Pending))!!
        assertEquals(Chip.Steps(1, 3), Chip.forSession(update))
    }

    @Test
    fun `a session that waits or has finished shows its status`() {
        val needsYou = LiveUpdate.from(list("a", ThreadStatus.NeedsYou, TaskStatus.Completed, TaskStatus.Pending))!!
        assertEquals(Chip.Status(ThreadStatus.NeedsYou), Chip.forSession(needsYou))
        val action = LiveUpdate.from(list("a", ThreadStatus.RequiresAction, TaskStatus.Pending))!!
        assertEquals(Chip.Status(ThreadStatus.RequiresAction), Chip.forSession(action))
        val review = LiveUpdate.from(list("a", ThreadStatus.ReadyForReview, TaskStatus.Completed))!!
        assertEquals(Chip.Status(ThreadStatus.ReadyForReview), Chip.forSession(review))
        val resolved = LiveUpdate.from(list("a", ThreadStatus.Resolved, TaskStatus.Completed))!!
        assertEquals(Chip.Status(ThreadStatus.Resolved), Chip.forSession(resolved))
    }
}
