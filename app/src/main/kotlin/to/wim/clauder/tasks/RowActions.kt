package to.wim.clauder.tasks

/** What a session row offers on its buttons, on the Thread details page and on a selection. */
enum class RowAction { Resolve }

object RowActions {
    /** The buttons of [list]: Resolve while it isn't finished. */
    fun buttons(list: TaskList): List<RowAction> = listOfNotNull(
        RowAction.Resolve.takeIf { applies(list, it) },
    )

    /** Whether [action] does something for [list]. */
    fun applies(list: TaskList, action: RowAction): Boolean = when (action) {
        RowAction.Resolve -> !list.isFinished
    }

    /** The rows of [lists] among [selected] that [action] does something for, in list order. */
    fun targets(lists: List<TaskList>, selected: Set<String>, action: RowAction): List<TaskList> =
        lists.filter { it.key in selected && applies(it, action) }

    /**
     * Whether opening [list] in Clauder marks it read on claude.ai, as opening it in the Claude app
     * does. Clauder shows no unread state, so a thread opened here shouldn't stay unread there.
     */
    fun marksReadOnOpen(list: TaskList?): Boolean = list?.unread == true

    /** [lists] without the rows being resolved, which hide while their Undo is offered. */
    fun hidden(lists: List<TaskList>, closing: Set<String>): List<TaskList> =
        if (closing.isEmpty()) lists else lists.filter { it.key !in closing }
}

/**
 * Which rows are selected. A long press starts a selection; while one is going, a tap toggles a
 * row and a section header (or Select all) selects all its rows, or clears them when all already are.
 */
object Selection {
    enum class State { None, Some, All }

    fun toggle(selected: Set<String>, key: String): Set<String> =
        if (key in selected) selected - key else selected + key

    /** Selects all of [keys], or takes them all out when every one already is selected. */
    fun toggleAll(selected: Set<String>, keys: Collection<String>): Set<String> =
        if (keys.isNotEmpty() && selected.containsAll(keys)) selected - keys.toSet() else selected + keys

    /** How many of [keys] are selected: none, some or all (a section header's checkbox). */
    fun state(selected: Set<String>, keys: Collection<String>): State = when {
        keys.isEmpty() -> State.None
        selected.containsAll(keys) -> State.All
        keys.any { it in selected } -> State.Some
        else -> State.None
    }

    /** [selected] without rows that are no longer shown (resolved elsewhere, or gone). */
    fun prune(selected: Set<String>, shown: Collection<String>): Set<String> {
        val keep = shown.toSet()
        return if (selected.all { it in keep }) selected else selected.filter { it in keep }.toSet()
    }
}
