package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Mark as read, the way the Claude app does it. Clauder only sends these when the person taps Mark as
 * read: never on its own while reading claude.ai, or `has_unread` would no longer say what the person
 * hasn't seen. The bodies are the Claude app's own request types:
 * - a thread: POST channels/{channel}/mark_read with `thread_id` and `last_read_message_id`;
 * - a plain session: POST sessions/{id}/mark_read with `event_id`.
 */
object ReadMarks {
    /**
     * The newest message in a thread, from claude.ai's answer for that thread: the latest by
     * `created_at` of the root and its replies, wherever the answer lists them. Falls back to
     * [threadId] (the root) when the answer lists no message.
     */
    fun latestMessageId(body: String, threadId: String): String {
        val messages = try {
            messagesIn(JSONObject(body))
        } catch (e: JSONException) {
            emptyList()
        }
        return messages.maxByOrNull { it.second }?.first ?: threadId
    }

    /** The newest event's id, from a session's events read newest first. */
    fun latestEventId(body: String): String? = try {
        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
        (0 until data.length()).firstNotNullOfOrNull { data.optJSONObject(it)?.text("event_id") ?: data.optJSONObject(it)?.text("id") }
    } catch (e: JSONException) {
        null
    }

    fun threadBody(threadId: String, lastMessageId: String): String =
        JSONObject().put("thread_id", threadId).put("last_read_message_id", lastMessageId).toString()

    fun sessionBody(eventId: String): String = JSONObject().put("event_id", eventId).toString()

    /** Every object with a message id (cmsg_…) and a `created_at`, in the answer and the arrays and objects it holds. */
    private fun messagesIn(value: Any?, depth: Int = 0): List<Pair<String, String>> = when {
        depth > 3 -> emptyList()
        value is JSONObject -> {
            val id = value.text("id")?.takeIf { it.startsWith("cmsg_") }
            val created = value.text("created_at")
            val own = if (id != null && created != null) listOf(id to created) else emptyList()
            own + value.keys().asSequence().toList().flatMap { k ->
                val child = value.opt(k)
                if (child is JSONObject || child is JSONArray) messagesIn(child, depth + 1) else emptyList()
            }
        }
        value is JSONArray -> (0 until value.length()).flatMap { messagesIn(value.opt(it), depth + 1) }
        else -> emptyList()
    }

    private fun JSONObject.text(name: String): String? = optString(name).takeIf { has(name) && !isNull(name) && it.isNotBlank() }
}
