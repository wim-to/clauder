package to.wim.clauder.tasks

/** What a session row offers on a swipe or a long press. */
enum class RowAction { Close }

object RowActions {
    /** The long-press menu of [list]: Close while it isn't finished. */
    fun menu(list: TaskList): List<RowAction> = listOfNotNull(swipeLeft(list))

    /** A swipe to the left closes (resolves) a row that isn't finished, with a moment to undo. */
    fun swipeLeft(list: TaskList): RowAction? = RowAction.Close.takeIf { !list.isFinished }

    /** [lists] without the rows being closed, which hide while their Undo is offered. */
    fun hidden(lists: List<TaskList>, closing: Set<String>): List<TaskList> =
        if (closing.isEmpty()) lists else lists.filter { it.key !in closing }
}
