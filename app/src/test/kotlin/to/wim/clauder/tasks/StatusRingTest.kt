package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class StatusRingTest {
    private fun list(state: SessionState, vararg statuses: TaskStatus) = TaskList(
        "k", "t", null, state, 1, "2026-12-02T10:00:00Z",
        tasks = emptyList(),
        steps = statuses.mapIndexed { i, s -> TaskItem("$i", "step $i", s) },
    )

    private val c = TaskStatus.Completed
    private val p = TaskStatus.InProgress
    private val o = TaskStatus.Pending

    @Test
    fun `a working thread fills the steps done and marks the one in progress`() {
        assertEquals(StatusRing(5, 2, 2, StatusRing.Kind.Working), StatusRing.of(list(SessionState.Running, c, c, p, o, o)))
    }

    @Test
    fun `without a step in progress the next open one is active`() {
        assertEquals(StatusRing(4, 1, 1, StatusRing.Kind.Working), StatusRing.of(list(SessionState.Running, c, o, o, o)))
    }

    @Test
    fun `waiting is your turn, with no active segment`() {
        assertEquals(StatusRing(4, 3, null, StatusRing.Kind.YourTurn), StatusRing.of(list(SessionState.Waiting, c, c, c, o)))
    }

    @Test
    fun `an error while waiting shows as an error`() {
        val stopped = list(SessionState.Waiting, c, o).copy(error = "rate_limit")
        assertEquals(StatusRing.Kind.Error, StatusRing.of(stopped).kind)
    }

    @Test
    fun `done fills every segment, also when steps were left open`() {
        assertEquals(StatusRing(3, 3, null, StatusRing.Kind.Done), StatusRing.of(list(SessionState.Done, c, c, o)))
    }

    @Test
    fun `ended early counts as idle, ended after the last step as done`() {
        assertEquals(StatusRing.Kind.Idle, StatusRing.of(list(SessionState.Ended, c, o)).kind)
        assertEquals(StatusRing.Kind.Done, StatusRing.of(list(SessionState.Ended, c, c)).kind)
        assertEquals(StatusRing(2, 1, null, StatusRing.Kind.Idle), StatusRing.of(list(SessionState.Idle, c, o)))
    }

    @Test
    fun `a long list scales down to eight segments, never ahead of the real progress`() {
        val steps = Array(16) { if (it < 5) c else if (it == 5) p else o }
        // 5 of 16 done is 2.5 of 8: two segments, and the step in progress sits in the third.
        assertEquals(StatusRing(8, 2, 2, StatusRing.Kind.Working), StatusRing.of(list(SessionState.Running, *steps)))
    }

    @Test
    fun `a thread without steps is one whole segment`() {
        assertEquals(StatusRing(1, 0, null, StatusRing.Kind.YourTurn), StatusRing.of(list(SessionState.Waiting)))
        assertEquals(StatusRing(1, 0, 0, StatusRing.Kind.Working), StatusRing.of(list(SessionState.Running)))
        assertEquals(StatusRing(1, 1, null, StatusRing.Kind.Done), StatusRing.of(list(SessionState.Done)))
    }

    @Test
    fun `tasks count when a session has no steps`() {
        val session = TaskList("k", "t", null, SessionState.Running, 1, "x", tasks = listOf(TaskItem("1", "a", c), TaskItem("2", "b", p)))
        assertEquals(StatusRing(2, 1, 1, StatusRing.Kind.Working), StatusRing.of(session))
    }

    @Test
    fun `a bare status is one whole ring`() {
        assertEquals(StatusRing(1, 0, null, StatusRing.Kind.YourTurn), StatusRing.forStatus(ThreadStatus.NeedsYou))
        assertEquals(StatusRing(1, 0, 0, StatusRing.Kind.Working), StatusRing.forStatus(ThreadStatus.Working))
        assertEquals(StatusRing(1, 1, null, StatusRing.Kind.Done), StatusRing.forStatus(ThreadStatus.Resolved))
        assertEquals(StatusRing(1, 0, null, StatusRing.Kind.Idle), StatusRing.forStatus(ThreadStatus.Idle))
    }

    @Test
    fun `a failed thread shows the error ring`() {
        assertEquals(StatusRing.Kind.Error, StatusRing.forStatus(ThreadStatus.Failed).kind)
        val failed = TaskList("k", "t", null, SessionState.Waiting, 1, "x", tasks = emptyList(), status = ThreadStatus.Failed)
        assertEquals(StatusRing.Kind.Error, StatusRing.of(failed).kind)
    }

    @Test
    fun `a project fills a segment per busy thread and shows a dot when one waits`() {
        assertEquals(StatusRing(5, 2, null, StatusRing.Kind.YourTurn), StatusRing.forProject(waiting = 1, working = 1, open = 5))
        assertEquals(StatusRing(3, 1, null, StatusRing.Kind.Working), StatusRing.forProject(waiting = 0, working = 1, open = 3))
        assertEquals(StatusRing(1, 0, null, StatusRing.Kind.Idle), StatusRing.forProject(waiting = 0, working = 0, open = 0))
    }

    @Test
    fun `one busy thread among many still fills a segment`() {
        assertEquals(StatusRing(8, 1, null, StatusRing.Kind.Working), StatusRing.forProject(waiting = 0, working = 1, open = 30))
    }
}
