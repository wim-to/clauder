package to.wim.clauder.tasks

/** What can be done with a thread. "Check off" resolves it on claude.ai, putting back undoes that;
 * muting only concerns this phone. */
enum class RowAction { Resolve, Reopen, Mute, Unmute }

/** One rule for every place that offers actions, so a thread can do the same wherever it shows: in
 * its details, for screen readers, on a selection and on its notifications ([NotificationPlan.buttons]).
 * The ring in front of a row is a shortcut for the first. */
object RowActions {
    /** The actions of [list], always in this order: Check off (or Put back once it is), then Mute (or
     * Unmute). */
    fun buttons(list: TaskList, muted: Boolean): List<RowAction> = RowAction.entries.filter { applies(list, it, muted) }

    /** Whether [action] does something for [list]. */
    fun applies(list: TaskList, action: RowAction, muted: Boolean): Boolean = when (action) {
        RowAction.Resolve -> isOpen(list)
        // Only a project's thread. A plain Code session was archived, which Clauder can't undo.
        RowAction.Reopen -> list.apiStatus == ThreadStatus.Resolved && list.projectId != null
        // Also an idle or landing thread, which can start again. One that is checked off stays quiet.
        RowAction.Mute -> !muted && isOpen(list)
        RowAction.Unmute -> muted
    }

    /** Still to check off, a failed thread included. */
    fun isOpen(list: TaskList): Boolean = when (list.apiStatus.section) {
        null, ThreadStatus.Section.Resolved -> false
        else -> true
    }

    /** The rows of [lists] among [selected] that [action] does something for, in list order. */
    fun targets(lists: List<TaskList>, selected: Set<String>, action: RowAction, muted: Set<String>): List<TaskList> =
        lists.filter { it.key in selected && applies(it, action, it.key in muted) }

    /** What a selection offers, in the same order as a row: Unmute once there is nothing left in it to mute. */
    fun bulk(lists: List<TaskList>, selected: Set<String>, muted: Set<String>): List<RowAction> {
        val mute = targets(lists, selected, RowAction.Mute, muted).isNotEmpty() || targets(lists, selected, RowAction.Unmute, muted).isEmpty()
        return listOf(RowAction.Resolve, if (mute) RowAction.Mute else RowAction.Unmute)
    }

    /**
     * Whether opening the details of [list] in Clauder marks it read on claude.ai, as opening it in the Claude app
     * does. Clauder shows no unread state, so a thread opened here shouldn't stay unread there.
     */
    fun marksReadOnOpen(list: TaskList?): Boolean = list?.unread == true

    /** [lists] without the rows being resolved, which hide while their Undo is offered. */
    fun hidden(lists: List<TaskList>, closing: Set<String>): List<TaskList> =
        if (closing.isEmpty()) lists else lists.filter { it.key !in closing }
}

/**
 * Which rows are selected. A long press starts a selection; while one is going, a tap toggles a
 * row and Select all selects all rows, or clears them when all already are.
 */
object Selection {
    fun toggle(selected: Set<String>, key: String): Set<String> =
        if (key in selected) selected - key else selected + key

    /** Selects all of [keys], or takes them all out when every one already is selected. */
    fun toggleAll(selected: Set<String>, keys: Collection<String>): Set<String> =
        if (keys.isNotEmpty() && selected.containsAll(keys)) selected - keys.toSet() else selected + keys

    /** [selected] without rows that are no longer shown (resolved elsewhere, or gone). */
    fun prune(selected: Set<String>, shown: Collection<String>): Set<String> {
        val keep = shown.toSet()
        return if (selected.all { it in keep }) selected else selected.filter { it in keep }.toSet()
    }
}
