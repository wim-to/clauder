package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowActionsTest {
    private fun row(key: String = "k", state: SessionState = SessionState.Waiting, unread: Boolean = false) = TaskList(
        key = key, title = "Row", url = null, state = state, seq = 0, updatedAt = "2026-11-23T11:30:00Z",
        tasks = emptyList(), unread = unread,
    )

    @Test
    fun `an open row offers resolve`() {
        assertEquals(listOf(RowAction.Resolve), RowActions.buttons(row(state = SessionState.Running)))
        assertEquals(listOf(RowAction.Resolve), RowActions.buttons(row(state = SessionState.Idle)))
    }

    @Test
    fun `an unread row offers no mark as read`() {
        assertEquals(listOf(RowAction.Resolve), RowActions.buttons(row(unread = true)))
        assertEquals(emptyList<RowAction>(), RowActions.buttons(row(state = SessionState.Done, unread = true)))
    }

    @Test
    fun `a finished row can't be resolved again`() {
        assertEquals(emptyList<RowAction>(), RowActions.buttons(row(state = SessionState.Done)))
        assertEquals(emptyList<RowAction>(), RowActions.buttons(row(state = SessionState.Ended)))
    }

    @Test
    fun `only a project's resolved thread can be put back`() {
        val resolved = row(state = SessionState.Done).copy(status = ThreadStatus.Resolved, projectId = "chan_1")
        assertTrue(RowActions.canReopen(resolved))
        // A plain session was archived, and an open thread is still there.
        assertFalse(RowActions.canReopen(resolved.copy(status = ThreadStatus.Completed, projectId = null)))
        assertFalse(RowActions.canReopen(row(state = SessionState.Idle).copy(projectId = "chan_1")))
    }

    @Test
    fun `opening an unread thread marks it read, a read or missing one doesn't`() {
        assertTrue(RowActions.marksReadOnOpen(row(unread = true)))
        assertTrue(RowActions.marksReadOnOpen(row(state = SessionState.Done, unread = true)))
        assertFalse(RowActions.marksReadOnOpen(row()))
        assertFalse(RowActions.marksReadOnOpen(null))
    }

    @Test
    fun `a selection acts only on the rows the action fits`() {
        val lists = listOf(row("a", unread = true), row("b"), row("c", SessionState.Done, unread = true), row("d"))
        val selected = setOf("a", "b", "c")
        assertEquals(listOf("a", "b"), RowActions.targets(lists, selected, RowAction.Resolve).map { it.key })
    }

    @Test
    fun `rows being resolved hide while their undo shows`() {
        val lists = listOf(row("a"), row("b"), row("c"))
        assertEquals(listOf("a", "c"), RowActions.hidden(lists, setOf("b")).map { it.key })
        assertEquals(lists, RowActions.hidden(lists, emptySet()))
    }

    @Test
    fun `a tap toggles one row`() {
        assertEquals(setOf("a"), Selection.toggle(emptySet(), "a"))
        assertEquals(emptySet<String>(), Selection.toggle(setOf("a"), "a"))
    }

    @Test
    fun `select all selects every row, or clears them when all are selected`() {
        val section = listOf("a", "b")
        assertEquals(setOf("a", "b", "x"), Selection.toggleAll(setOf("a", "x"), section))
        assertEquals(setOf("x"), Selection.toggleAll(setOf("a", "b", "x"), section))
        assertEquals(setOf("x"), Selection.toggleAll(setOf("x"), emptyList()))
    }

    @Test
    fun `rows that disappear leave the selection`() {
        val kept = Selection.prune(setOf("a", "b"), listOf("a", "c"))
        assertEquals(setOf("a"), kept)
        assertTrue(Selection.prune(emptySet(), listOf("a")).isEmpty())
        assertFalse("b" in kept)
    }
}
