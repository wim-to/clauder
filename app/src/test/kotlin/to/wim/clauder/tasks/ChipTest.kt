package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class ChipTest {
    private fun list(key: String, status: ThreadStatus, vararg statuses: TaskStatus) = TaskList(
        key = "claudeai:$key", title = key, url = "https://claude.ai/code/session_$key", state = status.state, seq = 1, updatedAt = "t",
        tasks = statuses.mapIndexed { i, s -> TaskItem("${i + 1}", "task ${i + 1}", s) }, status = status,
    )

    @Test
    fun `a session's chip shows its steps while working`() {
        val update = LiveUpdate.from(list("a", ThreadStatus.Working, TaskStatus.Completed, TaskStatus.InProgress, TaskStatus.Pending))!!
        assertEquals(Chip.Steps(1, 3), Chip.forSession(update))
    }

    @Test
    fun `a session that waits or has finished shows its status`() {
        val needsYou = LiveUpdate.from(list("a", ThreadStatus.NeedsYou, TaskStatus.Completed, TaskStatus.Pending))!!
        assertEquals(Chip.Status(ThreadStatus.NeedsYou), Chip.forSession(needsYou))
        val input = LiveUpdate.from(list("a", ThreadStatus.NeedsInput, TaskStatus.Pending))!!
        assertEquals(Chip.Status(ThreadStatus.NeedsInput), Chip.forSession(input))
        val review = LiveUpdate.from(list("a", ThreadStatus.ReadyForReview, TaskStatus.Completed))!!
        assertEquals(Chip.Status(ThreadStatus.ReadyForReview), Chip.forSession(review))
        val resolved = LiveUpdate.from(list("a", ThreadStatus.Resolved, TaskStatus.Completed))!!
        assertEquals(Chip.Status(ThreadStatus.Resolved), Chip.forSession(resolved))
    }
}
