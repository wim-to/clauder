package to.wim.clauder.tasks

/** The sessions the Tasks screen shows: the Worker's list, kept up to date by pushes. */
object SessionBoard {
    /** Adds or replaces [incoming] unless the board already has a newer copy. Newest first. */
    fun merge(current: List<TaskList>, incoming: TaskList): List<TaskList> {
        val existing = current.firstOrNull { it.key == incoming.key }
        if (existing != null && existing.seq >= incoming.seq) return current
        return sort(current.filterNot { it.key == incoming.key } + incoming)
    }

    /** Merges a full list from the Worker with what pushes already brought in. */
    fun mergeAll(current: List<TaskList>, fetched: List<TaskList>): List<TaskList> =
        fetched.fold(current) { board, list -> merge(board, list) }

    /** Active sessions first, then the ones that finished (all done, or closed). */
    fun split(lists: List<TaskList>): Pair<List<TaskList>, List<TaskList>> = lists.partition { !it.isFinished }

    /** What the phone keeps between app starts: the newest [max] sessions. */
    fun keep(lists: List<TaskList>, max: Int = MAX_KEPT): List<TaskList> = sort(lists).take(max)

    const val MAX_KEPT = 20

    /** Sessions per project (or repository), in the order the first of each appears; sessions
     * without either come last, under a null name. */
    fun groups(lists: List<TaskList>): List<Pair<String?, List<TaskList>>> {
        val named = lists.filter { it.group != null }.groupBy { it.group }.toList()
        val rest = lists.filter { it.group == null }
        return if (rest.isEmpty()) named else named + (null to rest)
    }

    /** The three parts of the Tasks screen, top to bottom. */
    enum class Status { NeedsInput, Running, Inactive }

    /** One project (or repository) inside a status section, with its sessions in that status. */
    data class Section(val group: String?, val sessions: List<TaskList>)

    /** The Tasks screen's content: sessions that wait for you, sessions that are working (CI waits
     * included), and idle or finished ones, each grouped by project. Sessions that have waited for
     * you longer than [WAITING_LONG_MS] are kept apart in [waitingLong], so fresh ones stand out. */
    data class Board(
        val needsInput: List<Section>,
        val running: List<Section>,
        val inactive: List<Section>,
        val waitingLong: List<Section> = emptyList(),
    ) {
        fun sections(status: Status): List<Section> = when (status) {
            Status.NeedsInput -> needsInput
            Status.Running -> running
            Status.Inactive -> inactive
        }
    }

    /** Which section [list] belongs in, by its shown state. */
    fun status(list: TaskList): Status = when {
        isInactive(list) -> Status.Inactive
        list.state == SessionState.Waiting -> Status.NeedsInput
        else -> Status.Running
    }

    /** [lists] with each session's state as shown at [nowMillis] (see [TaskList.shown]), split by
     * [status] and grouped by project within each (sessions without a project last). */
    fun board(lists: List<TaskList>, nowMillis: Long): Board {
        val byStatus = lists.map { it.shown(nowMillis) }.groupBy { status(it) }
        val (long, fresh) = byStatus[Status.NeedsInput].orEmpty().partition { waitingLong(it, nowMillis) }
        return Board(sections(fresh), sections(byStatus[Status.Running].orEmpty()), sections(byStatus[Status.Inactive].orEmpty()), sections(long))
    }

    private fun sections(lists: List<TaskList>) = groups(lists).map { (group, members) -> Section(group, members) }

    /** True when [list] last did something more than [WAITING_LONG_MS] before [nowMillis]. A time
     * that can't be read counts as recent, so the session stays in view. */
    fun waitingLong(list: TaskList, nowMillis: Long): Boolean =
        list.updatedMillis()?.let { nowMillis - it > WAITING_LONG_MS } ?: false

    const val WAITING_LONG_MS = 24 * 60 * 60 * 1000L

    /** One line of the Tasks screen or the widget. */
    sealed interface Row {
        /** A status section's title with its count. Only the Inactive one folds, by tapping it. */
        data class StatusHeader(val status: Status, val count: Int, val open: Boolean) : Row

        /** A project's name inside a status section: a plain label, it doesn't fold. [waitingLong]
         * marks one inside the folded group of sessions that have waited over a day. */
        data class ProjectHeader(val status: Status, val group: String?, val waitingLong: Boolean = false) : Row

        /** The fold at the end of Needs input that holds the sessions waiting over a day. It
         * starts folded; tapping it opens or closes it. */
        data class WaitingLongHeader(val count: Int, val open: Boolean) : Row

        /** A session inside a status section. */
        data class Session(val status: Status, val list: TaskList) : Row

        /** Every running session in one compact bar, at the top of the Tasks screen. */
        data class RunningBar(val sessions: List<TaskList>) : Row
    }

    /** The Tasks screen, top to bottom: Needs input, Running, Inactive, leaving out empty sections.
     * Inactive starts folded and shows its sessions only while [inactiveOpen]; the widget passes
     * [withInactive] false to leave it out. A section whose only sessions have no project needs
     * no project header. With [compactRunning] (the Tasks screen), the running sessions go first,
     * together in one [Row.RunningBar], instead of in their own section. */
    fun rows(
        board: Board,
        inactiveOpen: Boolean,
        withInactive: Boolean = true,
        compactRunning: Boolean = false,
        foldWaitingLong: Boolean = false,
        waitingLongOpen: Boolean = false,
    ): List<Row> = buildList {
        if (compactRunning && board.running.isNotEmpty()) add(Row.RunningBar(board.running.flatMap { it.sessions }))
        Status.entries.forEach { status ->
            if (status == Status.Inactive && !withInactive) return@forEach
            if (status == Status.Running && compactRunning) return@forEach
            val waitingLong = if (status == Status.NeedsInput) board.waitingLong else emptyList()
            // Without the fold (the widget), the long waits simply follow the fresh ones.
            val sections = if (foldWaitingLong || waitingLong.isEmpty()) board.sections(status)
            else sections(board.sections(status).flatMap { it.sessions } + waitingLong.flatMap { it.sessions })
            val folded = if (foldWaitingLong) waitingLong else emptyList()
            if (sections.isEmpty() && folded.isEmpty()) return@forEach
            val open = status != Status.Inactive || inactiveOpen
            add(Row.StatusHeader(status, (sections + folded).sumOf { it.sessions.size }, open))
            if (!open) return@forEach
            addSections(status, sections, waitingLong = false)
            if (folded.isEmpty()) return@forEach
            add(Row.WaitingLongHeader(folded.sumOf { it.sessions.size }, waitingLongOpen))
            if (waitingLongOpen) addSections(status, folded, waitingLong = true)
        }
    }

    private fun MutableList<Row>.addSections(status: Status, sections: List<Section>, waitingLong: Boolean) {
        sections.forEach { section ->
            if (section.group != null || sections.size > 1) add(Row.ProjectHeader(status, section.group, waitingLong))
            section.sessions.forEach { add(Row.Session(status, it)) }
        }
    }

    /** A stable key per row, for lazy lists. */
    fun key(row: Row): String = when (row) {
        is Row.StatusHeader -> "status:${row.status}"
        is Row.ProjectHeader -> "project:${row.status}:${if (row.waitingLong) "long:" else ""}${row.group.orEmpty()}"
        is Row.WaitingLongHeader -> "waiting-long"
        is Row.Session -> row.list.key
        is Row.RunningBar -> "running-bar"
    }

    /** Idle (nothing for you, nothing running) or finished. */
    fun isInactive(list: TaskList): Boolean = list.isFinished || list.state == SessionState.Idle

    /** Sessions without steps or tasks (a session that only stopped or ended) are left out, except
     * threads only claude.ai knows, which never have any. */
    fun sort(lists: List<TaskList>): List<TaskList> =
        lists.filter { (it.items.isNotEmpty() || it.fromClaudeAi) && it.key != "demo" }.sortedByDescending { it.updatedAt }
}
