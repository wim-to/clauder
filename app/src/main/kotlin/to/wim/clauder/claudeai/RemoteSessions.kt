package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskStatus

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
) {
    /** This session with the steps and to-dos of [other] (an earlier read of the same session). */
    fun withProgressOf(other: RemoteSession?): RemoteSession =
        if (other == null) this else copy(steps = other.steps, stepsTitle = other.stepsTitle, todos = other.todos, progressMark = other.progressMark)

    /**
     * The state Clauder shows. claude.ai's buckets come first: blocked and review_ready wait for the
     * person (the Claude app lists both under Needs you), completed is done. Then the worker: idle
     * or a closed connection is idle, any other worker state means Claude is busy.
     */
    val state: SessionState
        get() = when {
            status == "archived" -> SessionState.Ended
            bucket in WAITING_BUCKETS -> SessionState.Waiting
            bucket == "completed" -> SessionState.Done
            bucket in WORKING_BUCKETS -> SessionState.Running
            worker == null || worker == "idle" || connection == "disconnected" -> SessionState.Idle
            else -> SessionState.Running
        }

    companion object {
        val WAITING_BUCKETS = setOf("blocked", "review_ready", "needs_input", "requires_action")
        val WORKING_BUCKETS = setOf("working", "running", "in_progress")
    }
}

/** Reads claude.ai's session list and each session's events. */
object RemoteSessions {
    const val CHECKLIST_TOOL = "mcp__hearthbot__update_progress_checklist"
    const val TODO_TOOL = "TodoWrite"
    private const val MAX_ITEMS = 30
    private const val MAX_TEXT = 120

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
            )
        }
    } catch (e: JSONException) {
        emptyList()
    }

    /** What a session's events say about its work: the latest checklist and the latest to-dos. */
    data class Progress(val title: String?, val steps: List<TaskItem>, val todos: List<TaskItem>)

    /**
     * The latest progress checklist and to-do list among [body]'s events, in the order of their
     * sequence numbers (whatever order claude.ai lists them in). Only the tool calls are read.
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
        events.sortedBy { it.optLong("sequence_num", 0) }.forEach { event ->
            toolCalls(event.opt("payload")).forEach { (name, input) ->
                when (name) {
                    CHECKLIST_TOOL -> input.text("text")?.let { checklist = it }
                    TODO_TOOL -> input.optJSONArray("todos")?.let { todos = it }
                }
            }
        }
        val parsed = checklist?.let(::parseChecklist)
        return Progress(parsed?.first, parsed?.second.orEmpty(), todos?.let(::parseTodos).orEmpty())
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
