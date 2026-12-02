package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowActionsTest {
    private fun row(key: String = "k", state: SessionState = SessionState.Waiting) = TaskList(
        key = key, title = "Row", url = null, state = state, seq = 0, updatedAt = "2026-11-23T11:30:00Z",
        tasks = emptyList(),
    )

    @Test
    fun `an open row offers resolve`() {
        val list = row(state = SessionState.Running)
        assertEquals(listOf(RowAction.Close), RowActions.menu(list))
        assertEquals(RowAction.Close, RowActions.swipeLeft(list))
        assertEquals(listOf(RowAction.Close), RowActions.menu(row(state = SessionState.Idle)))
    }

    @Test
    fun `a finished row can't be resolved again`() {
        assertEquals(emptyList<RowAction>(), RowActions.menu(row(state = SessionState.Done)))
        assertEquals(emptyList<RowAction>(), RowActions.menu(row(state = SessionState.Ended)))
        assertNull(RowActions.swipeLeft(row(state = SessionState.Done)))
    }

    @Test
    fun `rows being resolved hide while their undo shows`() {
        val lists = listOf(row("a"), row("b"), row("c"))
        assertEquals(listOf("a", "c"), RowActions.hidden(lists, setOf("b")).map { it.key })
        assertEquals(lists, RowActions.hidden(lists, emptySet()))
    }
}
