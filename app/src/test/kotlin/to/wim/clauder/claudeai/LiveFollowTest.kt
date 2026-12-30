package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

class LiveFollowTest {
    @Test
    fun `Clauder only works by itself while it is on and signed in`() {
        assertTrue(LiveFollow.allowed(on = true, connected = true, needsSignIn = false))
        assertFalse(LiveFollow.allowed(on = false, connected = true, needsSignIn = false))
        assertFalse(LiveFollow.allowed(on = true, connected = false, needsSignIn = false))
        assertFalse(LiveFollow.allowed(on = true, connected = true, needsSignIn = true))
    }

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
        // claude.ai decides what works: a session it reports as working is followed, however long ago it spoke.
        assertTrue(LiveFollow.shouldFollow(listOf(row("quiet", SessionState.Running, "2026-12-01T20:00:00Z")), now))
    }

    @Test
    fun `a board that could not be read for a while is not followed live`() {
        val minute = 60_000L
        // Read a moment ago, no failures: trusted.
        assertTrue(LiveFollow.trusted(fetchedAtMillis = now - minute, failedReads = 0, nowMillis = now))
        // A few failed reads in a row still pass (a tunnel, a lift).
        assertTrue(LiveFollow.trusted(now - minute, LiveFollow.MAX_FAILED_READS - 1, now))
        // More of them too while claude.ai answered a short while ago: a minute or two without
        // network must not end the following for the rest of the session.
        assertTrue(LiveFollow.trusted(now - minute, LiveFollow.MAX_FAILED_READS, now))
        assertTrue(LiveFollow.trusted(now - LiveFollow.OFFLINE_GRACE_MS, 40, now))
        assertFalse(LiveFollow.trusted(now - LiveFollow.OFFLINE_GRACE_MS - 1, LiveFollow.MAX_FAILED_READS, now))
        // A read that fails now and then, with answers in between, never ends it.
        assertTrue(LiveFollow.trusted(now - LiveFollow.OFFLINE_GRACE_MS - 1, LiveFollow.MAX_FAILED_READS - 1, now))
        // What was last read more than an hour ago says nothing about now.
        assertTrue(LiveFollow.trusted(now - LiveFollow.STALE_MS, 0, now))
        assertFalse(LiveFollow.trusted(now - LiveFollow.STALE_MS - 1, 0, now))
        // Nothing read yet.
        assertFalse(LiveFollow.trusted(null, 0, now))
    }
}
