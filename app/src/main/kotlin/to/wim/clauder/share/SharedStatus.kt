package to.wim.clauder.share

import to.wim.clauder.tasks.Summary

/**
 * The counts Clauder shares with Wim's Assistant app, so its widget can show a status row while
 * Clauder does all the reading of claude.ai. Only counts: no titles, names or ids.
 */
data class SharedStatus(val waiting: Int, val working: Int, val review: Int) {
    /** One row of the provider's cursor, in [COLUMNS]' order. */
    fun row(): Array<Any> = arrayOf(waiting, working, review)

    companion object {
        const val WAITING = "waiting"
        const val WORKING = "working"
        const val REVIEW = "review"
        val COLUMNS = arrayOf(WAITING, WORKING, REVIEW)

        /** The app that reads it, and the action that tells it the counts changed. */
        const val ASSISTANT_PACKAGE = "to.wim.assistant"
        const val ACTION_CHANGED = "to.wim.clauder.action.STATUS_CHANGED"

        /** The same counts as the status widget and the tile: muted sessions left out. */
        fun of(summary: Summary) = SharedStatus(summary.waiting, summary.working, summary.review)
    }
}
