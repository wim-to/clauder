package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

class LiveFollowTest {
    private val now = java.time.Instant.parse("2026-12-02T12:00:00Z").toEpochMilli()

    private fun row(key: String, state: SessionState, updatedAt: String = "2026-12-02T11:59:00Z") =
        TaskList(key = key, title = key, url = null, state = state, seq = 0, updatedAt = updatedAt, tasks = emptyList())

    @Test
    fun `working sessions and recent waits are followed`() {
        val board = listOf(
            row("run", SessionState.Running),
            row("wait", SessionState.Waiting),
            row("oldwait", SessionState.Waiting, "2026-12-02T09:00:00Z"),
            row("idle", SessionState.Idle),
            row("done", SessionState.Done),
        )
        assertEquals(listOf("run", "wait"), LiveFollow.followed(board, now).map { it.key })
        assertTrue(LiveFollow.shouldFollow(board, now))
    }

    @Test
    fun `nothing going on means no live connection`() {
        assertFalse(LiveFollow.shouldFollow(emptyList(), now))
        assertFalse(LiveFollow.shouldFollow(listOf(row("idle", SessionState.Idle), row("old", SessionState.Waiting, "2026-12-01T12:00:00Z")), now))
        // A session that went silent for half a day counts as idle, so it isn't followed either.
        assertFalse(LiveFollow.shouldFollow(listOf(row("stale", SessionState.Running, "2026-12-01T20:00:00Z")), now))
    }
}
