package to.wim.clauder.claudeai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList

/** What the last read of claude.ai's thread lists found, and when, with the projects it read. */
data class RemoteSnapshot(
    val threads: List<RemoteThread>,
    val fetchedAtMillis: Long,
    val organization: String,
    val projects: List<RemoteProject> = emptyList(),
    val sessions: List<RemoteSession> = emptyList(),
    /**
     * Sessions marked resolved on this phone: session id (without its kind prefix) to its
     * `last_event_at` then. Such a session shows no row until claude.ai reports a newer event.
     */
    val dismissed: Map<String, String> = emptyMap(),
    /** The pull requests rows link to, by [PrRef.key], as claude.ai last reported them. */
    val pullRequests: Map<String, to.wim.clauder.tasks.PullRequest> = emptyMap(),
    /** When a pull request ("pr:" + key) or a project's pull request list ("list:" + project id)
     * was last read, in epoch millis, so they are read at most every [ClaudeAiExtras.PR_REFRESH_MS]. */
    val readAt: Map<String, Long> = emptyMap(),
    /** Sessions of threads whose project isn't listed any more (archived, quiet for a week): session id
     * (without its kind prefix) to project id. They are no plain Code sessions. */
    val left: Map<String, String> = emptyMap(),
)

/**
 * Reads every recently active project's threads from claude.ai, on the phone, with the sign-in kept
 * there. Runs when the app opens or comes back, on Refresh, from [ClaudeAiJob] and while
 * [LiveSyncService] follows live, with at most the gap its [ReadReason] gives. Failures
 * keep the last good snapshot. claude.ai is Clauder's only source.
 */
object ClaudeAiSync {
    private val snapshotFlow = MutableStateFlow<RemoteSnapshot?>(null)
    val snapshot: StateFlow<RemoteSnapshot?> = snapshotFlow.asStateFlow()

    private val running = Mutex()
    @Volatile private var lastStartMillis = 0L

    /** How many reads in a row claude.ai didn't answer; 0 again once one does (see [LiveFollow.trusted]). */
    @Volatile
    var failedReads = 0
        private set

    /**
     * Which sign-in the snapshot belongs to: a new number after every [clear]. Work that takes a
     * while notes it before it reads the stored sign-in and passes it on, so what it finds for an
     * earlier account is dropped instead of shown under the next one.
     */
    @Volatile
    var generation = 0
        private set

    /** Guards the snapshot together with [generation] and [changedMeanwhile]. */
    private val lock = Any()

    /** What was resolved or marked read here since the running read started; null while none runs. */
    private var changedMeanwhile: MutableList<(RemoteSnapshot) -> RemoteSnapshot>? = null

    /**
     * Forgets the snapshot and when the last read ran (on sign-out and sign-in), so the next
     * account's first read starts from nothing and is not skipped as "read a moment ago".
     */
    fun clear() = synchronized(lock) {
        generation++
        snapshotFlow.value = null
        lastStartMillis = 0L
        failedReads = 0
        changedMeanwhile = null
    }

    /** The snapshot saved before the app last stopped, until a new read replaces it. */
    fun restore(saved: RemoteSnapshot?, generation: Int = this.generation) = synchronized(lock) {
        if (generation == this.generation && snapshotFlow.value == null && saved != null) snapshotFlow.value = saved
    }

    /** Applies [change] to the snapshot of [generation], and to the result of a read that is still
     * running: that read may have asked claude.ai before the change. Null when signed out since. */
    private fun change(generation: Int, change: (RemoteSnapshot) -> RemoteSnapshot): RemoteSnapshot? = synchronized(lock) {
        val current = snapshotFlow.value?.takeIf { generation == this.generation } ?: return null
        changedMeanwhile?.add(change)
        change(current).also { snapshotFlow.value = it }
    }

    /**
     * Refreshes the snapshot unless one ran less than [MIN_GAP_MS] ago, and returns the new one
     * (null when skipped or claude.ai didn't answer). [onOrganization] is called when a different
     * organization than [savedOrganization] answered, so it can be kept. [onSignInRefused] is
     * called when claude.ai no longer accepts the sign-in ([SignInCheck]). Null too when the person
     * signed out or in since [generation] ([everything]: see [read]): the result belongs to a sign-in that is gone.
     */
    suspend fun refresh(
        calls: ClaudeAiCalls,
        savedOrganization: String?,
        nowMillis: Long,
        onOrganization: suspend (String) -> Unit = {},
        minGapMillis: Long = MIN_GAP_MS,
        onSignInRefused: suspend () -> Unit = {},
        generation: Int = this.generation,
        everything: Boolean = false,
    ): RemoteSnapshot? = running.withLock {
        val previous = synchronized(lock) {
            if (generation != this.generation || nowMillis - lastStartMillis in 0 until minGapMillis) return@withLock null
            lastStartMillis = nowMillis
            changedMeanwhile = mutableListOf()
            snapshotFlow.value
        }
        val result = try {
            read(calls, savedOrganization, nowMillis, previous, onSignInRefused, everything)
        } catch (e: CancellationException) {
            synchronized(lock) { if (generation == this.generation) changedMeanwhile = null }
            throw e
        } catch (e: Exception) {
            // An answer this code can't handle is a failed read, not a crash every 15 minutes.
            null
        }
        val shown = synchronized(lock) {
            if (generation != this.generation) return@withLock null
            val changes = changedMeanwhile.orEmpty()
            changedMeanwhile = null
            if (result == null) {
                failedReads++
                return@withLock null
            }
            failedReads = 0
            changes.fold(result) { snapshot, change -> change(snapshot) }.also { snapshotFlow.value = it }
        }
        // One without projects isn't kept: the next read looks at the others again.
        if (shown.organization != savedOrganization && shown.projects.isNotEmpty()) onOrganization(shown.organization)
        shown
    }

    /**
     * Resolves the thread behind the row [key] on claude.ai, the same way the Claude app's Resolve
     * does. Returns the snapshot with that thread resolved (to save and show), or null when claude.ai
     * doesn't list the thread, refused or couldn't be reached.
     */
    suspend fun resolve(calls: ClaudeAiCalls, organization: String?, key: String, generation: Int = this.generation): RemoteSnapshot? {
        val current = snapshotFlow.value ?: return null
        calls.organization = current.organization
        val sessionId = RemoteThreads.sessionIdOf(key)
        val thread = RemoteThreads.threadFor(current, key)
        // Known to belong to no project: only then is there nothing but the session itself to archive.
        var plain = false
        val target = thread?.let { it.project.id to it.id }
            ?: sessionId?.let { id ->
                val session = calls.get(ClaudeAi.Paths.session(id))
                // Without an answer it could be a project thread: say it failed instead of guessing.
                if (session.unanswered || SignInCheck.refused(session)) return null
                plain = session.ok && RemoteThreads.projectOf(session.body) == null
                if (session.ok) RemoteThreads.bindingOf(session.body) else null
            }
        if (target != null) {
            val answer = calls.patch(ClaudeAi.Paths.thread(target.first, target.second), RemoteThreads.RESOLVE_BODY)
            if (!answer.ok) return null
        } else if (sessionId == null || current.sessions.none { RemoteThreads.sameSession(it.id, sessionId) }) {
            return null
        } else {
            // A plain session has no thread: archive it on claude.ai, as the Claude app's Archive
            // does. If claude.ai refuses, it is still set aside on this phone (below). A project's own chat, or
            // a session claude.ai says nothing about, is only set aside.
            if (plain) {
                val answer = calls.post(ClaudeAi.Paths.archiveSession(sessionId), "{}")
                if (answer.unanswered || SignInCheck.refused(answer)) return null
            }
        }
        val sessions = thread?.sessionIds.orEmpty() + listOfNotNull(sessionId)
        return change(generation) { s ->
            RemoteThreads.dismiss(target?.let { RemoteThreads.resolved(s, it.second) } ?: s, sessions)
        }
    }

    /**
     * Puts the resolved project thread behind the row [key] back on claude.ai. Returns the snapshot
     * with it open again, or null when it is no project thread, or claude.ai refused or couldn't be reached.
     */
    suspend fun reopen(calls: ClaudeAiCalls, organization: String?, key: String, generation: Int = this.generation): RemoteSnapshot? {
        val current = snapshotFlow.value ?: return null
        calls.organization = current.organization
        val thread = RemoteThreads.threadFor(current, key) ?: return null
        if (!calls.patch(ClaudeAi.Paths.thread(thread.project.id, thread.id), RemoteThreads.REOPEN_BODY).ok) return null
        return change(generation) { RemoteThreads.reopened(it, thread.id) }
    }

    /**
     * Marks the thread or plain session behind the row [key] read on claude.ai, as the Claude app
     * does when it is opened (see [ReadMarks]). Returns the snapshot with it read (to save and show),
     * or null when claude.ai doesn't list it or refused.
     */
    suspend fun markRead(calls: ClaudeAiCalls, organization: String?, key: String, generation: Int = this.generation): RemoteSnapshot? {
        val current = snapshotFlow.value ?: return null
        calls.organization = current.organization
        val sessionId = RemoteThreads.sessionIdOf(key)
        val thread = RemoteThreads.threadFor(current, key)
        if (thread != null) {
            val answer = calls.get(ClaudeAi.Paths.threadMessages(thread.project.id, thread.id))
            // Without the latest message only the first one would be marked: leave it for the next time.
            if (!answer.ok) return null
            val last = ReadMarks.latestMessageId(answer.body, thread.id)
            if (!calls.post(ClaudeAi.Paths.markThreadRead(thread.project.id), ReadMarks.threadBody(thread.id, last)).ok) return null
        } else {
            if (sessionId == null || current.sessions.none { RemoteThreads.sameSession(it.id, sessionId) }) return null
            val events = calls.get(ClaudeAi.Paths.sessionEvents(sessionId, 1))
            val event = events.takeIf { it.ok }?.let { ReadMarks.latestEventId(it.body) } ?: return null
            if (!calls.post(ClaudeAi.Paths.markSessionRead(sessionId), ReadMarks.sessionBody(event)).ok) return null
        }
        return change(generation) { RemoteThreads.read(it, thread?.id, sessionId) }
    }

    /**
     * One read, or null when claude.ai didn't answer the projects call for any organization. A
     * project keeps the threads read before when [RemoteThreads.keepsThreads] says nothing in it can
     * have changed; otherwise its thread list is read again. [onSignInRefused] is called when the
     * read failed because claude.ai no longer accepts the sign-in. [everything]: a read for someone who looks at the list now ([ReadReason]),
     * which keeps no thread list from before.
     */
    suspend fun read(
        calls: ClaudeAiCalls,
        savedOrganization: String?,
        nowMillis: Long,
        previous: RemoteSnapshot? = null,
        onSignInRefused: suspend () -> Unit = {},
        everything: Boolean = false,
    ): RemoteSnapshot? {
        val (organization, projectsBody) = projectList(calls, savedOrganization, onSignInRefused) ?: return null
        val same = previous?.takeIf { it.organization == organization }
        val projects = RemoteThreads.projects(projectsBody, nowMillis).take(MAX_PROJECTS)
        // The chats of projects that aren't listed (archived, quiet for a week) are no Code sessions either.
        val unlisted = RemoteThreads.ownSessionIds(projectsBody) - projects.flatMap { it.ownSessionIds }.toSet()
        val left = RemoteThreads.left(same, projects)
        val sessions = RemoteThreads.without(sessions(calls, same, nowMillis), unlisted + left.keys)
        // A session that works or waits but belongs to no thread Clauder knows may be a new thread,
        // which moves no project's activity mark: read every thread list once to find it.
        val newcomers = RemoteThreads.newcomers(sessions, same?.threads.orEmpty(), projects, same?.readAt.orEmpty())
        val threadReads = mutableMapOf<String, Long>()
        val unread = mutableSetOf<String>()
        val threads = projects.flatMap { project ->
            val mark = RemoteThreads.THREADS_READ_MARK + project.id
            val before = same?.projects?.firstOrNull { it.id == project.id }
            val kept = same?.threads.orEmpty().filter { it.project.id == project.id }
            val readAt = same?.readAt?.get(mark)
            if (!everything && newcomers.isEmpty() && RemoteThreads.keepsThreads(before, project, readAt, nowMillis, kept) &&
                !RemoteThreads.sessionsMoved(kept, same?.sessions.orEmpty(), sessions)
            ) {
                threadReads[mark] = readAt!!
                return@flatMap kept.map { it.copy(project = project) }
            }
            val answer = calls.get(ClaudeAi.Paths.threadRoots(project.id))
            if (!answer.hasList) {
                unread += project.id
                return@flatMap kept.map { it.copy(project = project) }
            }
            threadReads[mark] = nowMillis
            RemoteThreads.threads(answer.body, project)
        }
        // Looked for once: a session still unbound after this is a plain Code session.
        val listedSessions = sessions.map { it.id }.toSet()
        val listedIds = listedSessions.map { RemoteThreads.UNBOUND_MARK + it }.toSet()
        same?.readAt.orEmpty().filterKeys { it.startsWith(RemoteThreads.UNBOUND_MARK) && it in listedIds }.forEach { (k, v) -> threadReads[k] = v }
        newcomers.forEach { threadReads[RemoteThreads.UNBOUND_MARK + it] = nowMillis }
        // One that fits no thread can still belong to a project: one that isn't listed (seen first after a new
        // sign-in), or one whose threads couldn't be read now. Neither is a plain session.
        same?.readAt.orEmpty().filterKeys { it.startsWith(RemoteThreads.LOOKED_MARK) && it.removePrefix(RemoteThreads.LOOKED_MARK) in listedSessions }
            .forEach { (k, v) -> threadReads[k] = v }
        val elsewhere = mutableMapOf<String, String>()
        val hidden = mutableListOf<String>()
        for (session in RemoteThreads.unlooked(sessions, threads, projects, threadReads).take(MAX_LOOKUPS)) {
            val answer = calls.get(ClaudeAi.Paths.session(session.id))
            // claude.ai is busy or out of reach: the rest waits for a later read. A refusal isn't asked again.
            if (answer.unanswered || answer.code == 401) {
                // One that wasn't shown before may be a thread of a project that didn't answer either.
                if (unread.isNotEmpty()) {
                    val before = same?.sessions.orEmpty().map { it.id }.toSet()
                    hidden += RemoteThreads.unlooked(sessions, threads, projects, threadReads).map { it.id }.filter { it !in before && it !in hidden }
                }
                break
            }
            val project = RemoteThreads.projectOf(answer.body)
            if (project in unread) {
                hidden += session.id
                continue
            }
            threadReads[RemoteThreads.LOOKED_MARK + session.id] = nowMillis
            if (project != null && projects.none { it.id == project }) elsewhere[RemoteThreads.id(session.id)] = project
        }
        val own = RemoteThreads.without(sessions, elsewhere.keys.toList() + hidden)
        val dismissed = RemoteThreads.stillDismissed(previous?.dismissed.orEmpty(), sessions)
        val listed = RemoteSnapshot(
            ClaudeAiExtras.carry(threads, same), nowMillis, organization, projects, own, dismissed,
            pullRequests = same?.pullRequests.orEmpty(), readAt = same?.readAt.orEmpty(), left = left + elsewhere,
        )
        val fresh = ClaudeAiExtras.read(calls, listed, nowMillis)
        return fresh.copy(readAt = fresh.readAt + threadReads)
    }

    /**
     * The account's recent sessions, with steps and to-dos read from the events of up to
     * [MAX_EVENT_READS] active ones. A session whose last event is the same as in [previous] keeps
     * what was read then. When the list doesn't answer, [previous]'s sessions stay.
     */
    private suspend fun sessions(calls: ClaudeAiCalls, previous: RemoteSnapshot?, nowMillis: Long): List<RemoteSession> {
        val answer = calls.get(ClaudeAi.Paths.sessions())
        if (!answer.hasList) return previous?.sessions.orEmpty()
        val before = previous?.sessions.orEmpty().associateBy { it.id }
        val listed = RemoteSessions.sessions(answer.body).map { it.withProgressOf(before[it.id]) }
        // The ones that wait for the person first, then those read longest ago, so that none is passed over for good.
        val toRead = listed
            .filter { readsEvents(it, nowMillis) && it.progressMark != it.lastEventAt }
            .sortedWith(compareBy({ it.state != SessionState.Waiting }, { it.progressMark.orEmpty() }))
            .take(MAX_EVENT_READS).map { it.id }.toSet()
        return listed.map { session ->
            if (session.id !in toRead) return@map session
            var events = calls.get(ClaudeAi.Paths.sessionEvents(session.id, limit = EVENTS_LIMIT))
            // The latest few still tell what it asks.
            if (events.error == CallResult.TOO_LARGE) events = calls.get(ClaudeAi.Paths.sessionEvents(session.id, limit = FEW_EVENTS))
            // Too large to read: not asked again until the session has a newer event.
            if (events.error == CallResult.TOO_LARGE) return@map session.copy(progressMark = session.lastEventAt)
            if (!events.readable) return@map session
            session.withProgress(RemoteSessions.progress(events.body))
        }
    }

    /** Whether the events of [session] are read at all: not once it ended or was quiet for [ACTIVE_MS]. */
    internal fun readsEvents(session: RemoteSession, nowMillis: Long): Boolean =
        session.state != SessionState.Done && session.state != SessionState.Ended &&
            (millis(session.lastEventAt)?.let { nowMillis - it < ACTIVE_MS } ?: false)

    private fun millis(text: String?): Long? = try {
        text?.let { java.time.Instant.parse(it).toEpochMilli() }
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }

    /**
     * The kept organization first; only when claude.ai says that one no longer works (a refusal, as
     * for an organization the account left), each one in the account's list. A passing failure of
     * the kept one (no network, claude.ai busy) is a failed read, never a reason to switch: the
     * other organization's threads would replace this one's. When the list is refused with 401 or
     * 403, the sign-in itself is no longer accepted: [onSignInRefused].
     */
    private suspend fun projectList(calls: ClaudeAiCalls, saved: String?, onSignInRefused: suspend () -> Unit): Pair<String, String>? {
        fun empty(answer: CallResult) = answer.hasList && !RemoteThreads.hasItems(answer.body)
        suspend fun ask(org: String): CallResult {
            calls.organization = org
            return calls.get(ClaudeAi.Paths.channels())
        }
        if (saved != null) {
            val answer = ask(saved)
            if (answer.hasList) {
                // An empty one is kept, unless another of the account's organizations has projects.
                if (RemoteThreads.hasItems(answer.body) || !empty(calls.get(ClaudeAi.Paths.sessions()))) return saved to answer.body
                val orgs = calls.get(ClaudeAi.Paths.ORGANIZATIONS)
                val other = ClaudeAi.organizations(orgs.body.takeIf { orgs.ok }.orEmpty()).filter { it != saved }
                    .firstNotNullOfOrNull { org -> ask(org).takeIf { it.hasList && RemoteThreads.hasItems(it.body) }?.let { org to it.body } }
                if (other == null) calls.organization = saved
                return other ?: (saved to answer.body)
            }
            if (answer.ok || answer.unanswered) return null
        }
        val orgs = calls.get(ClaudeAi.Paths.ORGANIZATIONS)
        if (!orgs.ok) {
            if (SignInCheck.refused(orgs)) onSignInRefused()
            return null
        }
        // The first one with projects; one without any only when no other has them.
        var empty: Pair<String, String>? = null
        for (org in ClaudeAi.organizations(orgs.body).filter { it != saved }) {
            val answer = ask(org)
            // It may be the one with the projects: a failed read, not a reason to pick an empty one.
            if (answer.unanswered) return null
            if (!answer.hasList) continue
            if (RemoteThreads.hasItems(answer.body)) return org to answer.body
            empty = empty ?: (org to answer.body)
        }
        return empty?.also { calls.organization = it.first }
    }

    const val MIN_GAP_MS = 60_000L
    const val FULL_READ_MS = 10 * 60_000L
    const val MAX_PROJECTS = 20
    const val EVENTS_LIMIT = 100
    const val FEW_EVENTS = 5
    const val MAX_EVENT_READS = 8
    const val MAX_LOOKUPS = 20
    const val ACTIVE_MS = 24 * 60 * 60 * 1000L
}
