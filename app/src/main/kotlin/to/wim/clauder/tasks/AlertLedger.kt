package to.wim.clauder.tasks

import org.json.JSONException
import org.json.JSONObject

/**
 * What the phone remembers per thread about its "Waiting on you" alerts, so a thread makes a sound
 * once per real hand-over to the person and not on every read that shows it waiting again.
 *
 * claude.ai's status for a busy thread goes back and forth: every wake in it (a pull request event,
 * a helper that finished, a message from the coordinator) is a short turn that goes Working and
 * back to Ready for review, and each new reply changes the text a waiting thread shows. None of
 * that is new for the person. So a thread alerts again only when:
 * - it has never alerted, or it was resolved since;
 * - it worked for at least [WORK_MS] in one go since its last alert (a real new turn, such as one
 *   the person started by replying);
 * - it now waits more urgently than when it last alerted (see [NotificationPlan.urgency]): a
 *   question after a result to review;
 * - it stopped on an error after a question, or asks something after an error;
 * - its decision card asks another question than the one it last alerted for;
 * - it asks again (a higher [TaskList.asked]; a lower one is an earlier question that still stands), at least [ASK_AGAIN_MS] after its last alert (Claude went on in between,
 *   even if no read saw that);
 * - or its last alert is older than [RENOTIFY_MS].
 */
data class AlertMark(
    /** The status the thread had when it last made a sound, or null when it never did since it
     * was last resolved. */
    val status: ThreadStatus? = null,
    val atMillis: Long = 0,
    /** When the thread started working, while it works; null otherwise. */
    val workingSince: Long? = null,
    /** Which question it last made a sound for (a hash, not its text); null when it asked none. */
    val question: Int? = null,
    /** What its last notification told ([AlertLedger.show]); null when Clauder took that one away itself. */
    val shown: Int? = null,
    /** The [TaskList.asked] it was last seen waiting with; null when that isn't known. */
    val asked: Long? = null,
)

object AlertLedger {
    /** How long a thread must work in one go before its next wait alerts again. */
    const val WORK_MS = 2 * 60_000L

    /** Another question this soon after the last sound only shows: the person is still at it. */
    const val ASK_AGAIN_MS = 30_000L

    /** After this long, a thread that waits again alerts again whatever happened in between. */
    const val RENOTIFY_MS = 6 * 60 * 60_000L

    /** Marks of threads not seen for this long are forgotten. */
    const val FORGET_MS = 7 * 24 * 60 * 60_000L

    /**
     * Whether [next] should make a sound now, and what to remember about it. [previous] is the copy
     * the phone had before this read (null when the row wasn't listed, such as an idle thread), and
     * [mark] what the ledger holds for it.
     */
    fun decide(previous: TaskList?, next: TaskList, mark: AlertMark?, nowMillis: Long): Pair<Boolean, AlertMark> {
        val m = mark ?: AlertMark()
        return when (next.state) {
            SessionState.Running -> false to m.copy(workingSince = m.workingSince ?: nowMillis)
            // Resolved or archived: the next wait is a new one.
            SessionState.Done, SessionState.Ended -> false to AlertMark()
            SessionState.Idle -> false to m.copy(workingSince = null)
            SessionState.Waiting -> {
                val status = next.apiStatus
                val question = next.decision?.question?.hashCode()
                val asksAnother = NotificationPlan.urgent(status) && question != null && m.question != null && question != m.question
                val asked = next.asked.takeIf { NotificationPlan.urgent(status) }
                val asksAgain = asked != null && m.asked != null && asked > m.asked && nowMillis - m.atMillis >= ASK_AGAIN_MS
                val stillWaiting = previous?.state == SessionState.Waiting && previous.apiStatus == status && !asksAnother && !asksAgain
                val worked = m.workingSince?.let { nowMillis - it >= WORK_MS } == true
                val alert = !stillWaiting && (
                    m.status == null ||
                        worked ||
                        asksAnother ||
                        asksAgain ||
                        (NotificationPlan.urgent(status) && status != m.status) ||
                        nowMillis - m.atMillis >= RENOTIFY_MS
                    )
                alert to if (alert) {
                    AlertMark(status, nowMillis, question = question, shown = m.shown, asked = asked ?: m.asked)
                } else {
                    m.copy(workingSince = null, question = m.question ?: question, asked = asked ?: m.asked)
                }
            }
        }
    }

    /**
     * What to remember of [mark] once its row left the board (the working and waiting sessions),
     * with the [state] it has now, or null when claude.ai no longer lists it. Resolved, archived or
     * gone: the next wait is a new one and alerts. Idle: it only stopped working; when that was a real
     * turn ([WORK_MS]), its next wait alerts too.
     */
    fun left(mark: AlertMark?, state: SessionState?, nowMillis: Long): AlertMark? = when {
        mark == null -> null
        state == null || state == SessionState.Done || state == SessionState.Ended -> AlertMark()
        mark.workingSince != null && nowMillis - mark.workingSince >= WORK_MS -> mark.copy(status = null, workingSince = null)
        else -> mark.copy(workingSince = null)
    }

    /** What [show] decided: whether the notification is [shown] again when it isn't there any more,
     * whether that is [news] (a next reply to review, which may use its quiet channel), and the [mark] to keep. */
    data class Shown(val shown: Boolean, val news: Boolean, val mark: AlertMark)

    /**
     * Whether the notification of [next] must be there after this read, sound or not ([decide]). [showing]:
     * it still is, from before the read. Two rules keep a wait from going without one:
     * - what it says is new, compared with what was last shown for the thread and not with the last read (a
     *   reply can already be there while the turn that wrote it still ends);
     * - Clauder took it away itself, as the thread worked or went idle for a moment.
     * One the person swiped away or opened stays away until there is something new.
     */
    fun show(previous: TaskList?, next: TaskList, mark: AlertMark, showing: Boolean): Shown {
        if (next.state != SessionState.Waiting) return Shown(shown = false, news = false, if (isPlainSession(next)) mark.copy(shown = null) else away(mark, showing))
        // Events that couldn't be read say nothing new.
        val content = contentOf(if (next.asked == null) next.copy(asked = mark.asked) else next)
        val shown = mark.shown != content || (NotificationPlan.urgent(next.apiStatus) && previous?.apiStatus != next.apiStatus)
        val news = mark.shown != null && mark.shown != content && next.apiStatus == ThreadStatus.ReadyForReview
        return Shown(shown, news, mark.copy(shown = content))
    }

    /** [mark] once Clauder takes the thread's notification away: one that was [showing] comes back with the next wait. */
    fun away(mark: AlertMark, showing: Boolean): AlertMark = if (showing) mark.copy(shown = null) else mark

    /** What the thread's notification tells, as a hash: another one is worth showing again. A plain session's
     * time is its last event, not a reply, so it doesn't count for a result; every turn it is seen working does ([show]). */
    private fun contentOf(list: TaskList): Int = when {
        NotificationPlan.urgent(list.apiStatus) ->
            listOf(list.apiStatus.name, list.need, list.decision?.question, list.asked, list.updatedAt.takeIf { list.apiStatus == ThreadStatus.Failed })
        isPlainSession(list) -> listOf(list.apiStatus.name)
        else -> listOf(list.apiStatus.name, list.updatedAt)
    }.hashCode()

    private fun isPlainSession(list: TaskList) = list.key.startsWith(TaskList.CLAUDE_AI_KEY_PREFIX + PLAIN_SESSION_PART)

    /** The part of a row key that marks a plain Code session rather than a project thread. */
    private const val PLAIN_SESSION_PART = "session:"

    /** [marks] without the threads last touched more than [FORGET_MS] ago, unless they are still [listed]. */
    fun prune(marks: Map<String, AlertMark>, nowMillis: Long, listed: Set<String> = emptySet()): Map<String, AlertMark> =
        marks.filter { (key, it) ->
            (it.status != null || it.workingSince != null || it.shown != null) &&
                (key in listed || nowMillis - maxOf(it.atMillis, it.workingSince ?: 0) < FORGET_MS)
        }

    fun toJson(marks: Map<String, AlertMark>): String = JSONObject().apply {
        marks.forEach { (key, m) ->
            put(
                key,
                JSONObject()
                    .put("status", m.status?.name ?: JSONObject.NULL)
                    .put("at", m.atMillis)
                    .put("workingSince", m.workingSince ?: JSONObject.NULL)
                    .put("question", m.question ?: JSONObject.NULL)
                    .put("shown", m.shown ?: JSONObject.NULL)
                    .put("asks", m.asked ?: JSONObject.NULL),
            )
        }
    }.toString()

    fun fromJson(text: String?): Map<String, AlertMark> {
        if (text.isNullOrBlank()) return emptyMap()
        return try {
            val o = JSONObject(text)
            o.keys().asSequence().mapNotNull { key ->
                val m = o.optJSONObject(key) ?: return@mapNotNull null
                key to AlertMark(
                    status = ThreadStatus.entries.firstOrNull { it.name == m.optString("status") },
                    atMillis = m.optLong("at"),
                    workingSince = if (m.isNull("workingSince")) null else m.optLong("workingSince"),
                    question = if (m.isNull("question")) null else m.optInt("question"),
                    shown = if (m.isNull("shown")) null else m.optInt("shown"),
                    asked = if (m.isNull("asks")) null else m.optLong("asks"),
                )
            }.toMap()
        } catch (e: JSONException) {
            emptyMap()
        }
    }
}
