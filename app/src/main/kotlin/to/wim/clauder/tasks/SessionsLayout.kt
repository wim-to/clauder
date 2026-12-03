package to.wim.clauder.tasks

/**
 * How the Sessions screen and a project's page lay out the threads claude.ai reports: one section
 * per status, in the order and with the names the Claude app's own thread list uses (see
 * [ThreadStatus.Section]): Waiting on you, Working (in one panel), Ready for review, Failed, Idle
 * and Resolved. As in the Claude app, every section folds with a tap on its title, and Resolved
 * shows its [RESOLVED_PREVIEW] newest threads with a "Show N more" row under them. Archived threads
 * are left out. Newest first in each section.
 */
object SessionsLayout {
    typealias Section = ThreadStatus.Section

    /** How many resolved threads show before "Show N more". */
    const val RESOLVED_PREVIEW = 5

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

    sealed interface Row {
        /** A section's title with its count; a tap folds or opens it. */
        data class Header(val section: Section, val count: Int, val open: Boolean = true) : Row

        /** A thread inside [section]. */
        data class Thread(val section: Section, val list: TaskList) : Row

        /** Every working thread in one panel, under the Working header. */
        data class WorkingPanel(val lists: List<TaskList>) : Row

        /** "Show N more" under a section that shows only its newest threads. */
        data class More(val section: Section, val hidden: Int) : Row
    }

    /** The rows of [layout], leaving out empty sections. A section in [collapsed] shows only its
     * header. Resolved shows its [RESOLVED_PREVIEW] newest threads unless [allResolved]. */
    fun rows(layout: Layout, collapsed: Set<Section> = emptySet(), allResolved: Boolean = false): List<Row> = buildList {
        Section.entries.forEach { section ->
            val lists = layout.of(section)
            if (lists.isEmpty()) return@forEach
            val open = section !in collapsed
            add(Row.Header(section, lists.size, open))
            when {
                !open -> Unit
                section == Section.Working -> add(Row.WorkingPanel(lists))
                section == Section.Resolved && !allResolved && lists.size > RESOLVED_PREVIEW -> {
                    lists.take(RESOLVED_PREVIEW).forEach { add(Row.Thread(section, it)) }
                    add(Row.More(section, lists.size - RESOLVED_PREVIEW))
                }
                else -> lists.forEach { add(Row.Thread(section, it)) }
            }
        }
    }

    /** [collapsed] with [section] folded if it was open, or opened if it was folded. */
    fun toggle(collapsed: Set<Section>, section: Section): Set<Section> =
        if (section in collapsed) collapsed - section else collapsed + section

    /** [collapsed] as one line of text, to keep it when the screen turns. */
    fun encode(collapsed: Set<Section>): String = collapsed.sorted().joinToString(",") { it.name }

    /** What [encode] wrote; names it doesn't know are skipped. */
    fun decode(text: String): Set<Section> =
        text.split(',').mapNotNull { name -> Section.entries.firstOrNull { it.name == name } }.toSet()

    /** The threads [rows] show, in order: what Select all picks (folded ones are left out). */
    fun shownLists(rows: List<Row>): List<TaskList> = rows.flatMap { row ->
        when (row) {
            is Row.Thread -> listOf(row.list)
            is Row.WorkingPanel -> row.lists
            is Row.Header, is Row.More -> emptyList()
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
        is Row.More -> "more:${row.section}"
    }
}
