package to.wim.clauder.tasks

import to.wim.clauder.claudeai.ProjectOverview

/**
 * What the one screen shows: everything that is still open, most urgent first, then what Claude is
 * working on, what GitHub is about to merge and what was checked off. Open is a thread that waits
 * for the person (one that failed included), is ready for review or went idle: the ones to check
 * off or open. A working or landing thread is not counted, as there is nothing to do for it yet.
 * Archived threads are left out.
 */
object OpenList {
    /** How many checked-off threads show before "Show N more". */
    const val CHECKED_PREVIEW = 5

    /** The parts of the threads, top to bottom. The last one folds. */
    enum class Part(val folds: Boolean = false) { Open, Idle, Working, Landing, Checked(folds = true) }

    /** Something to filter on: a claude.ai project, or the repository of plain Code sessions. */
    data class Group(
        val id: String,
        val name: String,
        /** How many of its threads are open. */
        val open: Int,
        /** Null for a repository, which has no page or icon on claude.ai. */
        val projectId: String? = null,
        val look: ProjectLook? = null,
    )

    /** The threads of the list, newest first in each status. */
    data class Content(
        /** Waiting on you, then ready for review. */
        val urgent: List<TaskList>,
        val idle: List<TaskList>,
        val working: List<TaskList>,
        val landing: List<TaskList>,
        val checked: List<TaskList>,
    ) {
        val openCount: Int get() = urgent.size + idle.size
    }

    /** What [list] is filtered on, or null for a plain session without a repository. */
    fun groupId(list: TaskList): String? = list.projectId ?: list.group?.let { REPO_PREFIX + it }

    /** [lists] of the group [filter]; all of them without one. */
    fun of(lists: List<TaskList>, filter: String?): List<TaskList> =
        if (filter == null) lists else lists.filter { groupId(it) == filter }

    /** [lists] in their parts. */
    fun content(lists: List<TaskList>): Content {
        val layout = SessionsLayout.layout(lists)
        return Content(
            urgent = layout.of(ThreadStatus.Section.WaitingOnYou) +
                layout.of(ThreadStatus.Section.ReadyForReview),
            idle = layout.of(ThreadStatus.Section.Idle),
            working = layout.of(ThreadStatus.Section.Working),
            landing = layout.of(ThreadStatus.Section.Landing),
            checked = layout.of(ThreadStatus.Section.Resolved),
        )
    }

    /**
     * The filters: every project claude.ai lists, also one with nothing open, as its page is
     * reached through its filter, then the repositories of plain sessions. The one that
     * changed last comes first. How much is open doesn't move them, so a filter stays in its place
     * while its threads are checked off.
     */
    fun groups(lists: List<TaskList>, projects: List<ProjectOverview.Project>): List<Group> {
        val byGroup = lists.groupBy { groupId(it) }
        fun open(id: String) = content(byGroup[id].orEmpty()).openCount
        val known = projects.sortedByDescending { it.lastActivityMillis ?: 0L }
            .map { Group(it.id, it.name, open(it.id), projectId = it.id, look = it.look) }
        val ids = known.map { it.id }.toSet()
        val rest = lists.sortedByDescending { it.updatedMillis() ?: 0L }.mapNotNull { list ->
            val id = groupId(list)?.takeIf { it !in ids } ?: return@mapNotNull null
            val look = list.projectId?.let { ProjectLook.of(list.projectIcon, list.projectColor) }
            Group(id, list.group.orEmpty(), open(id), projectId = list.projectId, look = look)
        }
        return (known + rest).distinctBy { it.id }
    }

    /** The filter to use for the one that was picked ([asked]): none once claude.ai was read
     * ([read]) and doesn't list it any more, so the list never stays empty for a project that is gone. */
    fun filter(asked: String?, groups: List<Group>, read: Boolean): String? =
        asked?.takeIf { id -> !read || groups.any { it.id == id } }

    sealed interface Row {
        /** Nothing is open, Claude works on nothing and nothing is landing, so the list would be blank. */
        data object AllDone : Row

        /** The title of [part] with its count. [open] is false while it is folded. */
        data class Header(val part: Part, val count: Int, val open: Boolean = true) : Row

        /** Thread [index] of the [count] that make one group of tiles. */
        data class Thread(val part: Part, val list: TaskList, val index: Int, val count: Int) : Row

        /** "Show N more" under the first rows of [part]. */
        data class More(val part: Part, val hidden: Int) : Row
    }

    /** The rows of [content]. A part that folds shows its rows only while it is in [unfolded], and
     * only the first few of them unless it is in [whole]. */
    fun rows(content: Content, unfolded: Set<Part> = emptySet(), whole: Set<Part> = emptySet()): List<Row> = buildList {
        fun threads(part: Part, lists: List<TaskList>) =
            lists.forEachIndexed { index, list -> add(Row.Thread(part, list, index, lists.size)) }
        if (content.openCount == 0 && content.working.isEmpty() && content.landing.isEmpty()) add(Row.AllDone)
        threads(Part.Open, content.urgent)
        if (content.idle.isNotEmpty()) {
            add(Row.Header(Part.Idle, content.idle.size))
            threads(Part.Idle, content.idle)
        }
        if (content.working.isNotEmpty()) {
            add(Row.Header(Part.Working, content.working.size))
            threads(Part.Working, content.working)
        }
        if (content.landing.isNotEmpty()) {
            add(Row.Header(Part.Landing, content.landing.size))
            threads(Part.Landing, content.landing)
        }
        if (content.checked.isNotEmpty()) {
            val open = Part.Checked in unfolded
            add(Row.Header(Part.Checked, content.checked.size, open))
            if (open) {
                val shown = if (Part.Checked in whole) content.checked else content.checked.take(CHECKED_PREVIEW)
                threads(Part.Checked, shown)
                if (shown.size < content.checked.size) add(Row.More(Part.Checked, content.checked.size - shown.size))
            }
        }
    }

    /** The threads [rows] show, in order: what Select all picks. */
    fun shownLists(rows: List<Row>): List<TaskList> = rows.filterIsInstance<Row.Thread>().map { it.list }

    /** A stable key per row, for lazy lists. */
    fun key(row: Row): String = when (row) {
        Row.AllDone -> "all-done"
        is Row.Header -> "header:${row.part}"
        is Row.Thread -> row.list.key
        is Row.More -> "more:${row.part}"
    }

    private const val REPO_PREFIX = "repo:"
}
