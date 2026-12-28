package to.wim.clauder.tasks

/**
 * What a Live Update's status bar chip says. On a Wear OS watch the chip is all the notification
 * tray shows of a Live Update, next to the app name, so it says what the session is doing
 * instead of only a number. Its words are the Claude app's status names.
 */
sealed interface Chip {
    /** One thread that waits for the person, or has finished: its status's word, such as
     * "Needs you". */
    data class Status(val status: ThreadStatus) : Chip

    /** One working session: its steps, "3/5". */
    data class Steps(val done: Int, val total: Int) : Chip

    companion object {
        fun forSession(update: LiveUpdate): Chip = when (update.status) {
            LiveUpdate.Status.Done, LiveUpdate.Status.Waiting -> Status(update.threadStatus)
            else -> Steps(update.done, update.total)
        }
    }
}
