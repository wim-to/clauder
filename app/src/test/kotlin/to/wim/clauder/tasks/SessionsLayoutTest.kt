package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionsLayoutTest {
    private val now = java.time.Instant.parse("2026-12-02T15:00:00Z").toEpochMilli()
    private val midnight = java.time.Instant.parse("2026-12-02T00:00:00Z").toEpochMilli()

    private fun list(key: String, state: SessionState, updatedAt: String, step: TaskStatus = TaskStatus.Pending) = TaskList(
        key, key, null, state, 1, updatedAt, tasks = listOf(TaskItem("1", "t", step)),
    )

    @Test
    fun `threads go into your turn, working, earlier today and older, newest first`() {
        val waiting = list("waiting", SessionState.Waiting, "2026-12-02T14:00:00Z")
        val waitingNewer = list("waitingNewer", SessionState.Waiting, "2026-12-02T14:30:00Z")
        val waitingLong = list("waitingLong", SessionState.Waiting, "2026-11-30T10:00:00Z")
        val running = list("running", SessionState.Running, "2026-12-02T14:50:00Z")
        val doneToday = list("doneToday", SessionState.Done, "2026-12-02T09:00:00Z")
        val idleToday = list("idleToday", SessionState.Idle, "2026-12-02T11:00:00Z")
        val doneYesterday = list("doneYesterday", SessionState.Done, "2026-12-01T20:00:00Z")
        val layout = SessionsLayout.layout(
            listOf(doneYesterday, waiting, running, waitingLong, doneToday, idleToday, waitingNewer),
            now,
            midnight,
        )
        assertEquals(listOf("waitingNewer", "waiting"), layout.yourTurn.map { it.key })
        assertEquals(listOf("running"), layout.working.map { it.key })
        assertEquals(listOf("idleToday", "doneToday"), layout.earlier.map { it.key })
        // Long waits come first in Older, ahead of older finished threads.
        assertEquals(listOf("waitingLong", "doneYesterday"), layout.older.map { it.key })
    }

    @Test
    fun `an idle thread with a step in progress shows as working`() {
        val between = list("between", SessionState.Idle, "2026-12-02T14:00:00Z", TaskStatus.InProgress)
        assertEquals(listOf("between"), SessionsLayout.layout(listOf(between), now, midnight).working.map { it.key })
    }

    @Test
    fun `a time that can't be read counts as recent`() {
        val unknown = list("unknown", SessionState.Done, "soon")
        assertEquals(listOf("unknown"), SessionsLayout.layout(listOf(unknown), now, midnight).earlier.map { it.key })
    }

    @Test
    fun `rows leave out empty sections, put working in one panel and fold older`() {
        val waiting = list("w", SessionState.Waiting, "2026-12-02T14:00:00Z")
        val running = list("r", SessionState.Running, "2026-12-02T14:00:00Z")
        val old = list("o", SessionState.Done, "2026-11-01T10:00:00Z")
        val layout = SessionsLayout.layout(listOf(waiting, running, old), now, midnight)
        assertEquals(
            listOf(
                SessionsLayout.Row.Header(SessionsLayout.Section.YourTurn, 1),
                SessionsLayout.Row.Thread(SessionsLayout.Section.YourTurn, waiting),
                SessionsLayout.Row.WorkingPanel(listOf(running)),
                SessionsLayout.Row.Header(SessionsLayout.Section.Older, 1, open = false),
            ),
            SessionsLayout.rows(layout, olderOpen = false),
        )
        assertEquals(
            SessionsLayout.Row.Thread(SessionsLayout.Section.Older, old),
            SessionsLayout.rows(layout, olderOpen = true).last(),
        )
    }

    @Test
    fun `keys are unique`() {
        val layout = SessionsLayout.layout(
            listOf(list("a", SessionState.Waiting, "2026-12-02T14:00:00Z"), list("b", SessionState.Done, "2026-12-02T14:00:00Z")),
            now,
            midnight,
        )
        val keys = SessionsLayout.rows(layout, olderOpen = true).map(SessionsLayout::key)
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(SessionsLayout.layout(emptyList(), now, midnight).isEmpty)
    }
}
