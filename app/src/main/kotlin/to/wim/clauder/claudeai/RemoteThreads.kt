package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.Decision
import to.wim.clauder.tasks.Doing
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.ThreadStatus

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
    /** The icon and colour the person picked for the project in claude.ai (its `icon` and
     * `color`), as claude.ai names them; see [to.wim.clauder.tasks.ProjectLook]. */
    val icon: String? = null,
    val color: String? = null,
)

/**
 * One project thread as claude.ai reports it: what the Claude app's own thread list shows.
 * [sessionIds] are the sessions bound to it.
 */
data class RemoteThread(
    val id: String,
    val project: RemoteProject,
    val title: String?,
    val status: String,
    val sessionIds: List<String>,
    val updatedAt: String?,
    /** claude.ai's own flag: a reply in the thread the person hasn't seen yet. */
    val hasUnread: Boolean = false,
    /** How many decision cards in the thread wait for an answer (null: claude.ai didn't say),
     * and the first one's question when claude.ai includes it. */
    val openDecisions: Int? = null,
    val decisionQuestion: String? = null,
    /** What [updatedAt] was when the thread's outputs were last read for its pull request. */
    val outputsMark: String? = null,
    /** The pull request the thread works on (see [PrRef.key]), from its outputs or the project's
     * pull request list. */
    val prKey: String? = null,
    /** The `status_bucket` of each bound session, as the thread root lists them. */
    val buckets: List<String> = emptyList(),
) {
    /**
     * claude.ai's status for it, as the Claude app's thread chip shows it (see [ThreadStatus]):
     * `thread_status`, plus the `status_bucket` of its bound sessions for what the thread status
     * has no value for (blocked, review_ready). Resolved and archived come first, because claude.ai
     * can leave a bucket standing after that. Null for a thread status Clauder doesn't know (a new
     * one, say).
     */
    val apiStatus: ThreadStatus?
        get() = when {
            status == "resolved" -> ThreadStatus.Resolved
            status == "archived" -> ThreadStatus.Archived
            status == FAILED_BUCKET -> ThreadStatus.Failed
            status == "needs_input" || BLOCKED_BUCKET in buckets -> ThreadStatus.NeedsYou
            // One session that failed doesn't stop the thread while another one works.
            FAILED_BUCKET in buckets && WORKING_BUCKET !in buckets -> ThreadStatus.Failed
            status == "working" || WORKING_BUCKET in buckets -> ThreadStatus.Working
            REVIEW_BUCKET in buckets -> ThreadStatus.ReadyForReview
            status == "idle" -> ThreadStatus.Idle
            else -> null
        }

    /** The coarse state of [apiStatus]. */
    val state: SessionState? get() = apiStatus?.state

    companion object {
        const val FAILED_BUCKET = "failed"
        const val BLOCKED_BUCKET = "blocked"
        const val WORKING_BUCKET = "working"
        const val REVIEW_BUCKET = "review_ready"
    }
}

/** Reads claude.ai's project and thread lists, and turns them into rows for the list. */
object RemoteThreads {
    /** The start of every row key that comes from claude.ai. */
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
                    icon = o.text("icon"),
                    color = o.text("color"),
                )
            }
            .filter { p -> p.lastActivityAt?.let(::millis)?.let { nowMillis - it <= maxAgeMillis } ?: true }
            // claude.ai's own order isn't promised, and only the first ones are read.
            .sortedByDescending { p -> p.lastActivityAt?.let(::millis) ?: 0L }
    } catch (e: JSONException) {
        emptyList()
    }

    /** The project chat and overview sessions of every project in the list, also of the ones
     * [projects] leaves out: they are no plain Code sessions. */
    fun ownSessionIds(body: String): List<String> = try {
        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
        (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            .flatMap { listOfNotNull(it.text("channel_session_id"), it.text("overview_session_id")) }
    } catch (e: JSONException) {
        emptyList()
    }

    /** [sessions] without the ones in [ids], whatever kind prefix either has. */
    fun without(sessions: List<RemoteSession>, ids: List<String>): List<RemoteSession> {
        val left = ids.map { id(it) }.toSet()
        return sessions.filter { id(it.id) !in left }
    }

    /** [RemoteSnapshot.left] for a read that listed [projects], after [previous]. */
    fun left(previous: RemoteSnapshot?, projects: List<RemoteProject>): Map<String, String> {
        val listed = projects.map { it.id }.toSet()
        val bound = previous?.threads.orEmpty().flatMap { t -> t.sessionIds.map { id(it) to t.project.id } }
        return (previous?.left.orEmpty() + bound).filterValues { it !in listed }
    }

    /** The [RemoteSnapshot.readAt] mark of a session that was asked which project it belongs to: this plus its id. */
    const val LOOKED_MARK = "looked:"

    /** [sessions] that would show as plain ones and weren't asked yet which project they belong to ([readAt] has no
     * [LOOKED_MARK] for them): those that wait or work first. */
    fun unlooked(sessions: List<RemoteSession>, threads: List<RemoteThread>, projects: List<RemoteProject>, readAt: Map<String, Long>): List<RemoteSession> {
        val known = threads.flatMap { it.sessionIds } + projects.flatMap { it.ownSessionIds }
        return without(sessions, known)
            .filter { it.state != SessionState.Done && it.state != SessionState.Ended && readAt[LOOKED_MARK + it.id] == null }
            .sortedBy { it.state != SessionState.Waiting && it.state != SessionState.Running }
    }

    /** Whether claude.ai's list of projects or sessions holds any. */
    fun hasItems(body: String): Boolean = try {
        (JSONObject(body).optJSONArray("data")?.length() ?: 0) > 0
    } catch (e: JSONException) {
        false
    }

    /** Whether a session of one of [threads] changed status, came or went between two session lists:
     * the thread's own status then changed too, which moves no mark of its project. */
    fun sessionsMoved(threads: List<RemoteThread>, before: List<RemoteSession>, now: List<RemoteSession>): Boolean {
        val was = before.associate { id(it.id) to it.apiStatus }
        val current = now.associate { id(it.id) to it.apiStatus }
        return threads.flatMap { it.sessionIds }.map { id(it) }.any { was[it] != current[it] }
    }

    /**
     * The thread roots in a project's timeline (`thread_roots_only`, a flat `data` list). The
     * older thread list, grouped in status `sections`, reads the same. A timeline entry without a
     * `thread_status` is a plain project chat message, no thread.
     */
    fun threads(body: String, project: RemoteProject): List<RemoteThread> = try {
        val root = JSONObject(body)
        val sections = root.optJSONArray("sections")
        if (sections != null) {
            (0 until sections.length()).mapNotNull { sections.optJSONObject(it) }.flatMap { section ->
                val data = section.optJSONArray("data") ?: JSONArray()
                (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { thread(it, project, section.text("status")) }
            }
        } else {
            val data = root.optJSONArray("data") ?: JSONArray()
            (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                .filter { it.text("thread_status") != null }
                .mapNotNull { thread(it, project, null) }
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
            sessionIds = sessions.mapNotNull { it.text("id") },
            updatedAt = root.text("last_reply_at") ?: root.text("created_at"),
            hasUnread = root.optBoolean("has_unread", false),
            openDecisions = openDecisions(root.opt("open_decisions")),
            decisionQuestion = decisionQuestion(root.opt("open_decisions")),
            buckets = sessions.mapNotNull { it.text("status_bucket") },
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
    private fun TaskList.withDetails(
        session: RemoteSession?,
        thread: RemoteThread?,
        nowMillis: Long,
        pullRequests: Map<String, PullRequest>,
    ): TaskList {
        val decisionOpen = (thread?.openDecisions ?: 0) > 0
        val need = if (decisionOpen) thread?.decisionQuestion ?: session?.question ?: session?.reply else session?.reply
        // The session's options belong to the question it read; an older card's never go under a newer question.
        val sameCard = RemoteSessions.sameQuestion(thread?.decisionQuestion, session?.question)
        val options = if (decisionOpen && sameCard) session?.decisionOptions.orEmpty() else emptyList()
        return copy(
            need = need,
            decision = need?.takeIf { options.isNotEmpty() }?.let { Decision(it, options, session?.decisionRecommended) },
            projectIcon = thread?.project?.icon,
            projectColor = thread?.project?.color,
            summary = session?.statusLine ?: session?.reply,
            model = session?.model,
            pr = (thread?.prKey ?: session?.prRef)?.let { pullRequests[it] },
            doing = session?.takeIf { it.rateLimited(nowMillis) }?.rateLimitUntil?.let { Doing.rateLimited(it) },
            unread = thread?.hasUnread ?: session?.unread ?: false,
        )
    }

    /**
     * The rows claude.ai's view gives, as fetched at [fetchedAtMillis]: each project thread that
     * waits for the person or is working, and each plain Code session (not bound to a project
     * thread, not a project's own chat) that does, unless it was set aside on the phone
     * ([dismissed]) and has no newer event since. With [includeInactive] (the app's list) also
     * every idle, landing, resolved or completed one; archived ones never. Newest first.
     * Notifications and widgets leave the inactive ones out.
     */
    fun rows(
        threads: List<RemoteThread>,
        fetchedAtMillis: Long,
        sessions: List<RemoteSession> = emptyList(),
        projects: List<RemoteProject> = emptyList(),
        dismissed: Map<String, String> = emptyMap(),
        pullRequests: Map<String, PullRequest> = emptyMap(),
        includeInactive: Boolean = false,
    ): List<TaskList> {
        val sessionById = sessions.associateBy { id(it.id) }
        val added = threads
            .map { t -> t to t.sessionIds.mapNotNull { sessionById[id(it)] } }
            .map { (t, bound) -> Triple(t, bound, landing(threadStatus(t), pullRequests[t.prKey ?: bound.firstOrNull()?.prRef])) }
            .filter { (_, _, status) -> shows(status ?: ThreadStatus.Idle, includeInactive) }
            .map { (t, bound, status) ->
                val session = bound.firstOrNull()
                TaskList(
                    key = KEY_PREFIX + t.id,
                    title = session?.stepsTitle ?: t.title ?: t.project.name,
                    url = t.sessionIds.firstOrNull()?.let { sessionUrl(it) },
                    state = (status ?: ThreadStatus.Idle).state,
                    status = status ?: ThreadStatus.Idle,
                    seq = 0,
                    updatedAt = t.updatedAt ?: java.time.Instant.ofEpochMilli(fetchedAtMillis).toString(),
                    tasks = session?.todos.orEmpty(),
                    steps = session?.steps.orEmpty(),
                    project = t.project.name,
                    projectId = t.project.id,
                    asked = askedBy(status, t, bound, fetchedAtMillis),
                ).withDetails(session, t, fetchedAtMillis, pullRequests)
            }
        // Plain Code sessions: not bound to a project thread, not a project's own chat.
        val taken = (threads.flatMap { it.sessionIds } + projects.flatMap { it.ownSessionIds }).map { id(it) }.toSet()
        val plain = sessions
            .filter { id(it.id) !in taken }
            .filter { dismissed[id(it.id)] == null || dismissed[id(it.id)] != (it.lastEventAt ?: "") }
            .map { s -> s to (landing(s.apiStatus, pullRequests[s.prRef]) ?: ThreadStatus.Idle) }
            .filter { (_, status) -> shows(status, includeInactive) }
            .map { (s, status) ->
                TaskList(
                    key = KEY_PREFIX + SESSION_KEY_PART + s.id,
                    title = s.stepsTitle ?: s.title ?: s.id,
                    url = sessionUrl(s.id),
                    state = status.state,
                    status = status,
                    seq = 0,
                    updatedAt = s.lastEventAt ?: java.time.Instant.ofEpochMilli(fetchedAtMillis).toString(),
                    tasks = s.todos,
                    steps = s.steps,
                    asked = when (status) {
                        ThreadStatus.NeedsInput -> s.pending ?: s.acted
                        ThreadStatus.Failed -> s.acted
                        else -> null
                    }.takeIf { s.eventsRead },
                ).withDetails(s, null, fetchedAtMillis, pullRequests)
            }
        // claude.ai listing a thread twice must not give two rows with one key: lists crash on that.
        return (added + plain).distinctBy { it.key }.sortedByDescending { millis(it.updatedAt) ?: 0 }
    }

    /**
     * [TaskList.asked] of a project thread: its latest decision card while one is open, the permission a session
     * waits for, or else the last message Claude posted. Not just any act, as a waiting thread also wakes up for other
     * things. Each session counts its own events, so theirs are added up: any of them asking again makes it higher.
     * Null while the events that tell it weren't read yet; those of an ended or old session never are.
     */
    private fun askedBy(status: ThreadStatus?, thread: RemoteThread, bound: List<RemoteSession>, nowMillis: Long): Long? {
        if (bound.any { !it.eventsRead && ClaudeAiSync.readsEvents(it, nowMillis) }) return null
        val card = (thread.openDecisions ?: 0) > 0
        return bound.mapNotNull { s ->
            val pending = s.pending.takeIf { s.apiStatus == ThreadStatus.NeedsInput }
            when {
                status == ThreadStatus.Failed -> s.acted.takeIf { s.apiStatus == ThreadStatus.Failed }
                status != ThreadStatus.NeedsYou -> null
                card -> listOfNotNull(s.carded, pending).maxOrNull()
                else -> pending ?: s.spoke
            }
        }.takeIf { it.isNotEmpty() }?.sum()
    }

    /** The status a project thread's row shows: the thread's own ([RemoteThread.apiStatus]). */
    fun threadStatus(thread: RemoteThread): ThreadStatus? = thread.apiStatus

    /** Landing for a thread with nothing left to do but have its pull request [pr] merged by GitHub;
     * otherwise [status], as claude.ai gave it. */
    private fun landing(status: ThreadStatus?, pr: PullRequest?): ThreadStatus? =
        if (pr?.landing == true && (status == ThreadStatus.ReadyForReview || status == ThreadStatus.Idle)) ThreadStatus.Landing else status

    /** The coarse state of [threadStatus]. */
    fun threadState(thread: RemoteThread): SessionState? = threadStatus(thread)?.state

    /** Whether a row with [status] is listed: one that waits or works always, any other but an
     * archived one only with [includeInactive]. */
    private fun shows(status: ThreadStatus, includeInactive: Boolean): Boolean =
        status.state == SessionState.Waiting || status.state == SessionState.Running || (includeInactive && status.section != null)

    /** Marks a row key that holds a plain session's id instead of a thread's. */
    const val SESSION_KEY_PART = "session:"

    /** The rows [snapshot] gives (see the other [rows]); none without one. */
    fun rows(snapshot: RemoteSnapshot?, includeInactive: Boolean = false): List<TaskList> = snapshot?.let { s ->
        rows(s.threads, s.fetchedAtMillis, s.sessions, s.projects, s.dismissed, s.pullRequests, includeInactive)
    } ?: emptyList()

    /** The [RemoteSnapshot.readAt] mark of a working or waiting session that no known thread had,
     * set when the thread lists were read to look for it: this plus the session id. */
    const val UNBOUND_MARK = "unbound:"

    /**
     * The ids of [sessions] that work or wait, belong to none of [threads] nor to a project's own
     * chat, and weren't looked for yet ([readAt] has no [UNBOUND_MARK] for them). A new project
     * thread shows up like this before its project's thread list is read again.
     */
    fun newcomers(
        sessions: List<RemoteSession>,
        threads: List<RemoteThread>,
        projects: List<RemoteProject>,
        readAt: Map<String, Long>,
    ): List<String> {
        val known = (threads.flatMap { it.sessionIds } + projects.flatMap { it.ownSessionIds }).map { id(it) }.toSet()
        return sessions
            .filter { it.state == SessionState.Running || it.state == SessionState.Waiting }
            .filter { id(it.id) !in known && readAt[UNBOUND_MARK + it.id] == null }
            .map { it.id }
    }

    /** The [RemoteSnapshot.readAt] mark of when a project's thread list was last read: this plus its id. */
    const val THREADS_READ_MARK = "threads:"

    /**
     * Whether a sync can keep the threads that [before] (the project as the last sync saw it)
     * had, instead of reading [project]'s thread list again. Only when nothing in it can have
     * changed: the same activity mark and unread flag, none of [kept] (its threads as last read)
     * unread, and the list read at [readAt] less than [maxAgeMillis] before [nowMillis]. A thread
     * that is unread is read again every time: reading it in the Claude app clears `has_unread`
     * without moving the project's activity mark.
     */
    fun keepsThreads(
        before: RemoteProject?,
        project: RemoteProject,
        readAt: Long?,
        nowMillis: Long,
        kept: List<RemoteThread> = emptyList(),
        maxAgeMillis: Long = ClaudeAiSync.FULL_READ_MS,
    ): Boolean = before != null && readAt != null && nowMillis - readAt in 0 until maxAgeMillis &&
        project.threadsMark != null && before.threadsMark == project.threadsMark &&
        before.hasUnread == project.hasUnread && kept.none { it.hasUnread }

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
        .put("pullRequests", JSONObject().apply { snapshot.pullRequests.forEach { (k, v) -> put(k, PullRequests.toJson(v)) } })
        .put("readAt", JSONObject(snapshot.readAt))
        .put("left", JSONObject(snapshot.left))
        .put(
            "threads",
            JSONArray(
                snapshot.threads.map { t ->
                    JSONObject()
                        .put("id", t.id)
                        .put("project", t.project.id)
                        .put("title", t.title ?: JSONObject.NULL)
                        .put("status", t.status)
                        .put("sessions", JSONArray(t.sessionIds))
                        .put("updatedAt", t.updatedAt ?: JSONObject.NULL)
                        .put("unread", t.hasUnread)
                        .put("openDecisions", t.openDecisions ?: JSONObject.NULL)
                        .put("decisionQuestion", t.decisionQuestion ?: JSONObject.NULL)
                        .put("outputsMark", t.outputsMark ?: JSONObject.NULL)
                        .put("prKey", t.prKey ?: JSONObject.NULL)
                        .put("buckets", JSONArray(t.buckets))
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
                icon = p.text("icon"),
                color = p.text("color"),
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
                sessionIds = (0 until sessions.length()).map { sessions.optString(it) }.filter { it.isNotBlank() },
                updatedAt = t.text("updatedAt"),
                hasUnread = t.optBoolean("unread"),
                openDecisions = if (t.isNull("openDecisions")) null else t.optInt("openDecisions"),
                decisionQuestion = t.text("decisionQuestion"),
                outputsMark = t.text("outputsMark"),
                prKey = t.text("prKey"),
                buckets = t.optJSONArray("buckets")?.let { b -> (0 until b.length()).map { b.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
            )
        }
        val sessionsArray = o.optJSONArray("sessions") ?: JSONArray()
        val sessions = (0 until sessionsArray.length()).mapNotNull { sessionsArray.optJSONObject(it) }.mapNotNull { RemoteSessions.fromJson(it) }
        val dismissedObject = o.optJSONObject("dismissed") ?: JSONObject()
        val dismissed = dismissedObject.keys().asSequence().associateWith { dismissedObject.optString(it) }
        val prsObject = o.optJSONObject("pullRequests") ?: JSONObject()
        val prs = prsObject.keys().asSequence().toList().mapNotNull { k -> prsObject.optJSONObject(k)?.let(PullRequests::fromJson)?.let { k to it } }.toMap()
        val readAtObject = o.optJSONObject("readAt") ?: JSONObject()
        val readAt = readAtObject.keys().asSequence().associateWith { readAtObject.optLong(it) }
        val leftObject = o.optJSONObject("left") ?: JSONObject()
        val left = leftObject.keys().asSequence().associateWith { leftObject.optString(it) }
        RemoteSnapshot(threads, o.getLong("fetchedAt"), o.optString("organization"), projects, sessions, dismissed, prs, readAt, left)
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
        .put("icon", p.icon ?: JSONObject.NULL)
        .put("color", p.color ?: JSONObject.NULL)

    /**
     * The claude.ai thread behind the row [key], from [snapshot]: the thread itself for a thread's
     * row, else the thread the plain session in the key is bound to. Null when claude.ai didn't
     * list it.
     */
    fun threadFor(snapshot: RemoteSnapshot?, key: String): RemoteThread? {
        val threads = snapshot?.threads ?: return null
        val session = sessionIdOf(key) ?: return threads.firstOrNull { KEY_PREFIX + it.id == key }
        return threads.firstOrNull { t -> t.sessionIds.any { id(it) == id(session) } }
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
    fun bindingOf(body: String): Pair<String, String>? {
        val session = sessionOf(body) ?: return null
        val channel = projectOf(body) ?: return null
        val thread = idsIn(session.opt("hearth_binding")).firstOrNull { it.startsWith(THREAD_ID_PREFIX) } ?: return null
        return channel to thread
    }

    /** The project a session was made for, from the same answer; null for a plain session. */
    fun projectOf(body: String): String? {
        val session = sessionOf(body) ?: return null
        return idsIn(session.opt("hearth_binding")).firstOrNull { it.startsWith(CHANNEL_ID_PREFIX) }
            ?: session.text("created_for_hearth_channel_id")
    }

    private fun sessionOf(body: String): JSONObject? = try {
        JSONObject(body).let { it.optJSONObject("response_shape") ?: it }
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

    /** The body that puts a resolved thread back, on the same path. */
    const val REOPEN_BODY = "{\"resolved\":false}"

    /**
     * [snapshot] with [threadId] open again: idle until the next read says what it really is, and
     * its sessions no longer set aside. That read asks for its project's threads again.
     */
    fun reopened(snapshot: RemoteSnapshot, threadId: String): RemoteSnapshot {
        val thread = snapshot.threads.firstOrNull { it.id == threadId }
        val own = thread?.sessionIds.orEmpty().map { id(it) }.toSet()
        return snapshot.copy(
            threads = snapshot.threads.map { if (it.id == threadId) it.copy(status = "idle", buckets = emptyList()) else it },
            dismissed = snapshot.dismissed - own,
            readAt = if (thread == null) snapshot.readAt else snapshot.readAt - (THREADS_READ_MARK + thread.project.id),
        )
    }

    /** [snapshot] with [threadId] resolved, so the row shows Done before the next read confirms it. */
    fun resolved(snapshot: RemoteSnapshot, threadId: String): RemoteSnapshot = snapshot.copy(
        threads = snapshot.threads.map {
            if (it.id == threadId) it.copy(status = "resolved") else it
        },
    )

    /** [snapshot] with [threadId] and the plain session [sessionId] read, so the dot goes before the next read confirms it. */
    fun read(snapshot: RemoteSnapshot, threadId: String?, sessionId: String?): RemoteSnapshot = snapshot.copy(
        threads = snapshot.threads.map { if (it.id == threadId) it.copy(hasUnread = false) else it },
        sessions = snapshot.sessions.map { if (sessionId != null && sameSession(it.id, sessionId)) it.copy(unread = false) else it },
    )

    /** True for a row only claude.ai knows about. */
    fun isRemoteOnly(list: TaskList): Boolean = list.key.startsWith(KEY_PREFIX)

    /**
     * The claude.ai page of a session, which the Claude app opens. Project threads list their
     * sessions as cse_…, but only the session_… form of the same id opens a page.
     */
    fun sessionUrl(sessionId: String): String = "https://claude.ai/code/session_${id(sessionId)}"

    /** Session ids can carry a kind prefix (session_…, cse_…) for the same session. */
    fun id(sessionId: String): String = sessionId.substringAfter('_')

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun millis(text: String?): Long? = try {
        text?.let { java.time.Instant.parse(it).toEpochMilli() }
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }

    const val PROJECT_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
}
