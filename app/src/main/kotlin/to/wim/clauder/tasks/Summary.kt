package to.wim.clauder.tasks

/** All sessions in one line, for the summary notification and the quick settings tile. */
data class Summary(
    val working: Int,
    /** Threads in the Waiting on you section. */
    val waiting: Int,
    /** Working and waiting sessions, in the widgets' order: waiting on you, ready for
     * review, then working. */
    val active: List<TaskList>,
    /** Threads in the Ready for review section. */
    val review: Int = 0,
) {
    val isEmpty: Boolean get() = active.isEmpty()

    /** Done steps over all steps of the active sessions, for the status bar chip. */
    val done: Int get() = active.sumOf { it.doneCount }
    val total: Int get() = active.sumOf { it.items.size }

    /**
     * The active sessions' projects (else repository, else the thread's title) in the bar's order,
     * each named once with "×n" when it has several sessions, cut short so several fit on one line.
     */
    val names: List<String>
        get() = active.groupBy { it.group ?: it.title }.map { (name, lists) ->
            if (lists.size > 1) "${shortTitle(name)} ×${lists.size}" else shortTitle(name)
        }

    private fun shortTitle(title: String): String {
        val words = title.trim().split(Regex("\\s+"))
        return if (title.length <= MAX_NAME || words.size <= 1) title.clip(MAX_NAME + 4)
        else words.fold("") { acc, w -> if (acc.isEmpty()) w else if (acc.length + 1 + w.length <= MAX_NAME) "$acc $w" else acc } + "…"
    }

    companion object {
        /** Characters per name in the summary line. */
        const val MAX_NAME = 18

        /** [lists] as shown at [nowMillis], leaving out muted sessions. */
        fun from(lists: List<TaskList>, muted: Set<String>, nowMillis: Long): Summary {
            val shown = lists.filter { it.key !in muted && (it.items.isNotEmpty() || it.fromClaudeAi) }
            val bySection = shown.groupBy { it.apiStatus.section }
            val waiting = bySection[ThreadStatus.Section.WaitingOnYou].orEmpty()
            val review = bySection[ThreadStatus.Section.ReadyForReview].orEmpty()
            val working = bySection[ThreadStatus.Section.Working].orEmpty()
            return Summary(working.size, waiting.size, waiting + review + working, review.size)
        }
    }
}

/**
 * The summary notification's progress bar: one block per active session, in [Summary.active]'s
 * order (waiting first), coloured by what it is doing, with a dot at how far that session is.
 */
data class SummaryBar(val blocks: List<Kind>, val points: List<Int>) {
    enum class Kind { Waiting, Working, Holding }

    val max: Int get() = blocks.size * BLOCK

    companion object {
        const val BLOCK = 100

        fun from(summary: Summary, nowMillis: Long): SummaryBar {
            val blocks = summary.active.map { list ->
                when {
                    list.state == SessionState.Waiting -> Kind.Waiting
                    LiveUpdate.holding(list, list.wakeAtMillis(nowMillis)) != null -> Kind.Holding
                    else -> Kind.Working
                }
            }
            // Kept off the block's edges, so a dot at 0 or at the end still reads as inside it.
            val points = summary.active.mapIndexed { i, list ->
                val part = if (list.items.isEmpty()) 0 else list.doneCount * BLOCK / list.items.size
                i * BLOCK + part.coerceIn(BLOCK / 10, BLOCK - BLOCK / 10)
            }
            return SummaryBar(blocks, points)
        }
    }
}

/** The user's notification settings: [summary] is "One notification for all sessions",
 * [waitingAlerts] is "Alert when Claude waits" (off when the Claude app's own notifications do it). */
data class NotifyPrefs(val summary: Boolean = false, val waitingAlerts: Boolean = true)

/** Which notifications to show: one per session, or one summary plus the sessions that need you. */
object NotificationPlan {
    /** True when a change of the notification settings makes alerts due that the person swiped
     * away: the waiting alerts were turned on, or the summary was left. Any other change leaves
     * a swiped alert away. */
    fun restores(before: NotifyPrefs, after: NotifyPrefs): Boolean =
        (!before.waitingAlerts && after.waitingAlerts) || (before.summary && !after.summary)

    /** True when [list] gets a notification of its own. In summary mode only a session waiting for
     * you does, so it can alert, and only while those alerts are on; the rest is in the summary. */
    fun individual(list: TaskList, muted: Set<String>, prefs: NotifyPrefs, nowMillis: Long): Boolean {
        if (list.key in muted) return false
        return !prefs.summary || (prefs.waitingAlerts && list.state == SessionState.Waiting)
    }

    /**
     * Whether a session's notification is posted now. A plain alert ([plain]) that is no longer
     * [showing] was swiped away and stays away on a silent redraw, until there is something new to
     * say ([alert]). [restore] puts it back anyway: the app took it away itself (a Resolved that
     * failed, a mute that was lifted) or the person changed a notification setting.
     */
    fun posts(alert: Boolean, plain: Boolean, showing: Boolean, restore: Boolean): Boolean =
        alert || restore || !plain || showing

    /**
     * The notification channel of each claude.ai status: every status that gets a notification has
     * a channel of its own, named with the Claude app's word for it, so its sound, vibration and
     * pop-up can be set apart in the system settings. Needs you and Needs input make a sound, Ready
     * for review shows without one, Working is the silent Live Update. Idle, failed, resolved,
     * completed and archived threads get no notification of their own (as in the Claude app); should
     * one ever be posted, it goes on [SUMMARY_CHANNEL].
     */
    fun channelId(status: ThreadStatus): String = when (status) {
        ThreadStatus.NeedsYou -> "needs_you"
        ThreadStatus.NeedsInput -> "needs_input"
        ThreadStatus.ReadyForReview -> "ready_for_review"
        ThreadStatus.Working -> "working"
        else -> SUMMARY_CHANNEL
    }

    /** The channels that make a sound: only the ones where Claude can't go on without the person. The
     * rest is news that can wait, so it shows without one. A pull request's CI that failed is news too:
     * Claude works on it, and asks when it can't. */
    fun sounds(channelId: String): Boolean = CHANNEL_STATUSES.any { urgent(it) && channelId(it) == channelId }

    /** A notification's buttons. */
    enum class Button { Answer, OpenPr, CheckOff, Mute }

    /**
     * The buttons of a thread's notification, in the order of the thread's own actions
     * ([RowActions]): first what there is to open, then Check off and Mute, on every notification
     * of a thread that is still [open]. A question ([asks]) is answered first; else its pull request,
     * when it has one. Android shows three at most, which this never exceeds.
     */
    fun buttons(asks: Boolean, hasPr: Boolean, open: Boolean): List<Button> = listOfNotNull(
        if (asks) Button.Answer else Button.OpenPr.takeIf { hasPr },
        Button.CheckOff.takeIf { open },
        Button.Mute.takeIf { open },
    )

    /** Resolved on a notification changes the thread on claude.ai: never from a locked phone. */
    const val RESOLVE_NEEDS_UNLOCK = true

    /** The statuses with a channel of their own, in the widgets' order. */
    val CHANNEL_STATUSES = listOf(ThreadStatus.NeedsYou, ThreadStatus.NeedsInput, ThreadStatus.ReadyForReview, ThreadStatus.Working)

    /** The channel of the one notification for all sessions, and of the shade's bundles. */
    const val SUMMARY_CHANNEL = "all_sessions"

    /** How a session's notification looks and sounds. */
    enum class Kind {
        /** Claude needs your answer (Needs you, Needs input): a sound, the "waiting on you" colour
         * and an Answer button. */
        Urgent,

        /** A result that needs no answer right away (Ready for review): no sound, a quiet grey. */
        Quiet,

        /** Everything else, and every wait while "Alert when Claude waits" is off: silent. */
        Progress,
    }

    /** How urgent claude.ai's [status] is: a question (Needs you, Needs input) above a result to
     * review, above the rest. A wait alerts again when it gets more urgent than the one that last
     * alerted. */
    fun urgency(status: ThreadStatus?): Int = when (status) {
        ThreadStatus.NeedsYou, ThreadStatus.NeedsInput -> 2
        ThreadStatus.ReadyForReview -> 1
        else -> 0
    }

    /** True when claude.ai's [status] asks the person to act now: Needs you or Needs input. */
    fun urgent(status: ThreadStatus?): Boolean = urgency(status) >= 2

    /** The kind of a session's notification with [status] (coarse) and [threadStatus] (claude.ai's
     * own). With the waiting alerts off, every one is silent. */
    fun kind(status: LiveUpdate.Status, threadStatus: ThreadStatus, prefs: NotifyPrefs): Kind = when {
        !prefs.waitingAlerts || status != LiveUpdate.Status.Waiting -> Kind.Progress
        urgent(threadStatus) -> Kind.Urgent
        else -> Kind.Quiet
    }
}

/** Short numbers for tokens and cost, such as "1.2M tokens · ≈ $4.10". */
object Usage {
    fun tokens(count: Long): String = when {
        count >= 1_000_000 -> "%.1fM".format(java.util.Locale.ROOT, count / 1_000_000.0)
        count >= 1_000 -> "%dk".format(java.util.Locale.ROOT, count / 1_000)
        else -> "$count"
    }

    fun dollars(amount: Double): String = "$%.2f".format(java.util.Locale.ROOT, amount)
}
