package to.wim.clauder.tasks

/**
 * How the Sessions screen lays out the threads claude.ai reports, top to bottom: Your turn (what
 * waits for you), Working (in one panel), Earlier today (what finished or went quiet today) and
 * Older (everything else, folded). Threads that have waited for you over a day go to the top of
 * Older, so fresh questions stand out.
 */
object SessionsLayout {
    enum class Section { YourTurn, Working, Earlier, Older }

    data class Layout(
        val yourTurn: List<TaskList>,
        val working: List<TaskList>,
        val earlier: List<TaskList>,
        val older: List<TaskList>,
    ) {
        val isEmpty: Boolean get() = yourTurn.isEmpty() && working.isEmpty() && earlier.isEmpty() && older.isEmpty()
    }

    /** [lists] with each thread's state as shown at [nowMillis], sorted into sections, newest first
     * in each. [startOfTodayMillis] is local midnight, where Earlier today ends. A time that can't
     * be read counts as recent. */
    fun layout(lists: List<TaskList>, nowMillis: Long, startOfTodayMillis: Long): Layout {
        val shown = lists.map { it.shown(nowMillis) }.sortedByDescending { it.updatedMillis() ?: Long.MAX_VALUE }
        val waiting = shown.filter { SessionBoard.status(it) == SessionBoard.Status.NeedsInput }
        val (waitingLong, yourTurn) = waiting.partition { SessionBoard.waitingLong(it, nowMillis) }
        val working = shown.filter { SessionBoard.status(it) == SessionBoard.Status.Running }
        val (earlier, olderInactive) = shown
            .filter { SessionBoard.status(it) == SessionBoard.Status.Inactive }
            .partition { (it.updatedMillis() ?: Long.MAX_VALUE) >= startOfTodayMillis }
        return Layout(yourTurn, working, earlier, waitingLong + olderInactive)
    }

    sealed interface Row {
        /** A section's title with its count. Only Older folds, by tapping it. */
        data class Header(val section: Section, val count: Int, val open: Boolean = true) : Row

        /** A thread inside [section]. */
        data class Thread(val section: Section, val list: TaskList) : Row

        /** Every working thread in one panel, with its own title. */
        data class WorkingPanel(val lists: List<TaskList>) : Row
    }

    /** The rows of [layout], leaving out empty sections. Older shows its threads only while [olderOpen]. */
    fun rows(layout: Layout, olderOpen: Boolean): List<Row> = buildList {
        if (layout.yourTurn.isNotEmpty()) {
            add(Row.Header(Section.YourTurn, layout.yourTurn.size))
            layout.yourTurn.forEach { add(Row.Thread(Section.YourTurn, it)) }
        }
        if (layout.working.isNotEmpty()) add(Row.WorkingPanel(layout.working))
        if (layout.earlier.isNotEmpty()) {
            add(Row.Header(Section.Earlier, layout.earlier.size))
            layout.earlier.forEach { add(Row.Thread(Section.Earlier, it)) }
        }
        if (layout.older.isNotEmpty()) {
            add(Row.Header(Section.Older, layout.older.size, open = olderOpen))
            if (olderOpen) layout.older.forEach { add(Row.Thread(Section.Older, it)) }
        }
    }

    /** A stable key per row, for lazy lists. */
    fun key(row: Row): String = when (row) {
        is Row.Header -> "header:${row.section}"
        is Row.Thread -> row.list.key
        is Row.WorkingPanel -> "working"
    }
}
