package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskListTest {
    private fun item(id: String, subject: String, status: TaskStatus) = TaskItem(id, subject, status)

    private fun list(tasks: List<TaskItem> = TASKS, state: SessionState = SessionState.Running) = TaskList(
        "claudeai:t1", "clauder", "https://claude.ai/code/session_abc", state, 0, "2026-11-22T10:00:00.000Z", tasks,
    )

    @Test
    fun `progress counts the done items and names the current and next one`() {
        val list = list()
        assertEquals(1, list.doneCount)
        assertEquals("Write tests", list.current?.subject)
        assertEquals("Open the PR", list.next?.subject)
    }

    @Test
    fun `next is the first pending task after the current one`() {
        val list = list(listOf(item("1", "a", TaskStatus.Pending), item("2", "b", TaskStatus.InProgress), item("3", "c", TaskStatus.Pending)))
        assertEquals("c", list.next?.subject)
    }

    companion object {
        val TASKS = listOf(
            TaskItem("1", "Read the code", TaskStatus.Completed),
            TaskItem("2", "Write tests", TaskStatus.InProgress),
            TaskItem("3", "Open the PR", TaskStatus.Pending),
        )
    }

    @Test
    fun `a project thread's steps come apart from its tasks and drive the progress`() {
        val steps = listOf(item("plan:1", "Shortcuts merged", TaskStatus.Completed), item("plan:2", "Build widgets", TaskStatus.InProgress))
        val list = list().copy(steps = steps)
        assertTrue(list.hasSteps)
        assertEquals(listOf("Shortcuts merged", "Build widgets"), list.steps.map { it.subject })
        assertEquals(3, list.tasks.size)
        assertEquals(list.steps, list.items)
        assertEquals(1, list.doneCount)
        assertEquals("Build widgets", list.current?.subject)
        assertNull(list.next)
    }

    @Test
    fun `without steps the tasks drive the progress`() {
        val list = list()
        assertFalse(list.hasSteps)
        assertEquals(list.tasks, list.items)
    }

    @Test
    fun `sessions are grouped by project, else by repository`() {
        assertEquals("Clauder", list().copy(project = "Clauder", repo = "clauder").group)
        assertEquals("clauder", list().copy(repo = "clauder").group)
        assertNull(list().group)
    }

    private val now = java.time.Instant.parse("2026-11-22T14:00:00Z").toEpochMilli()

    private fun session(state: SessionState, updatedAt: String, vararg steps: TaskStatus) = TaskList(
        "k", "t", null, state, 1, updatedAt, tasks = emptyList(),
        steps = steps.mapIndexed { i, s -> TaskItem("$i", "step $i", s) },
    )

    @Test
    fun `a step in progress means working, even after Claude's turn ended`() {
        val between = session(SessionState.Idle, "2026-11-22T13:00:00Z", TaskStatus.Completed, TaskStatus.InProgress)
        assertEquals(SessionState.Running, between.shown(now).state)
    }

    @Test
    fun `nothing in progress after the turn ended means idle`() {
        val between = session(SessionState.Idle, "2026-11-22T13:00:00Z", TaskStatus.Completed, TaskStatus.Pending)
        assertEquals(SessionState.Idle, between.shown(now).state)
    }

    @Test
    fun `a session silent for half a day counts as idle`() {
        val old = "2026-11-22T01:00:00Z"
        assertEquals(SessionState.Idle, session(SessionState.Idle, old, TaskStatus.InProgress).shown(now).state)
        assertEquals(SessionState.Idle, session(SessionState.Running, old, TaskStatus.InProgress).shown(now).state)
        assertEquals(SessionState.Waiting, session(SessionState.Waiting, old, TaskStatus.InProgress).shown(now).state)
        assertEquals(SessionState.Running, session(SessionState.Running, "2026-11-22T13:00:00Z", TaskStatus.InProgress).shown(now).state)
    }

    @Test
    fun `ended with open steps is ended early`() {
        assertTrue(session(SessionState.Ended, "x", TaskStatus.Completed, TaskStatus.Pending).endedEarly)
        assertFalse(session(SessionState.Ended, "x", TaskStatus.Completed).endedEarly)
        assertFalse(session(SessionState.Idle, "x", TaskStatus.Pending).endedEarly)
    }
}
