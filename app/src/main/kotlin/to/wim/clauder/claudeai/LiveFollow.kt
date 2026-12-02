package to.wim.clauder.claudeai

import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

/**
 * When the phone follows claude.ai live (see LiveSyncService): only while a session is working, or
 * waited for the person for less than [WAITING_FOLLOW_MS]. A thread left waiting for hours doesn't
 * keep the connection open; once nothing qualifies, the live connection stops by itself.
 */
object LiveFollow {
    /** How often the live connection reads claude.ai. */
    const val POLL_MS = 15_000L

    /** How long a waiting session is still followed, so a quick answer from Claude shows at once. */
    const val WAITING_FOLLOW_MS = 2 * 60 * 60 * 1000L

    /** The sessions in [board] (as shown at [nowMillis]) that are worth following live. */
    fun followed(board: List<TaskList>, nowMillis: Long): List<TaskList> = board.map { it.shown(nowMillis) }.filter { list ->
        when (list.state) {
            SessionState.Running -> true
            SessionState.Waiting -> millis(list.updatedAt)?.let { nowMillis - it < WAITING_FOLLOW_MS } ?: false
            else -> false
        }
    }

    fun shouldFollow(board: List<TaskList>, nowMillis: Long): Boolean = followed(board, nowMillis).isNotEmpty()

    private fun millis(text: String): Long? = try {
        java.time.Instant.parse(text).toEpochMilli()
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }
}
