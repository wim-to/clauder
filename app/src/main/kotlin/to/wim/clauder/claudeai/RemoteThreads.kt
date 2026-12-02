package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.Doing
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

/**
 * A claude.ai project (channel), as the projects call lists it. [chatMark] changes when a message
 * is added to the project chat (`last_timeline_seq`), [threadsMark] when anything in it changes
 * (`last_activity_at` and `last_message_seq`), and [hasUnread] says whether the account has unread
 * messages there.
 */
data class RemoteProject(
    val id: String,
    val name: String,
    val lastActivityAt: String?,
    val chatMark: String? = null,
    val threadsMark: String? = null,
    val hasUnread: Boolean = false,
    /** The project's own sessions (its project chat and overview), which are no thread. */
    val ownSessionIds: List<String> = emptyList(),
)

/**
 * One project thread as claude.ai reports it: what the Claude app's own thread list shows.
 * [sessionIds] are the sessions bound to it, the same ids the hooks send as a session's key.
 */
data class RemoteThread(
    val id: String,
    val project: RemoteProject,
    val title: String?,
    val status: String,
    val waitsOnPrompt: Boolean,
    val anyWorking: Boolean,
    val sessionIds: List<String>,
    val updatedAt: String?,
    /** claude.ai's own flag: a reply in the thread the person hasn't seen yet. */
    val hasUnread: Boolean = false,
    /** How many decision cards in the thread wait for an answer (null: claude.ai didn't say),
     * and the first one's question when claude.ai includes it. */
    val openDecisions: Int? = null,
    val decisionQuestion: String? = null,
) {
    /** The state Clauder shows for it. Null for statuses it doesn't know (a new one, say). */
    val state: SessionState?
        get() = when {
            status == "resolved" -> SessionState.Done
            status == "archived" || status == "failed" -> SessionState.Ended
            status == "needs_input" || waitsOnPrompt -> SessionState.Waiting
            status == "working" || anyWorking -> SessionState.Running
            status == "idle" -> SessionState.Idle
            else -> null
        }
}

/** Reads claude.ai's project and thread lists, and lays them over the hook sessions. */
object RemoteThreads {
    /** Keys of threads that only claude.ai knows (no hooks), so they can't clash with session keys. */
    const val KEY_PREFIX = TaskList.CLAUDE_AI_KEY_PREFIX

    /** Projects active in the last [maxAgeMillis] before [nowMillis], newest first. */
    fun projects(body: String, nowMillis: Long, maxAgeMillis: Long = PROJECT_MAX_AGE_MS): List<RemoteProject> = try {
        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
        (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            .filter { it.isNull("archived_at") }
            .mapNotNull { o ->
                val id = o.text("id") ?: return@mapNotNull null
                val activity = o.text("last_activity_at")
                RemoteProject(
                    id = id,
                    name = o.text("name") ?: id,
                    lastActivityAt = activity,
                    chatMark = o.text("last_timeline_seq"),
                    threadsMark = listOfNotNull(activity, o.text("last_message_seq")).joinToString("/").ifEmpty { null },
                    hasUnread = o.optBoolean("has_unread", false),
                    ownSessionIds = listOfNotNull(o.text("channel_session_id"), o.text("overview_session_id")),
                )
            }
            .filter { p -> p.lastActivityAt?.let(::millis)?.let { nowMillis - it <= maxAgeMillis } ?: true }
    } catch (e: JSONException) {
        emptyList()
    }

    /** The thread roots in a project's thread list, every status section together. */
    fun threads(body: String, project: RemoteProject): List<RemoteThread> = try {
        val sections = JSONObject(body).optJSONArray("sections") ?: JSONArray()
        (0 until sections.length()).mapNotNull { sections.optJSONObject(it) }.flatMap { section ->
            val data = section.optJSONArray("data") ?: JSONArray()
            (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { root ->
                thread(root, project, section.text("status"))
            }
        }
    } catch (e: JSONException) {
        emptyList()
    }

    private fun thread(root: JSONObject, project: RemoteProject, sectionStatus: String?): RemoteThread? {
        val id = root.text("id") ?: return null
        val bound = root.optJSONArray("bound_sessions") ?: JSONArray()
        val sessions = (0 until bound.length()).mapNotNull { bound.optJSONObject(it) }
        return RemoteThread(
            id = id,
            project = project,
            title = sessions.firstNotNullOfOrNull { it.text("title") } ?: root.text("thread_preview"),
            status = root.text("thread_status") ?: sectionStatus ?: "",
            waitsOnPrompt = root.optBoolean("thread_waits_on_live_prompt", false),
            anyWorking = root.optBoolean("thread_any_session_working", false),
            sessionIds = sessions.mapNotNull { it.text("id") },
            updatedAt = root.text("last_reply_at") ?: root.text("created_at"),
            hasUnread = root.optBoolean("has_unread", false),
            openDecisions = openDecisions(root.opt("open_decisions")),
            decisionQuestion = decisionQuestion(root.opt("open_decisions")),
        )
    }

    /** The number of open decisions: the length of claude.ai's list, or its count. */
    fun openDecisions(value: Any?): Int? = when (value) {
        is JSONArray -> value.length()
        is Number -> value.toInt()
        else -> null
    }

    /** The question of the first open decision, when the list carries it. */
    fun decisionQuestion(value: Any?): String? {
        val first = (value as? JSONArray)?.optJSONObject(0) ?: return null
        val decision = first.optJSONObject("decision") ?: first
        return decision.text("question")?.let { ProjectChat.text(it) }
    }

    /**
     * What a row shows from its session's events and claude.ai's flags. While waiting: the open
     * decision's question, else the start of Claude's latest reply. The summary is claude.ai's
     * status line, else that reply. A rate limit that still holds shows as what Claude is doing.
     */
    private fun TaskList.withDetails(session: RemoteSession?, thread: RemoteThread?, nowMillis: Long): TaskList {
        val decisionOpen = (thread?.openDecisions ?: 0) > 0
        val need = if (decisionOpen) thread?.decisionQuestion ?: session?.question ?: session?.reply else session?.reply
        return copy(
            need = need,
            summary = session?.statusLine ?: session?.reply,
            link = session?.link,
            linkTitle = session?.linkTitle,
            model = session?.model,
            doing = session?.takeIf { it.rateLimited(nowMillis) }?.rateLimitUntil?.let { Doing.rateLimited(it) },
            unread = (session?.unread ?: false) || (thread?.hasUnread ?: false),
        )
    }

    /**
     * [lists] with claude.ai's view laid over them, as fetched at [fetchedAtMillis]:
     * - A hook session bound to a thread takes the thread's Done or Ended (a thread resolved or
     *   archived by hand sends no hook), unless a hook reported after the fetch. The hooks know
     *   more about the rest (CI waits, questions), so a working or waiting thread keeps the hook's
     *   state; only a hook session that can't tell (Idle) takes claude.ai's.
     * - When several hook sessions are bound to one thread, only the newest is kept, so a thread
     *   never shows twice.
     * - A thread no hook session knows is added when it waits for the person or is working, so
     *   threads without hooks show up too. It has no steps.
     */
    fun overlay(
        lists: List<TaskList>,
        threads: List<RemoteThread>,
        fetchedAtMillis: Long,
        sessions: List<RemoteSession> = emptyList(),
        projects: List<RemoteProject> = emptyList(),
        dismissed: Map<String, String> = emptyMap(),
    ): List<TaskList> {
        if (threads.isEmpty() && sessions.isEmpty()) return lists
        val sessionById = sessions.associateBy { id(it.id) }
        val bySession = threads.flatMap { t -> t.sessionIds.map { id(it) to t } }.toMap()
        // The newest hook session of each thread; older ones bound to the same thread are dropped.
        val newest = lists.filter { bySession[id(it.key)] != null }
            .groupBy { bySession.getValue(id(it.key)).id }
            .mapValues { (_, sessions) -> sessions.maxBy { millis(it.updatedAt) ?: 0 }.key }
        val matched = newest.keys
        val updated = lists.mapNotNull { list ->
            val thread = bySession[id(list.key)] ?: return@mapNotNull list
            if (newest[thread.id] != list.key) return@mapNotNull null
            val state = thread.state ?: return@mapNotNull list.withProject(thread)
            val hookNewer = (millis(list.updatedAt) ?: 0) > fetchedAtMillis
            val takes = state == SessionState.Done || state == SessionState.Ended || list.state == SessionState.Idle
            if (hookNewer || !takes || state == list.state) list.withProject(thread) else list.withProject(thread).copy(state = state)
        }
        val added = threads
            .filter { it.id !in matched }
            .filter { it.state == SessionState.Waiting || it.state == SessionState.Running }
            .map { t ->
                val session = t.sessionIds.firstNotNullOfOrNull { sessionById[id(it)] }
                TaskList(
                    key = KEY_PREFIX + t.id,
                    title = session?.stepsTitle ?: t.title ?: t.project.name,
                    url = t.sessionIds.firstOrNull()?.let { "https://claude.ai/code/$it" },
                    state = t.state ?: SessionState.Idle,
                    seq = 0,
                    updatedAt = t.updatedAt ?: java.time.Instant.ofEpochMilli(fetchedAtMillis).toString(),
                    tasks = session?.todos.orEmpty(),
                    steps = session?.steps.orEmpty(),
                    project = t.project.name,
                    projectId = t.project.id,
                ).withDetails(session, t, fetchedAtMillis)
            }
        // Plain Code sessions: not bound to a project thread, not a project's own chat, not hooked.
        val taken = (threads.flatMap { it.sessionIds } + projects.flatMap { it.ownSessionIds } + lists.map { it.key })
            .map { id(it) }.toSet()
        val plain = sessions
            .filter { id(it.id) !in taken }
            .filter { dismissed[id(it.id)] == null || dismissed[id(it.id)] != (it.lastEventAt ?: "") }
            .filter { it.state == SessionState.Waiting || it.state == SessionState.Running }
            .map { s ->
                TaskList(
                    key = KEY_PREFIX + SESSION_KEY_PART + s.id,
                    title = s.stepsTitle ?: s.title ?: s.id,
                    url = "https://claude.ai/code/${s.id}",
                    state = s.state,
                    seq = 0,
                    updatedAt = s.lastEventAt ?: java.time.Instant.ofEpochMilli(fetchedAtMillis).toString(),
                    tasks = s.todos,
                    steps = s.steps,
                ).withDetails(s, null, fetchedAtMillis)
            }
        return (updated + added + plain).sortedByDescending { millis(it.updatedAt) ?: 0 }
    }

    /** Marks a row key that holds a plain session's id instead of a thread's. */
    const val SESSION_KEY_PART = "session:"

    /** [lists] with [snapshot] laid over them, or [lists] alone without one. */
    fun overlay(lists: List<TaskList>, snapshot: RemoteSnapshot?): List<TaskList> =
        snapshot?.let { overlay(lists, it.threads, it.fetchedAtMillis, it.sessions, it.projects, it.dismissed) } ?: lists

    /** What a new read changed for the notifications: each shown session that changed (with
     * the copy shown before, if any), and the keys no longer shown at all. */
    data class Changes(val shown: List<Pair<TaskList?, TaskList>>, val gone: List<String>)

    fun changes(before: List<TaskList>, after: List<TaskList>): Changes {
        val old = before.associateBy { it.key }
        val shown = after.mapNotNull { list ->
            val previous = old[list.key]
            if (previous == list) null else previous to list
        }
        val now = after.map { it.key }.toSet()
        return Changes(shown, before.map { it.key }.filter { it !in now })
    }

    /** The snapshot as JSON, so it lasts between app starts (see [snapshotFromJson]). */
    fun snapshotToJson(snapshot: RemoteSnapshot): String = JSONObject()
        .put("fetchedAt", snapshot.fetchedAtMillis)
        .put("organization", snapshot.organization)
        .put("projects", JSONArray(snapshot.projects.map { projectJson(it) }))
        .put("sessions", JSONArray(snapshot.sessions.map { RemoteSessions.toJson(it) }))
        .put("dismissed", JSONObject(snapshot.dismissed))
        .put(
            "threads",
            JSONArray(
                snapshot.threads.map { t ->
                    JSONObject()
                        .put("id", t.id)
                        .put("project", t.project.id)
                        .put("title", t.title ?: JSONObject.NULL)
                        .put("status", t.status)
                        .put("waits", t.waitsOnPrompt)
                        .put("working", t.anyWorking)
                        .put("sessions", JSONArray(t.sessionIds))
                        .put("updatedAt", t.updatedAt ?: JSONObject.NULL)
                        .put("unread", t.hasUnread)
                        .put("openDecisions", t.openDecisions ?: JSONObject.NULL)
                        .put("decisionQuestion", t.decisionQuestion ?: JSONObject.NULL)
                },
            ),
        )
        .toString()

    fun snapshotFromJson(text: String): RemoteSnapshot? = try {
        val o = JSONObject(text)
        val projectsArray = o.optJSONArray("projects") ?: JSONArray()
        val projects = (0 until projectsArray.length()).mapNotNull { projectsArray.optJSONObject(it) }.mapNotNull { p ->
            val id = p.text("id") ?: return@mapNotNull null
            val own = p.optJSONArray("own") ?: JSONArray()
            RemoteProject(
                id, p.text("name") ?: id, p.text("lastActivityAt"), p.text("chatMark"), p.text("threadsMark"), p.optBoolean("hasUnread"),
                (0 until own.length()).map { own.optString(it) }.filter { it.isNotBlank() },
            )
        }
        val byId = projects.associateBy { it.id }
        val threadsArray = o.optJSONArray("threads") ?: JSONArray()
        val threads = (0 until threadsArray.length()).mapNotNull { threadsArray.optJSONObject(it) }.mapNotNull { t ->
            val project = byId[t.text("project")] ?: return@mapNotNull null
            val sessions = t.optJSONArray("sessions") ?: JSONArray()
            RemoteThread(
                id = t.text("id") ?: return@mapNotNull null,
                project = project,
                title = t.text("title"),
                status = t.optString("status"),
                waitsOnPrompt = t.optBoolean("waits"),
                anyWorking = t.optBoolean("working"),
                sessionIds = (0 until sessions.length()).map { sessions.optString(it) }.filter { it.isNotBlank() },
                updatedAt = t.text("updatedAt"),
                hasUnread = t.optBoolean("unread"),
                openDecisions = if (t.isNull("openDecisions")) null else t.optInt("openDecisions"),
                decisionQuestion = t.text("decisionQuestion"),
            )
        }
        val sessionsArray = o.optJSONArray("sessions") ?: JSONArray()
        val sessions = (0 until sessionsArray.length()).mapNotNull { sessionsArray.optJSONObject(it) }.mapNotNull { RemoteSessions.fromJson(it) }
        val dismissedObject = o.optJSONObject("dismissed") ?: JSONObject()
        val dismissed = dismissedObject.keys().asSequence().associateWith { dismissedObject.optString(it) }
        RemoteSnapshot(threads, o.getLong("fetchedAt"), o.optString("organization"), projects, sessions, dismissed)
    } catch (e: JSONException) {
        null
    }

    private fun projectJson(p: RemoteProject): JSONObject = JSONObject()
        .put("id", p.id)
        .put("name", p.name)
        .put("lastActivityAt", p.lastActivityAt ?: JSONObject.NULL)
        .put("chatMark", p.chatMark ?: JSONObject.NULL)
        .put("threadsMark", p.threadsMark ?: JSONObject.NULL)
        .put("hasUnread", p.hasUnread)
        .put("own", JSONArray(p.ownSessionIds))

    /**
     * The claude.ai thread behind the row [key], from [snapshot]: the thread itself for a row only
     * claude.ai knows, else the thread a hook session with that key is bound to. Null when claude.ai
     * didn't list it.
     */
    fun threadFor(snapshot: RemoteSnapshot?, key: String): RemoteThread? {
        val threads = snapshot?.threads ?: return null
        val session = sessionIdOf(key)
        if (session == null && key.startsWith(KEY_PREFIX)) return threads.firstOrNull { it.id == key.removePrefix(KEY_PREFIX) }
        val wanted = id(session ?: key)
        return threads.firstOrNull { t -> t.sessionIds.any { id(it) == wanted } }
    }

    /** The session id in a plain session's row key (claudeai:session:<id>), else null. */
    fun sessionIdOf(key: String): String? =
        key.takeIf { it.startsWith(KEY_PREFIX + SESSION_KEY_PART) }?.removePrefix(KEY_PREFIX + SESSION_KEY_PART)

    fun sameSession(a: String, b: String): Boolean = id(a) == id(b)

    /**
     * The project and thread a session belongs to, from claude.ai's answer for that one session
     * (`hearth_binding`, or `created_for_hearth_channel_id` for the project). Recognised by the
     * id kinds claude.ai uses: chan_… for a project, cmsg_… for a thread. Null for a plain session.
     */
    fun bindingOf(body: String): Pair<String, String>? = try {
        val root = JSONObject(body)
        val session = root.optJSONObject("response_shape") ?: root
        val binding = session.opt("hearth_binding")
        val channel = idsIn(binding).firstOrNull { it.startsWith(CHANNEL_ID_PREFIX) }
            ?: session.text("created_for_hearth_channel_id")
        val thread = idsIn(binding).firstOrNull { it.startsWith(THREAD_ID_PREFIX) }
        if (channel != null && thread != null) channel to thread else null
    } catch (e: JSONException) {
        null
    }

    private fun idsIn(value: Any?, depth: Int = 0): List<String> = when {
        depth > 4 -> emptyList()
        value is JSONObject -> value.keys().asSequence().toList().flatMap { idsIn(value.opt(it), depth + 1) }
        value is JSONArray -> (0 until value.length()).flatMap { idsIn(value.opt(it), depth + 1) }
        value is String -> listOf(value)
        else -> emptyList()
    }

    private const val CHANNEL_ID_PREFIX = "chan_"
    private const val THREAD_ID_PREFIX = "cmsg_"

    /** [snapshot] with [sessionIds] set aside at their current last event (see [RemoteSnapshot.dismissed]). */
    fun dismiss(snapshot: RemoteSnapshot, sessionIds: List<String>): RemoteSnapshot {
        val marks = sessionIds.map { id(it) }.associateWith { sid ->
            snapshot.sessions.firstOrNull { id(it.id) == sid }?.lastEventAt.orEmpty()
        }
        return snapshot.copy(dismissed = snapshot.dismissed + marks)
    }

    /** The set-aside sessions still listed with no newer event; the others are forgotten. */
    fun stillDismissed(dismissed: Map<String, String>, sessions: List<RemoteSession>): Map<String, String> =
        dismissed.filter { (sid, mark) -> sessions.any { id(it.id) == sid && (it.lastEventAt ?: "") == mark } }

    /** The body that resolves a thread on claude.ai (see [ClaudeAi.Paths.thread]). */
    const val RESOLVE_BODY = "{\"resolved\":true}"

    /** [snapshot] with [threadId] resolved, so the row shows Done before the next read confirms it. */
    fun resolved(snapshot: RemoteSnapshot, threadId: String): RemoteSnapshot = snapshot.copy(
        threads = snapshot.threads.map {
            if (it.id == threadId) it.copy(status = "resolved", waitsOnPrompt = false, anyWorking = false) else it
        },
    )

    /** True for a row only claude.ai knows about. */
    fun isRemoteOnly(list: TaskList): Boolean = list.key.startsWith(KEY_PREFIX)

    private fun TaskList.withProject(thread: RemoteThread): TaskList =
        if (project != null) this else copy(project = thread.project.name, projectId = projectId ?: thread.project.id)

    /** Session ids can carry a kind prefix (session_…, cse_…) for the same session. */
    private fun id(sessionId: String): String = sessionId.substringAfter('_')

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun millis(text: String?): Long? = try {
        text?.let { java.time.Instant.parse(it).toEpochMilli() }
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }

    const val PROJECT_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
}
