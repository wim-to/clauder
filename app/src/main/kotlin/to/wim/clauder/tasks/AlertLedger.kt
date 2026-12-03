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
 * - it now asks for a permission and the last alert wasn't for one;
 * - or its last alert is older than [RENOTIFY_MS].
 */
data class AlertMark(
    /** The status the thread had when it last made a sound, or null when it never did since it
     * was last resolved. */
    val status: ThreadStatus? = null,
    val atMillis: Long = 0,
    /** When the thread started working, while it works; null otherwise. */
    val workingSince: Long? = null,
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
                val stillWaiting = previous?.state == SessionState.Waiting && previous.apiStatus == status
                val worked = m.workingSince?.let { nowMillis - it >= WORK_MS } == true
                val alert = !stillWaiting && (
                    m.status == null ||
                        worked ||
                        (status == ThreadStatus.RequiresAction && m.status != ThreadStatus.RequiresAction) ||
                        nowMillis - m.atMillis >= RENOTIFY_MS
                    )
                alert to if (alert) AlertMark(status, nowMillis) else m.copy(workingSince = null)
            }
        }
    }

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
                    .put("workingSince", m.workingSince ?: JSONObject.NULL),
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
                )
            }.toMap()
        } catch (e: JSONException) {
            emptyMap()
        }
    }
}
