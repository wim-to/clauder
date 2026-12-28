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

    private val open = listOf(RowAction.Resolve, RowAction.Mute)

    @Test
    fun `every open thread offers Check off and Mute, whatever its status`() {
        listOf(
            ThreadStatus.NeedsYou, ThreadStatus.NeedsInput, ThreadStatus.ReadyForReview,
            ThreadStatus.Working, ThreadStatus.Failed, ThreadStatus.Idle,
        ).forEach { status ->
            val list = row(state = status.state).copy(status = status)
            assertEquals(status.name, open, RowActions.buttons(list, muted = false))
            assertEquals(status.name, listOf(RowAction.Resolve, RowAction.Unmute), RowActions.buttons(list, muted = true))
        }
        assertEquals(open, RowActions.buttons(row(unread = true), muted = false))
    }

    @Test
    fun `a finished row can't be resolved or muted, only unmuted`() {
        listOf(SessionState.Done, SessionState.Ended).forEach {
            assertEquals(emptyList<RowAction>(), RowActions.buttons(row(state = it, unread = true), muted = false))
            assertEquals(listOf(RowAction.Unmute), RowActions.buttons(row(state = it), muted = true))
        }
    }

    @Test
    fun `only a project's resolved thread can be put back`() {
        val resolved = row(state = SessionState.Done).copy(status = ThreadStatus.Resolved, projectId = "chan_1")
        assertEquals(listOf(RowAction.Reopen), RowActions.buttons(resolved, muted = false))
        // A plain session was archived, and an open thread is still there.
        assertFalse(RowActions.applies(resolved.copy(status = ThreadStatus.Completed, projectId = null), RowAction.Reopen, muted = false))
        assertFalse(RowActions.applies(row(state = SessionState.Idle).copy(projectId = "chan_1"), RowAction.Reopen, muted = false))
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
        assertEquals(listOf("a", "b"), RowActions.targets(lists, selected, RowAction.Resolve, emptySet()).map { it.key })
        assertEquals(listOf("b"), RowActions.targets(lists, selected, RowAction.Mute, setOf("a")).map { it.key })
        assertEquals(listOf("a"), RowActions.targets(lists, selected, RowAction.Unmute, setOf("a", "d")).map { it.key })
    }

    @Test
    fun `a selection offers Unmute only once all of it is muted`() {
        val lists = listOf(row("a"), row("b"), row("c", SessionState.Done))
        assertEquals(open, RowActions.bulk(lists, setOf("a", "b"), setOf("a")))
        assertEquals(listOf(RowAction.Resolve, RowAction.Unmute), RowActions.bulk(lists, setOf("a", "b"), setOf("a", "b")))
        // Nothing to mute or unmute: the place of the button stays the same.
        assertEquals(open, RowActions.bulk(lists, setOf("c"), emptySet()))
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
