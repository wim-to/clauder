package to.wim.clauder.tasks

/**
 * What a Live Update's status bar chip says. On a Wear OS watch the chip is all the notification
 * tray shows of a Live Update, next to the app name, so it says what the sessions are doing
 * instead of only a number. Its words are the Sessions screen's: the section and status names.
 */
sealed interface Chip {
    /** "1 waiting on you": threads in the Waiting on you section, which matter most. */
    data class WaitingOnYou(val count: Int) : Chip

    /** "1 ready for review". */
    data class ReadyForReview(val count: Int) : Chip

    /** "2 working". */
    data class Working(val count: Int) : Chip

    /** One thread that waits for the person, or has finished: its status's word, such as
     * "Needs you". */
    data class Status(val status: ThreadStatus) : Chip

    /** One working session: its steps, "3/5". */
    data class Steps(val done: Int, val total: Int) : Chip

    companion object {
        fun forSummary(summary: Summary): Chip = when {
            summary.waiting > 0 -> WaitingOnYou(summary.waiting)
            summary.review > 0 -> ReadyForReview(summary.review)
            else -> Working(summary.working)
        }

        fun forSession(update: LiveUpdate): Chip = when (update.status) {
            LiveUpdate.Status.Done, LiveUpdate.Status.Waiting -> Status(update.threadStatus)
            else -> Steps(update.done, update.total)
        }
    }
}
