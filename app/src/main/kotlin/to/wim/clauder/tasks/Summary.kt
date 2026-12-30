package to.wim.clauder.tasks

/** All sessions in one line, for the quick settings tile. */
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

    companion object {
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

/** The Quick Settings tile: whether it is lit, and whether a tap switches Clauder or opens it to sign in. */
enum class TileLook(val active: Boolean, val tapSwitches: Boolean) {
    SignedOut(active = false, tapSwitches = false),
    Off(active = false, tapSwitches = true),
    On(active = true, tapSwitches = true),
    ;

    companion object {
        fun of(connected: Boolean, on: Boolean): TileLook = when {
            !connected -> SignedOut
            on -> On
            else -> Off
        }
    }
}

/** Which notifications to show, and how each one looks and sounds. */
object NotificationPlan {
    /**
     * Whether a session's notification is posted now. One that is no longer
     * [showing] was swiped away and stays away on a silent redraw, until there is something new to
     * say ([alert]). [restore] puts it back anyway: the app took it away itself (a Resolved that
     * failed, a mute that was lifted), Android did (a restart, an update), notifications were only just
     * allowed, what it says is new or Clauder took it away for a moment ([AlertLedger.show]) or its Live Update is new ([newLiveUpdate]).
     */
    fun posts(alert: Boolean, showing: Boolean, restore: Boolean): Boolean = alert || restore || showing

    /**
     * Whether another notification fits next to the [active] ones. Android refuses more than 25 per app, so the last
     * places are kept for what asks the person something.
     */
    fun fits(kind: Kind, active: Int): Boolean = kind == Kind.Urgent || active < QUIET_LIMIT

    private const val QUIET_LIMIT = 18

    /**
     * True when the thread's steps show up for the first time, or it has them and changed status. Any other
     * change only updates a notification that is still there, so one that was swiped away stays away.
     */
    fun newLiveUpdate(previous: TaskList?, next: TaskList): Boolean =
        next.items.isNotEmpty() && (previous == null || previous.items.isEmpty() || previous.apiStatus != next.apiStatus)

    /**
     * The notification channel of each claude.ai status: every status that gets a notification has
     * a channel of its own, named with the Claude app's word for it, so its sound, vibration and
     * pop-up can be set apart in the system settings. Needs you, Needs input and Failed make a sound,
     * Ready for review shows without one, Working is the silent Live Update. Idle, landing, resolved,
     * completed and archived threads get no notification (as in the Claude app); should one ever be
     * posted, it goes on the silent Working channel.
     */
    fun channelId(status: ThreadStatus): String = when (status) {
        ThreadStatus.NeedsYou -> "needs_you"
        ThreadStatus.NeedsInput -> "needs_input"
        ThreadStatus.Failed -> "failed"
        ThreadStatus.ReadyForReview -> "ready_for_review"
        else -> "working"
    }

    /** The channels that make a sound: only the ones where Claude can't go on without the person. The
     * rest is news that can wait, so it shows without one. A pull request's CI that failed is news too:
     * Claude works on it, and asks when it can't. */
    fun sounds(channelId: String): Boolean = CHANNEL_STATUSES.any { urgent(it) && channelId(it) == channelId }

    /** A notification's buttons. */
    enum class Button { Answer, Open, OpenPr, CheckOff, Mute }

    /**
     * The buttons of a thread's notification, in the order of the thread's own actions
     * ([RowActions]): first what there is to open, then Check off and Mute, on every notification
     * of a thread that is still [open]. A question ([asks]) is answered first; else its pull request,
     * when it has one. After an error ([failed]) there is no question to answer, so that one opens the
     * thread. Android shows three at most, which this never exceeds.
     */
    fun buttons(asks: Boolean, hasPr: Boolean, open: Boolean, failed: Boolean = false): List<Button> = listOfNotNull(
        if (failed) Button.Open else if (asks) Button.Answer else Button.OpenPr.takeIf { hasPr },
        Button.CheckOff.takeIf { open },
        Button.Mute.takeIf { open },
    )

    /** Resolved on a notification changes the thread on claude.ai: never from a locked phone. */
    const val RESOLVE_NEEDS_UNLOCK = true

    /** The statuses with a channel of their own, in the widgets' order. */
    val CHANNEL_STATUSES = listOf(ThreadStatus.NeedsYou, ThreadStatus.NeedsInput, ThreadStatus.Failed, ThreadStatus.ReadyForReview, ThreadStatus.Working)

    /** How a session's notification looks and sounds. */
    enum class Kind {
        /** Claude can't go on without you (Needs you, Needs input, Failed): a sound, the "waiting on
         * you" colour and a button to answer or open it. */
        Urgent,

        /** A result that needs no answer right away (Ready for review): no sound, a quiet grey. */
        Quiet,

        /** Everything else: silent. */
        Progress,
    }

    /** How urgent claude.ai's [status] is: a question or an error (Needs you, Needs input, Failed) above a result to
     * review, above the rest. A wait alerts again when it gets more urgent than the one that last
     * alerted. */
    fun urgency(status: ThreadStatus?): Int = when (status) {
        ThreadStatus.NeedsYou, ThreadStatus.NeedsInput, ThreadStatus.Failed -> 2
        ThreadStatus.ReadyForReview -> 1
        else -> 0
    }

    /** True when claude.ai's [status] asks the person to act now: Needs you, Needs input or Failed. */
    fun urgent(status: ThreadStatus?): Boolean = urgency(status) >= 2

    /** The kind of a session's notification with [status] (coarse) and [threadStatus] (claude.ai's
     * own). */
    fun kind(status: LiveUpdate.Status, threadStatus: ThreadStatus): Kind = when {
        status != LiveUpdate.Status.Waiting -> Kind.Progress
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
