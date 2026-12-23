package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionBoardTest {
    private fun list(key: String, seq: Long, updatedAt: String, tasks: Int = 1) = TaskList(
        key, key, null, SessionState.Running, seq, updatedAt, List(tasks) { TaskItem("$it", "t", TaskStatus.Pending) },
    )

    @Test
    fun `newest first, without sessions that have no tasks or the test list`() {
        val sorted = SessionBoard.sort(
            listOf(
                list("a", 1, "2026-11-22T10:00:00Z"),
                list("b", 1, "2026-11-22T10:05:00Z"),
                list("c", 1, "2026-11-22T10:10:00Z", tasks = 0),
                list("demo", 1, "2026-11-22T10:15:00Z"),
                list("claudeai:t1", 1, "2026-11-22T09:00:00Z", tasks = 0),
            ),
        )
        assertEquals(listOf("b", "a", "claudeai:t1"), sorted.map { it.key })
    }

    @Test
    fun `idle and finished sessions are inactive`() {
        val running = list("a", 1, "2026-11-22T10:00:00Z")
        assertEquals(
            listOf(false, false, true, true, true),
            listOf(SessionState.Running, SessionState.Waiting, SessionState.Idle, SessionState.Done, SessionState.Ended)
                .map { SessionBoard.isInactive(running.copy(state = it)) },
        )
    }
}
