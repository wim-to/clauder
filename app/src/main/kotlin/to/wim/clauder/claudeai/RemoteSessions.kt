package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.DecisionOption
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskStatus
import to.wim.clauder.tasks.ThreadStatus

/**
 * One Code session as claude.ai's session list reports it: project threads and plain sessions
 * alike. [steps] and [stepsTitle] come from the session's own events (its latest progress
 * checklist), [todos] from its latest to-do list; both are empty until those were read.
 */
data class RemoteSession(
    val id: String,
    val title: String?,
    val status: String?,
    val bucket: String?,
    val worker: String?,
    val connection: String?,
    val statusLine: String?,
    val lastEventAt: String?,
    val steps: List<TaskItem> = emptyList(),
    val stepsTitle: String? = null,
    val todos: List<TaskItem> = emptyList(),
    /** The [lastEventAt] at which [steps] and [todos] were read; null when they never were. */
    val progressMark: String? = null,
    /** claude.ai's own flag: something in the session the person hasn't seen yet. */
    val unread: Boolean = false,
    /** Read from the events with the steps: the latest decision card's question, the start of
     * Claude's latest reply, the model, and until when a rate limit
     * holds the session (epoch millis), if the latest rate limit event refused it. */
    val question: String? = null,
    val reply: String? = null,
    val model: String? = null,
    val rateLimitUntil: Long? = null,
    /** The pull request the session works on (see [PrRef.key]): the one it watches, else the
     * latest one its replies link to. */
    val prRef: String? = null,
    /** The options of the latest decision card and the index Claude recommends, read with [question]. */
    val decisionOptions: List<DecisionOption> = emptyList(),
    val decisionRecommended: Int? = null,
    /** The sequence numbers of Claude's latest event, of its latest posted message and decision card, and of its latest
     * tool call without a result (while the session is blocked: what it asks a permission for). */
    val acted: Long? = null,
    val spoke: Long? = null,
    val carded: Long? = null,
    val pending: Long? = null,
) {
    /** This session with what was read from the events of [other] (an earlier read of the same session). */
    fun withProgressOf(other: RemoteSession?): RemoteSession =
        if (other == null) this else copy(
            steps = other.steps, stepsTitle = other.stepsTitle, todos = other.todos, progressMark = other.progressMark,
            question = other.question, reply = other.reply,
            model = other.model, rateLimitUntil = other.rateLimitUntil, prRef = other.prRef,
            decisionOptions = other.decisionOptions, decisionRecommended = other.decisionRecommended,
            acted = other.acted, spoke = other.spoke, carded = other.carded, pending = other.pending,
        )

    /**
     * This session with what [progress] read from its events, marked as read at [lastEventAt].
     * Only the newest events are read ([ClaudeAiSync.EVENTS_LIMIT]), so what they no longer hold
     * (a checklist from before a long run of tool calls, the question, the reply, the
     * pull request) stays as it was read earlier. The rate limit is the latest event's verdict.
     */
    fun withProgress(progress: RemoteSessions.Progress): RemoteSession {
        val checklist = progress.title != null || progress.steps.isNotEmpty()
        val asked = progress.question != null
        return copy(
            steps = if (checklist) progress.steps else steps,
            stepsTitle = if (checklist) progress.title else stepsTitle,
            todos = if (progress.todosSeen || progress.todos.isNotEmpty()) progress.todos else todos,
            progressMark = lastEventAt,
            question = if (asked) progress.question else question,
            reply = progress.reply ?: reply,
            model = progress.model ?: model,
            rateLimitUntil = progress.rateLimitUntil,
            prRef = progress.prRef ?: prRef,
            decisionOptions = if (asked) progress.decisionOptions else decisionOptions,
            decisionRecommended = if (asked) progress.decisionRecommended else decisionRecommended,
            acted = progress.acted ?: acted,
            spoke = progress.spoke ?: spoke,
            carded = progress.carded ?: carded,
            pending = progress.pending,
        )
    }

    /** Whether what the events say was read up to the latest one. */
    val eventsRead: Boolean get() = progressMark != null && progressMark == lastEventAt

    /** True while the latest rate limit event still holds the session at [nowMillis]. */
    fun rateLimited(nowMillis: Long): Boolean = (rateLimitUntil ?: 0) > nowMillis

    /**
     * claude.ai's status for a plain session (a project thread uses its thread's, see
     * [RemoteThread.apiStatus]), as the Claude app's session filter shows it: its `status_bucket`,
     * and an archived `status`. A session without a bucket is idle.
     */
    val apiStatus: ThreadStatus
        get() = when {
            status == ARCHIVED -> ThreadStatus.Archived
            bucket == BLOCKED -> ThreadStatus.NeedsInput
            bucket == REVIEW_READY -> ThreadStatus.ReadyForReview
            bucket == WORKING -> ThreadStatus.Working
            bucket == COMPLETED -> ThreadStatus.Completed
            bucket == FAILED -> ThreadStatus.Failed
            else -> ThreadStatus.Idle
        }

    /** The coarse state of [apiStatus]. */
    val state: SessionState get() = apiStatus.state

    companion object {
        /** claude.ai's values that [apiStatus] reads. */
        const val ARCHIVED = "archived"
        const val BLOCKED = "blocked"
        const val REVIEW_READY = "review_ready"
        const val WORKING = "working"
        const val COMPLETED = "completed"
        const val FAILED = "failed"
    }
}

/** Reads claude.ai's session list and each session's events. */
object RemoteSessions {
    const val CHECKLIST_TOOL = "mcp__hearthbot__update_progress_checklist"
    const val TODO_TOOL = "TodoWrite"
    const val DECISION_TOOL = "mcp__hearthbot__request_decision"
    const val REPLY_TOOL = "mcp__hearthbot__post_message"
    const val RATE_LIMIT_EVENT = "rate_limit_event"

    private const val MAX_ITEMS = 30
    private const val MAX_TEXT = 120

    /** A decision option's consequence is shown in full in the details. */
    private const val MAX_CONSEQUENCE = 300

    /** The sessions in a session list answer. */
    fun sessions(body: String): List<RemoteSession> = try {
        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
        (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { o ->
            RemoteSession(
                id = o.text("id") ?: return@mapNotNull null,
                title = o.text("title"),
                status = o.text("status"),
                bucket = o.text("status_bucket"),
                worker = o.text("worker_status"),
                connection = o.text("connection_status"),
                statusLine = o.text("status_line")?.let { clip(it) },
                lastEventAt = o.text("last_event_at") ?: o.text("updated_at"),
                unread = flag(o.opt("unread")),
            )
        }
    } catch (e: JSONException) {
        emptyList()
    }

    /**
     * What a session's events say: its latest checklist and to-dos, the question of its latest
     * decision card, the start of Claude's latest reply, the model, and
     * until when a rate limit holds it (epoch millis; null when the latest rate limit event let
     * it through).
     */
    data class Progress(
        val title: String?,
        val steps: List<TaskItem>,
        val todos: List<TaskItem>,
        val question: String? = null,
        val reply: String? = null,
        val model: String? = null,
        val rateLimitUntil: Long? = null,
        val prRef: String? = null,
        val decisionOptions: List<DecisionOption> = emptyList(),
        val decisionRecommended: Int? = null,
        /** True when the events held a to-do list, also an emptied one. */
        val todosSeen: Boolean = false,
        /** See [RemoteSession.acted]. */
        val acted: Long? = null,
        val spoke: Long? = null,
        val carded: Long? = null,
        val pending: Long? = null,
    )

    /**
     * What [body]'s events say (see [Progress]), in the order of their sequence numbers (whatever
     * order claude.ai lists them in). Only tool calls, model names and rate limit events are read.
     */
    fun progress(body: String): Progress {
        val events = try {
            val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
            (0 until data.length()).mapNotNull { data.optJSONObject(it) }
        } catch (e: JSONException) {
            emptyList()
        }
        var checklist: String? = null
        var todos: JSONArray? = null
        var question: String? = null
        var options: List<DecisionOption> = emptyList()
        var recommended: Int? = null
        var reply: String? = null
        var model: String? = null
        var rateLimitUntil: Long? = null
        var watched: PrRef? = null
        var linked: PrRef? = null
        var acted: Long? = null
        var spoke: Long? = null
        var carded: Long? = null
        val unanswered = mutableMapOf<String, Long>()
        val helpers = mutableMapOf<String, String>()
        var permission: Long? = null
        events.sortedBy { it.optLong("sequence_num", 0) }.forEach { event ->
            val payload = event.opt("payload")
            val number = event.optLong("sequence_num", 0).takeIf { it > 0 }
            val calls = toolCalls(payload)
            if (number != null && (calls.isNotEmpty() || byClaude(event, payload))) acted = number
            if (number != null && calls.any { (name, _) -> name == REPLY_TOOL }) spoke = number
            if (number != null && calls.any { (name, _) -> name == DECISION_TOOL }) carded = number
            if (number != null) idsOf(payload, "tool_use", "id").forEach { id ->
                unanswered.putIfAbsent(id, number)
                (payload as? JSONObject)?.text("parent_tool_use_id")?.let { helpers[id] = it }
            }
            if (number != null && isOf(event, payload, "control_request")) permission = number
            idsOf(payload, "tool_result", "tool_use_id").forEach { unanswered.remove(it) }
            calls.forEach { (name, input) ->
                when (name) {
                    CHECKLIST_TOOL -> input.text("text")?.let { checklist = it }
                    TODO_TOOL -> input.optJSONArray("todos")?.let { todos = it }
                    DECISION_TOOL -> input.text("question")?.let {
                        question = clip(it)
                        options = decisionOptions(input.optJSONArray("options"))
                        recommended = input.opt("recommended").let { r -> (r as? Number)?.toInt()?.takeIf { i -> i in options.indices } }
                    }
                    REPLY_TOOL -> {
                        reply = input.text("text")?.let { ProjectChat.text(it) }
                        PullRequests.inJson(input).lastOrNull()?.let { linked = it }
                    }
                    PullRequests.SUBSCRIBE_TOOL -> PullRequests.fromSubscribe(input)?.let { watched = it }
                }
            }
            modelIn(payload)?.let { model = it }
            if (event.optString("event_type") == RATE_LIMIT_EVENT || (payload as? JSONObject)?.optString("type") == RATE_LIMIT_EVENT) {
                rateLimitUntil = rateLimit(payload)
            }
        }
        val parsed = checklist?.let(::parseChecklist)
        return Progress(
            parsed?.first, parsed?.second.orEmpty(), todos?.let(::parseTodos).orEmpty(),
            question, reply, model, rateLimitUntil, (watched ?: linked)?.key,
            options, recommended, todosSeen = todos != null, acted = acted, spoke = spoke, carded = carded, pending = asking(unanswered, helpers, permission),
        )
    }

    /**
     * Which open tool call is being asked about. Of calls made together the first is asked first, so a next one makes
     * this higher, and one that ends meanwhile doesn't. A helper's call stays open around the calls of that helper
     * ([helpers]: call to the helper it belongs to), so it doesn't count while one of those is open. A later
     * [permission] request is more exact.
     */
    private fun asking(open: Map<String, Long>, helpers: Map<String, String>, permission: Long?): Long? {
        val around = open.keys.mapNotNull { helpers[it] }.toSet()
        val first = open.filterKeys { it !in around }.values.minOrNull() ?: return null
        return maxOf(first, permission ?: first)
    }

    /** The [key] of every object of [type] in an event's payload. */
    private fun idsOf(value: Any?, type: String, key: String, depth: Int = 0): List<String> = when {
        depth > 8 -> emptyList()
        value is JSONObject -> if (value.optString("type") == type) {
            listOfNotNull(value.text(key))
        } else {
            value.keys().asSequence().toList().flatMap { idsOf(value.opt(it), type, key, depth + 1) }
        }
        value is JSONArray -> (0 until value.length()).flatMap { idsOf(value.opt(it), type, key, depth + 1) }
        else -> emptyList()
    }

    /** Whether an event is something Claude said or asked permission for, not the person's or the server's. */
    private fun byClaude(event: JSONObject, payload: Any?): Boolean =
        isOf(event, payload, "assistant") || isOf(event, payload, "control_request")

    private fun isOf(event: JSONObject, payload: Any?, type: String): Boolean =
        event.optString("event_type") == type || (payload as? JSONObject)?.optString("type") == type

    /** True unless both questions are known and differ. They are cut to different lengths, so their starts are compared. */
    fun sameQuestion(threads: String?, sessions: String?): Boolean {
        val a = threads?.trim()?.trimEnd('…')?.take(SAME_QUESTION_CHARS)?.trim() ?: return true
        val b = sessions?.trim()?.trimEnd('…')?.take(SAME_QUESTION_CHARS)?.trim() ?: return true
        return a.startsWith(b, ignoreCase = true) || b.startsWith(a, ignoreCase = true)
    }

    private const val SAME_QUESTION_CHARS = 40

    /** A decision card's options: each one's `label` and `consequence`. Options without a label
     * are left out. */
    fun decisionOptions(array: JSONArray?): List<DecisionOption> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { o ->
            o.text("label")?.let { DecisionOption(clip(it), o.text("consequence")?.let { c -> clip(c, MAX_CONSEQUENCE) }) }
        }
    }

    /** The model a payload names ("claude-…" under a "model" key), searched a few levels deep. */
    private fun modelIn(value: Any?, depth: Int = 0): String? {
        if (depth > 4) return null
        return when (value) {
            is JSONObject -> value.text("model")?.takeIf { it.startsWith("claude-") }
                ?: value.keys().asSequence().toList().firstNotNullOfOrNull { modelIn(value.opt(it), depth + 1) }
            is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { modelIn(value.opt(it), depth + 1) }
            else -> null
        }
    }

    /**
     * A rate limit event's verdict: when the limit resets (epoch millis) if it refused the session
     * (status "rejected"), else null. Reads the first object with a status, a few levels deep.
     */
    fun rateLimit(value: Any?, depth: Int = 0): Long? {
        if (depth > 4) return null
        return when (value) {
            is JSONObject -> if (value.has("status") && value.opt("status") is String) {
                if (value.optString("status") == "rejected") resetMillis(value) else null
            } else {
                value.keys().asSequence().toList().firstNotNullOfOrNull { rateLimit(value.opt(it), depth + 1) }
            }
            is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { rateLimit(value.opt(it), depth + 1) }
            else -> null
        }
    }

    /** The reset time of a rate limit, in seconds or milliseconds since 1970 or as an ISO time. */
    private fun resetMillis(o: JSONObject): Long? {
        val raw = listOf("resetsAt", "resets_at", "resetAt", "reset_at").firstNotNullOfOrNull { k -> o.opt(k)?.takeIf { !o.isNull(k) } }
        return when (raw) {
            is Number -> raw.toLong().let { if (it < 100_000_000_000L) it * 1000 else it }
            is String -> raw.toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000 else it } ?: try {
                java.time.Instant.parse(raw).toEpochMilli()
            } catch (e: java.time.format.DateTimeParseException) {
                null
            }
            else -> null
        }
    }

    /** claude.ai's unread flag: a boolean, or a count. */
    private fun flag(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toInt() > 0
        else -> false
    }

    /** Every tool call (name and input) inside an event's payload, in order. */
    private fun toolCalls(value: Any?, depth: Int = 0): List<Pair<String, JSONObject>> {
        if (depth > 8) return emptyList()
        return when (value) {
            is JSONObject -> {
                val name = value.text("name")
                val input = value.optJSONObject("input")
                if (value.optString("type") == "tool_use" && name != null && input != null) {
                    listOf(name to input)
                } else {
                    value.keys().asSequence().toList().flatMap { toolCalls(value.opt(it), depth + 1) }
                }
            }
            is JSONArray -> (0 until value.length()).flatMap { toolCalls(value.opt(it), depth + 1) }
            else -> emptyList()
        }
    }

    /**
     * A progress checklist: a header, a blank line, then one step per line that starts with ✓
     * (done), ✱ (in progress) or ○ (not started).
     */
    fun parseChecklist(text: String): Pair<String?, List<TaskItem>> {
        val steps = mutableListOf<TaskItem>()
        var title: String? = null
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val status = when (line.first()) {
                '✓' -> TaskStatus.Completed
                '✱' -> TaskStatus.InProgress
                '○' -> TaskStatus.Pending
                else -> null
            }
            if (status != null) {
                val subject = clip(line.drop(1))
                if (subject.isNotEmpty() && steps.size < MAX_ITEMS) steps += TaskItem("plan:${steps.size + 1}", subject, status)
            } else if (title == null && steps.isEmpty()) {
                title = clip(line, 80)
            }
        }
        return title to steps
    }

    /** Claude Code's own to-do list (TodoWrite's todos). */
    fun parseTodos(todos: JSONArray): List<TaskItem> = (0 until minOf(todos.length(), MAX_ITEMS))
        .mapNotNull { todos.optJSONObject(it) }
        .mapIndexedNotNull { i, todo ->
            val subject = todo.text("content") ?: return@mapIndexedNotNull null
            val status = when (todo.optString("status")) {
                "completed" -> TaskStatus.Completed
                "in_progress" -> TaskStatus.InProgress
                "pending" -> TaskStatus.Pending
                else -> return@mapIndexedNotNull null
            }
            TaskItem("todo:${i + 1}", clip(subject), status)
        }

    fun toJson(s: RemoteSession): JSONObject = JSONObject()
        .put("id", s.id)
        .put("title", s.title ?: JSONObject.NULL)
        .put("status", s.status ?: JSONObject.NULL)
        .put("bucket", s.bucket ?: JSONObject.NULL)
        .put("worker", s.worker ?: JSONObject.NULL)
        .put("connection", s.connection ?: JSONObject.NULL)
        .put("statusLine", s.statusLine ?: JSONObject.NULL)
        .put("lastEventAt", s.lastEventAt ?: JSONObject.NULL)
        .put("stepsTitle", s.stepsTitle ?: JSONObject.NULL)
        .put("steps", items(s.steps))
        .put("todos", items(s.todos))
        .put("progressMark", s.progressMark ?: JSONObject.NULL)
        .put("unread", s.unread)
        .put("question", s.question ?: JSONObject.NULL)
        .put("reply", s.reply ?: JSONObject.NULL)
        .put("model", s.model ?: JSONObject.NULL)
        .put("rateLimitUntil", s.rateLimitUntil ?: JSONObject.NULL)
        .put("prRef", s.prRef ?: JSONObject.NULL)
        .put(
            "decisionOptions",
            JSONArray(s.decisionOptions.map { JSONObject().put("label", it.label).put("consequence", it.consequence ?: JSONObject.NULL) }),
        )
        .put("decisionRecommended", s.decisionRecommended ?: JSONObject.NULL)
        .put("acted", s.acted ?: JSONObject.NULL)
        .put("spoke", s.spoke ?: JSONObject.NULL)
        .put("carded", s.carded ?: JSONObject.NULL)
        .put("pending", s.pending ?: JSONObject.NULL)

    fun fromJson(o: JSONObject): RemoteSession? {
        val id = o.text("id") ?: return null
        return RemoteSession(
            id = id,
            title = o.text("title"),
            status = o.text("status"),
            bucket = o.text("bucket"),
            worker = o.text("worker"),
            connection = o.text("connection"),
            statusLine = o.text("statusLine"),
            lastEventAt = o.text("lastEventAt"),
            steps = items(o.optJSONArray("steps")),
            stepsTitle = o.text("stepsTitle"),
            todos = items(o.optJSONArray("todos")),
            progressMark = o.text("progressMark"),
            unread = o.optBoolean("unread"),
            question = o.text("question"),
            reply = o.text("reply"),
            model = o.text("model"),
            rateLimitUntil = if (o.isNull("rateLimitUntil")) null else o.optLong("rateLimitUntil").takeIf { it > 0 },
            prRef = o.text("prRef"),
            decisionOptions = decisionOptions(o.optJSONArray("decisionOptions")),
            decisionRecommended = if (o.isNull("decisionRecommended")) null else o.optInt("decisionRecommended"),
            acted = if (o.isNull("acted")) null else o.optLong("acted"),
            spoke = if (o.isNull("spoke")) null else o.optLong("spoke"),
            carded = if (o.isNull("carded")) null else o.optLong("carded"),
            pending = if (o.isNull("pending")) null else o.optLong("pending"),
        )
    }

    private fun items(list: List<TaskItem>) = JSONArray(
        list.map { JSONObject().put("id", it.id).put("subject", it.subject).put("status", it.status.name) },
    )

    private fun items(array: JSONArray?): List<TaskItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { o ->
            val status = TaskStatus.entries.firstOrNull { it.name == o.optString("status") } ?: return@mapNotNull null
            TaskItem(o.optString("id"), o.optString("subject"), status)
        }
    }

    private fun clip(text: String, max: Int = MAX_TEXT): String {
        val one = text.trim().split(Regex("\\s+")).joinToString(" ")
        return if (one.length <= max) one else one.take(max - 1).trimEnd() + "…"
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
