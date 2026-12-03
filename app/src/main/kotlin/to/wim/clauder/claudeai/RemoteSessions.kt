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
     * Claude's latest reply, the page that reply attached, the model, and until when a rate limit
     * holds the session (epoch millis), if the latest rate limit event refused it. */
    val question: String? = null,
    val reply: String? = null,
    val link: String? = null,
    val linkTitle: String? = null,
    val model: String? = null,
    val rateLimitUntil: Long? = null,
    /** The pull request the session works on (see [PrRef.key]): the one it watches, else the
     * latest one its replies link to. */
    val prRef: String? = null,
    /** How many background tasks (a test run, a build, a subagent) the session's latest list of
     * them names, read from the events; null when the events read had no such list. */
    val backgroundTasks: Int? = null,
    /** The options of the latest decision card and the index Claude recommends, read with [question]. */
    val decisionOptions: List<DecisionOption> = emptyList(),
    val decisionRecommended: Int? = null,
) {
    /** This session with what was read from the events of [other] (an earlier read of the same session). */
    fun withProgressOf(other: RemoteSession?): RemoteSession =
        if (other == null) this else copy(
            steps = other.steps, stepsTitle = other.stepsTitle, todos = other.todos, progressMark = other.progressMark,
            question = other.question, reply = other.reply, link = other.link, linkTitle = other.linkTitle,
            model = other.model, rateLimitUntil = other.rateLimitUntil, prRef = other.prRef,
            backgroundTasks = other.backgroundTasks,
            decisionOptions = other.decisionOptions, decisionRecommended = other.decisionRecommended,
        )

    /** This session with what [progress] read from its events, marked as read at [lastEventAt]. */
    fun withProgress(progress: RemoteSessions.Progress): RemoteSession = copy(
        steps = progress.steps, stepsTitle = progress.title, todos = progress.todos, progressMark = lastEventAt,
        question = progress.question, reply = progress.reply, link = progress.link, linkTitle = progress.linkTitle,
        model = progress.model, rateLimitUntil = progress.rateLimitUntil, prRef = progress.prRef,
        backgroundTasks = progress.backgroundTasks,
        decisionOptions = progress.decisionOptions, decisionRecommended = progress.decisionRecommended,
    )

    /** True while the latest rate limit event still holds the session at [nowMillis]. */
    fun rateLimited(nowMillis: Long): Boolean = (rateLimitUntil ?: 0) > nowMillis

    /** Background tasks still run while the session is connected (see [backgroundTasks]). */
    val runsInBackground: Boolean get() = (backgroundTasks ?: 0) > 0 && connection != DISCONNECTED

    /**
     * claude.ai's status for a plain session (a project thread uses its thread's, see
     * [RemoteThreads.threadStatus]), from its own values. Archived and failed (status or bucket)
     * come first. A worker that requires action (a permission) waits for the person, as do the
     * blocked and review_ready buckets. A session whose background tasks still run (a test run,
     * say) is working, even though its turn ended and claude.ai calls it completed. Then the
     * completed and working buckets, a running worker, a paused session, and otherwise idle.
     */
    val apiStatus: ThreadStatus
        get() = when {
            status == "archived" -> ThreadStatus.Archived
            status == FAILED || bucket == FAILED -> ThreadStatus.Failed
            worker == REQUIRES_ACTION -> ThreadStatus.RequiresAction
            bucket == BLOCKED -> ThreadStatus.NeedsYou
            bucket == REVIEW_READY -> ThreadStatus.ReadyForReview
            runsInBackground -> ThreadStatus.Working
            bucket == "completed" -> ThreadStatus.Completed
            bucket == "working" -> ThreadStatus.Working
            worker == "running" && connection != DISCONNECTED -> ThreadStatus.Working
            status == "paused" -> ThreadStatus.Paused
            else -> ThreadStatus.Idle
        }

    /** The coarse state of [apiStatus]. */
    val state: SessionState get() = apiStatus.state

    companion object {
        /** claude.ai's values that [apiStatus] reads. */
        const val BLOCKED = "blocked"
        const val REVIEW_READY = "review_ready"
        const val FAILED = "failed"
        const val REQUIRES_ACTION = "requires_action"
        const val DISCONNECTED = "disconnected"
    }
}

/** Reads claude.ai's session list and each session's events. */
object RemoteSessions {
    const val CHECKLIST_TOOL = "mcp__hearthbot__update_progress_checklist"
    const val TODO_TOOL = "TodoWrite"
    const val DECISION_TOOL = "mcp__hearthbot__request_decision"
    const val REPLY_TOOL = "mcp__hearthbot__post_message"
    const val RATE_LIMIT_EVENT = "rate_limit_event"

    /** The system event Claude Code sends whenever its list of background tasks changes; its
     * `tasks` array holds the tasks still running. */
    const val BACKGROUND_TASKS_EVENT = "background_tasks_changed"
    private const val MAX_ITEMS = 30
    private const val MAX_TEXT = 120

    /** A decision option's consequence is shown in full on the details page. */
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
     * decision card, the start of Claude's latest reply and the page it attached, the model, and
     * until when a rate limit holds it (epoch millis; null when the latest rate limit event let
     * it through).
     */
    data class Progress(
        val title: String?,
        val steps: List<TaskItem>,
        val todos: List<TaskItem>,
        val question: String? = null,
        val reply: String? = null,
        val link: String? = null,
        val linkTitle: String? = null,
        val model: String? = null,
        val rateLimitUntil: Long? = null,
        val prRef: String? = null,
        val backgroundTasks: Int? = null,
        val decisionOptions: List<DecisionOption> = emptyList(),
        val decisionRecommended: Int? = null,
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
        var link: Pair<String, String?>? = null
        var model: String? = null
        var rateLimitUntil: Long? = null
        var watched: PrRef? = null
        var linked: PrRef? = null
        var backgroundTasks: Int? = null
        events.sortedBy { it.optLong("sequence_num", 0) }.forEach { event ->
            val payload = event.opt("payload")
            toolCalls(payload).forEach { (name, input) ->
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
                        link = outputLink(input.optJSONArray("attached_outputs"))
                        PullRequests.inJson(input).lastOrNull()?.let { linked = it }
                    }
                    PullRequests.SUBSCRIBE_TOOL -> PullRequests.fromSubscribe(input)?.let { watched = it }
                }
            }
            modelIn(payload)?.let { model = it }
            if (event.optString("event_type") == RATE_LIMIT_EVENT || (payload as? JSONObject)?.optString("type") == RATE_LIMIT_EVENT) {
                rateLimitUntil = rateLimit(payload)
            }
            backgroundTaskList(event)?.let { backgroundTasks = it.length() }
        }
        val parsed = checklist?.let(::parseChecklist)
        return Progress(
            parsed?.first, parsed?.second.orEmpty(), todos?.let(::parseTodos).orEmpty(),
            question, reply, link?.first, link?.second, model, rateLimitUntil, (watched ?: linked)?.key,
            backgroundTasks, options, recommended,
        )
    }

    /** A decision card's options: each one's `label` and `consequence`. Options without a label
     * are left out. */
    fun decisionOptions(array: JSONArray?): List<DecisionOption> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { o ->
            o.text("label")?.let { DecisionOption(clip(it), o.text("consequence")?.let { c -> clip(c, MAX_CONSEQUENCE) }) }
        }
    }

    /** The task list of a [BACKGROUND_TASKS_EVENT] (an object with that subtype and a `tasks`
     * array), searched a few levels deep in [value]; null for any other event. */
    fun backgroundTaskList(value: Any?, depth: Int = 0): JSONArray? {
        if (depth > 4) return null
        return when (value) {
            is JSONObject -> if (value.optString("subtype") == BACKGROUND_TASKS_EVENT) {
                value.optJSONArray("tasks")
            } else {
                value.keys().asSequence().toList().firstNotNullOfOrNull { backgroundTaskList(value.opt(it), depth + 1) }
            }
            is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { backgroundTaskList(value.opt(it), depth + 1) }
            else -> null
        }
    }

    /**
     * The first page in a reply's attached outputs that the phone can open: a link or a published
     * page (https only), with its title. Files in the project's folder can't be opened from here.
     */
    fun outputLink(outputs: JSONArray?): Pair<String, String?>? {
        if (outputs == null) return null
        return (0 until outputs.length()).mapNotNull { outputs.optJSONObject(it) }.firstNotNullOfOrNull { o ->
            val ref = o.text("ref")?.takeIf { it.startsWith("https://") } ?: return@firstNotNullOfOrNull null
            if (o.optString("kind") !in setOf("link", "frame")) return@firstNotNullOfOrNull null
            ref to o.text("title")?.let { clip(it, 60) }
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
     * (done), ✱ (in progress) or ○ (not started). The same rules as the Worker's parseChecklist.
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
        .put("link", s.link ?: JSONObject.NULL)
        .put("linkTitle", s.linkTitle ?: JSONObject.NULL)
        .put("model", s.model ?: JSONObject.NULL)
        .put("rateLimitUntil", s.rateLimitUntil ?: JSONObject.NULL)
        .put("prRef", s.prRef ?: JSONObject.NULL)
        .put("backgroundTasks", s.backgroundTasks ?: JSONObject.NULL)
        .put(
            "decisionOptions",
            JSONArray(s.decisionOptions.map { JSONObject().put("label", it.label).put("consequence", it.consequence ?: JSONObject.NULL) }),
        )
        .put("decisionRecommended", s.decisionRecommended ?: JSONObject.NULL)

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
            link = o.text("link")?.takeIf { it.startsWith("https://") },
            linkTitle = o.text("linkTitle"),
            model = o.text("model"),
            rateLimitUntil = if (o.isNull("rateLimitUntil")) null else o.optLong("rateLimitUntil").takeIf { it > 0 },
            prRef = o.text("prRef"),
            backgroundTasks = if (o.isNull("backgroundTasks")) null else o.optInt("backgroundTasks"),
            decisionOptions = decisionOptions(o.optJSONArray("decisionOptions")),
            decisionRecommended = if (o.isNull("decisionRecommended")) null else o.optInt("decisionRecommended"),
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
