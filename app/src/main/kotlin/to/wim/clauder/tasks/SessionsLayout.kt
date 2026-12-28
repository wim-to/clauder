package to.wim.clauder.tasks

/**
 * The threads claude.ai reports by status (see [ThreadStatus.Section]), newest first in each:
 * what the list ([OpenList]) and the widgets count and order. Archived threads are left out.
 */
object SessionsLayout {
    typealias Section = ThreadStatus.Section

    data class Layout(val sections: Map<Section, List<TaskList>>) {
        fun of(section: Section): List<TaskList> = sections[section].orEmpty()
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
}
