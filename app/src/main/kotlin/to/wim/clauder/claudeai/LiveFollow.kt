package to.wim.clauder.claudeai

import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

/**
 * When the phone follows claude.ai live (see LiveSyncService): only while a session is working, or
 * waited for the person for less than [WAITING_FOLLOW_MS]. A thread left waiting for hours doesn't
 * keep the connection open; once nothing qualifies, the live connection stops by itself. It also
 * stops when claude.ai can't be read ([trusted]): a "Working" row the phone can no longer check
 * would otherwise keep it reading every [POLL_MS] for hours.
 */
object LiveFollow {
    /** How often the live connection reads claude.ai. */
    const val POLL_MS = 15_000L

    /** The same while the phone's screen is off: nobody is looking, and every read wakes the radio. */
    const val POLL_SCREEN_OFF_MS = 60_000L

    /** How long a waiting session is still followed, so a quick answer from Claude shows at once. */
    const val WAITING_FOLLOW_MS = 2 * 60 * 60 * 1000L

    /** After this many reads in a row without an answer, following live stops, once [OFFLINE_GRACE_MS] passed too. */
    const val MAX_FAILED_READS = 5

    /**
     * How long after claude.ai's last answer the following goes on whatever fails. Without a
     * stream the phone reads every [POLL_MS], so [MAX_FAILED_READS] alone would end it after about
     * a minute in a tunnel, and Android doesn't let the 15-minute read start it again.
     */
    const val OFFLINE_GRACE_MS = 10 * 60 * 1000L

    /** A board last read longer ago than this is too old to follow live. */
    const val STALE_MS = 60 * 60 * 1000L

    /**
     * Whether Clauder may read claude.ai by itself and show notifications: it is turned [on], and signed in with a
     * sign-in that claude.ai still accepts. Opening the app and Refresh read whatever this says.
     */
    fun allowed(on: Boolean, connected: Boolean, needsSignIn: Boolean): Boolean = on && connected && !needsSignIn

    /**
     * Whether what the phone knows is fresh enough to follow live: claude.ai answered at
     * [fetchedAtMillis], at most [STALE_MS] ago, and either fewer than [MAX_FAILED_READS] reads in
     * a row failed since or the answer is at most [OFFLINE_GRACE_MS] old. The 15-minute reads go
     * on, and the first one that answers starts it again when Android allows.
     */
    fun trusted(fetchedAtMillis: Long?, failedReads: Int, nowMillis: Long): Boolean =
        fetchedAtMillis != null && nowMillis - fetchedAtMillis <= STALE_MS &&
            (failedReads < MAX_FAILED_READS || nowMillis - fetchedAtMillis <= OFFLINE_GRACE_MS)

    /** The sessions in [board] (as shown at [nowMillis]) that are worth following live. */
    fun followed(board: List<TaskList>, nowMillis: Long): List<TaskList> = board.filter { list ->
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
