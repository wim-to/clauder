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
)

object AlertLedger {
    /** How long a thread must work in one go before its next wait alerts again. */
    const val WORK_MS = 2 * 60_000L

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
                val stillWaiting = previous?.state == SessionState.Waiting && previous.apiStatus == status && !asksAnother
                val worked = m.workingSince?.let { nowMillis - it >= WORK_MS } == true
                val alert = !stillWaiting && (
                    m.status == null ||
                        worked ||
                        asksAnother ||
                        (NotificationPlan.urgent(status) && status != m.status) ||
                        nowMillis - m.atMillis >= RENOTIFY_MS
                    )
                alert to if (alert) AlertMark(status, nowMillis, question = question) else m.copy(workingSince = null, question = m.question ?: question)
            }
        }
    }

    /**
     * What to remember of [mark] once its row left the board (the working and waiting sessions),
     * with the [state] it has now, or null when claude.ai no longer lists it. Resolved, archived or
     * gone: the next wait is a new one and alerts. Idle: it only stopped working.
     */
    fun left(mark: AlertMark?, state: SessionState?): AlertMark? = when (state) {
        null, SessionState.Done, SessionState.Ended -> if (mark == null) null else AlertMark()
        else -> mark?.copy(workingSince = null)
    }

    /**
     * True when [next] is a project thread with a result to review (Ready for review) that has a
     * reply [previous] didn't: claude.ai's `last_reply_at` moved. Such a reply goes on the quiet
     * "Updates" channel again, also when it was swiped away, while the "Waiting on you" sound keeps
     * to [decide]'s once per hand-over. A plain session has no reply time, so it never counts.
     */
    fun newReply(previous: TaskList?, next: TaskList): Boolean =
        previous != null &&
            next.apiStatus == ThreadStatus.ReadyForReview &&
            !isPlainSession(next) &&
            next.updatedAt != previous.updatedAt

    /**
     * True when [next] newly waits for the person to act: it just began to, or it now asks or failed
     * on something else than [previous] did. Its notification then shows, also when [decide] says it
     * makes no sound: a question must never go without one. A plain session has no reply time
     * ([newReply]), so its result shows again after every turn it was seen working.
     */
    fun newWait(previous: TaskList?, next: TaskList): Boolean {
        val status = next.apiStatus
        if (status == ThreadStatus.ReadyForReview) return isPlainSession(next) && previous?.state == SessionState.Running
        if (!NotificationPlan.urgent(status)) return false
        return previous?.apiStatus != status || previous.need != next.need ||
            (status == ThreadStatus.Failed && previous.updatedAt != next.updatedAt)
    }

    private fun isPlainSession(list: TaskList) = list.key.startsWith(TaskList.CLAUDE_AI_KEY_PREFIX + PLAIN_SESSION_PART)

    /** The part of a row key that marks a plain Code session rather than a project thread. */
    private const val PLAIN_SESSION_PART = "session:"

    /** [marks] without the threads last touched more than [FORGET_MS] ago. */
    fun prune(marks: Map<String, AlertMark>, nowMillis: Long): Map<String, AlertMark> =
        marks.filterValues { (it.status != null || it.workingSince != null) && nowMillis - maxOf(it.atMillis, it.workingSince ?: 0) < FORGET_MS }

    fun toJson(marks: Map<String, AlertMark>): String = JSONObject().apply {
        marks.forEach { (key, m) ->
            put(
                key,
                JSONObject()
                    .put("status", m.status?.name ?: JSONObject.NULL)
                    .put("at", m.atMillis)
                    .put("workingSince", m.workingSince ?: JSONObject.NULL)
                    .put("question", m.question ?: JSONObject.NULL),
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
                )
            }.toMap()
        } catch (e: JSONException) {
            emptyMap()
        }
    }
}
