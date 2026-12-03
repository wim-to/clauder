package to.wim.clauder.tasks

/**
 * How the Sessions screen lays out the threads claude.ai reports: one section per status, in the
 * order and with the names the Claude app's own thread list uses (see [ThreadStatus.Section]):
 * Waiting on you, Working (in one panel), Ready for review, Failed, Idle and Resolved (folded).
 * Archived threads are left out. Newest first in each section.
 */
object SessionsLayout {
    typealias Section = ThreadStatus.Section

    data class Layout(val sections: Map<Section, List<TaskList>>) {
        fun of(section: Section): List<TaskList> = sections[section].orEmpty()

        val isEmpty: Boolean get() = sections.values.all { it.isEmpty() }
    }

    /** [lists] sorted into their status's section, newest first in each. A time that can't be read
     * counts as recent. */
    fun layout(lists: List<TaskList>): Layout {
        val sorted = lists.sortedByDescending { it.updatedMillis() ?: Long.MAX_VALUE }
        return Layout(
            Section.entries.associateWith { section -> sorted.filter { it.apiStatus.section == section } }
                .filterValues { it.isNotEmpty() },
        )
    }

    /** The section that folds: what is done stays out of the way until asked for. */
    val FOLDED = Section.Resolved

    sealed interface Row {
        /** A section's title with its count. Only [FOLDED] folds, by tapping it. */
        data class Header(val section: Section, val count: Int, val open: Boolean = true) : Row

        /** A thread inside [section]. */
        data class Thread(val section: Section, val list: TaskList) : Row

        /** Every working thread in one panel, with its own title. */
        data class WorkingPanel(val lists: List<TaskList>) : Row
    }

    /** The rows of [layout], leaving out empty sections. [FOLDED] shows its threads only while
     * [foldedOpen]. */
    fun rows(layout: Layout, foldedOpen: Boolean): List<Row> = buildList {
        Section.entries.forEach { section ->
            val lists = layout.of(section)
            when {
                lists.isEmpty() -> Unit
                section == Section.Working -> add(Row.WorkingPanel(lists))
                else -> {
                    val open = section != FOLDED || foldedOpen
                    add(Row.Header(section, lists.size, open))
                    if (open) lists.forEach { add(Row.Thread(section, it)) }
                }
            }
        }
    }

    /** The threads [rows] show, in order: what Select all picks (folded ones are left out). */
    fun shownLists(rows: List<Row>): List<TaskList> = rows.flatMap { row ->
        when (row) {
            is Row.Thread -> listOf(row.list)
            is Row.WorkingPanel -> row.lists
            is Row.Header -> emptyList()
        }
    }

    /** The keys of [section]'s threads that [rows] show: what its header's checkbox selects. */
    fun sectionKeys(rows: List<Row>, section: Section): List<String> = rows.flatMap { row ->
        when {
            row is Row.Thread && row.section == section -> listOf(row.list.key)
            row is Row.WorkingPanel && section == Section.Working -> row.lists.map { it.key }
            else -> emptyList()
        }
    }

    /** A stable key per row, for lazy lists. */
    fun key(row: Row): String = when (row) {
        is Row.Header -> "header:${row.section}"
        is Row.Thread -> row.list.key
        is Row.WorkingPanel -> "working"
    }
}
