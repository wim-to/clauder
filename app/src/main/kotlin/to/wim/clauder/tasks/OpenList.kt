package to.wim.clauder.tasks

import to.wim.clauder.claudeai.ProjectOverview

/**
 * What the one screen shows: everything that is still open, most urgent first, then what Claude is
 * working on, the pull requests and the pages and files the threads delivered, and what was
 * checked off. Open is a thread that waits for the person, is ready for
 * review, failed or went idle: the ones to check off or open. A working thread is not counted, as
 * there is nothing to do for it yet. Archived threads are left out.
 */
object OpenList {
    /** How many checked-off threads show before "Show N more". */
    const val CHECKED_PREVIEW = 5

    /** How many pull requests, and how many pages and files, show before "Show N more". */
    const val DELIVERED_PREVIEW = 3

    /** The parts of the list, top to bottom. The last three fold. */
    enum class Part(val folds: Boolean = false) {
        Open, Idle, Working, PullRequests(folds = true), Library(folds = true), Checked(folds = true),
    }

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
        /** Waiting on you, then ready for review, then failed. */
        val urgent: List<TaskList>,
        val idle: List<TaskList>,
        val working: List<TaskList>,
        val checked: List<TaskList>,
        /** Open pull requests first, then the merged and closed ones, newest thread first in each. */
        val prs: List<ProjectLibrary.Pr> = emptyList(),
        /** The pages and files the threads delivered, newest thread first. */
        val outputs: List<ProjectLibrary.Output> = emptyList(),
    ) {
        val openCount: Int get() = urgent.size + idle.size
    }

    /** What [list] is filtered on, or null for a plain session without a repository. */
    fun groupId(list: TaskList): String? = list.projectId ?: list.group?.let { REPO_PREFIX + it }

    /** [lists] of the group [filter]; all of them without one. */
    fun of(lists: List<TaskList>, filter: String?): List<TaskList> =
        if (filter == null) lists else lists.filter { groupId(it) == filter }

    /** [lists] in their parts. Pull requests, pages and files come from [delivered], which also holds
     * a thread whose Undo still shows, so that nothing it delivered comes and goes with it. */
    fun content(lists: List<TaskList>, delivered: List<TaskList> = lists): Content {
        val layout = SessionsLayout.layout(lists)
        return Content(
            urgent = layout.of(ThreadStatus.Section.WaitingOnYou) +
                layout.of(ThreadStatus.Section.ReadyForReview) +
                layout.of(ThreadStatus.Section.Failed),
            idle = layout.of(ThreadStatus.Section.Idle),
            working = layout.of(ThreadStatus.Section.Working),
            checked = layout.of(ThreadStatus.Section.Resolved),
            prs = ProjectLibrary.pullRequests(delivered).sortedBy { it.pr.state != PrState.Open },
            outputs = ProjectLibrary.outputs(delivered),
        )
    }

    /**
     * The filters: every project claude.ai lists, also one with nothing open, as its page and
     * what it delivered are reached through its filter, then the repositories of plain sessions. The one that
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
        /** Nothing is open; Claude still works on [working] threads. */
        data class AllDone(val working: Int) : Row

        /** The title of [part] with its count. [open] is false while it is folded. */
        data class Header(val part: Part, val count: Int, val open: Boolean = true) : Row

        /** Thread [index] of the [count] that make one group of tiles. */
        data class Thread(val part: Part, val list: TaskList, val index: Int, val count: Int) : Row

        /** Pull request [index] of the [count] that show. */
        data class Pr(val item: ProjectLibrary.Pr, val index: Int, val count: Int) : Row

        /** Page or file [index] of the [count] that show. */
        data class Output(val item: ProjectLibrary.Output, val index: Int, val count: Int) : Row

        /** "Show N more" under the first rows of [part]. */
        data class More(val part: Part, val hidden: Int) : Row
    }

    /** Which parts are unfolded before anything is tapped: with a project chosen, what it delivered
     * is part of what one came for; the whole list keeps to what is open. */
    fun unfoldedAtFirst(filter: String?): Set<Part> =
        if (filter == null) emptySet() else setOf(Part.PullRequests, Part.Library)

    /** The rows of [content]. A part that folds shows its rows only while it is in [unfolded], and
     * only the first few of them unless it is in [whole]. */
    fun rows(content: Content, unfolded: Set<Part> = emptySet(), whole: Set<Part> = emptySet()): List<Row> = buildList {
        fun threads(part: Part, lists: List<TaskList>) =
            lists.forEachIndexed { index, list -> add(Row.Thread(part, list, index, lists.size)) }
        if (content.openCount == 0) add(Row.AllDone(content.working.size))
        threads(Part.Open, content.urgent)
        if (content.idle.isNotEmpty()) {
            add(Row.Header(Part.Idle, content.idle.size))
            threads(Part.Idle, content.idle)
        }
        if (content.working.isNotEmpty()) {
            add(Row.Header(Part.Working, content.working.size))
            threads(Part.Working, content.working)
        }
        fun <T> folding(part: Part, all: List<T>, preview: Int, show: (List<T>) -> Unit) {
            if (all.isEmpty()) return
            add(Row.Header(part, all.size, part in unfolded))
            if (part !in unfolded) return
            val shown = if (part in whole) all else all.take(preview)
            show(shown)
            if (shown.size < all.size) add(Row.More(part, all.size - shown.size))
        }
        folding(Part.PullRequests, content.prs, DELIVERED_PREVIEW) { prs ->
            prs.forEachIndexed { index, pr -> add(Row.Pr(pr, index, prs.size)) }
        }
        folding(Part.Library, content.outputs, DELIVERED_PREVIEW) { outputs ->
            outputs.forEachIndexed { index, output -> add(Row.Output(output, index, outputs.size)) }
        }
        folding(Part.Checked, content.checked, CHECKED_PREVIEW) { threads(Part.Checked, it) }
    }

    /** The threads [rows] show, in order: what Select all picks. */
    fun shownLists(rows: List<Row>): List<TaskList> = rows.filterIsInstance<Row.Thread>().map { it.list }

    /** A stable key per row, for lazy lists. */
    fun key(row: Row): String = when (row) {
        is Row.AllDone -> "all-done"
        is Row.Header -> "header:${row.part}"
        is Row.Thread -> row.list.key
        is Row.Pr -> "pr:${row.item.pr.url}"
        is Row.Output -> "output:${row.item.link.url}"
        is Row.More -> "more:${row.part}"
    }

    private const val REPO_PREFIX = "repo:"
}
