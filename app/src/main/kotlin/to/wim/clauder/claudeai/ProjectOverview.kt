package to.wim.clauder.claudeai

import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.ThreadStatus

/**
 * The Projects screen: one row per claude.ai project, from the projects and threads Clauder already
 * reads, and the threads of one project when it is opened. Counts cover the threads claude.ai
 * listed, which is the newest ones in each status.
 */
object ProjectOverview {
    data class Project(
        val id: String,
        val name: String,
        val waiting: Int,
        val working: Int,
        /** Threads that are not resolved, archived or failed. */
        val open: Int,
        /** claude.ai's `has_unread` for the project, or for one of its threads. */
        val unread: Boolean,
        val lastActivityAt: String?,
    )

    data class Thread(
        val id: String,
        val title: String,
        val status: ThreadStatus,
        val unread: Boolean,
        val url: String?,
        val updatedAt: String?,
    ) {
        val state: SessionState get() = status.state

        /** The thread as a row, for the same swipe and long-press actions as on the Sessions screen. */
        val row: TaskList
            get() = TaskList(
                key = RemoteThreads.KEY_PREFIX + id,
                title = title,
                url = url,
                state = state,
                status = status,
                seq = 0,
                updatedAt = updatedAt ?: "",
                tasks = emptyList(),
                unread = unread,
            )
    }

    /** Projects with a thread waiting for you first, then ones with work running, then by latest activity. */
    fun projects(snapshot: RemoteSnapshot?): List<Project> {
        snapshot ?: return emptyList()
        val sessions = sessionsById(snapshot)
        return snapshot.projects.map { p ->
            val states = snapshot.threads.filter { it.project.id == p.id }.map { statusOf(it, sessions).state }
            Project(
                id = p.id,
                name = p.name,
                waiting = states.count { it == SessionState.Waiting },
                working = states.count { it == SessionState.Running },
                open = states.count { it != SessionState.Done && it != SessionState.Ended },
                unread = p.hasUnread || snapshot.threads.any { it.project.id == p.id && it.hasUnread },
                lastActivityAt = p.lastActivityAt,
            )
        }.sortedWith(
            compareByDescending<Project> { it.waiting > 0 }
                .thenByDescending { it.working > 0 }
                .thenByDescending { millis(it.lastActivityAt) ?: 0L },
        )
    }

    /** The project with [projectId], or null when claude.ai no longer lists it. */
    fun project(snapshot: RemoteSnapshot?, projectId: String): Project? = projects(snapshot).firstOrNull { it.id == projectId }

    /** One project's threads in the Sessions screen's section order (waiting on you, working,
     * ready for review, failed, idle, resolved, then archived); newest first within each. */
    fun threads(snapshot: RemoteSnapshot?, projectId: String): List<Thread> {
        snapshot ?: return emptyList()
        val sessions = sessionsById(snapshot)
        return snapshot.threads.filter { it.project.id == projectId }.map { t ->
            val bound = t.sessionIds.mapNotNull { sessions[id(it)] }
            Thread(
                id = t.id,
                title = bound.firstNotNullOfOrNull { it.stepsTitle } ?: t.title ?: t.project.name,
                status = statusOf(t, sessions),
                unread = t.hasUnread,
                url = t.sessionIds.firstOrNull()?.let { RemoteThreads.sessionUrl(it) },
                updatedAt = t.updatedAt,
            )
        }.sortedWith(
            compareBy<Thread> { it.status.section?.ordinal ?: Int.MAX_VALUE }.thenByDescending { millis(it.updatedAt) ?: 0L },
        )
    }

    private fun statusOf(thread: RemoteThread, sessions: Map<String, RemoteSession>): ThreadStatus =
        RemoteThreads.threadStatus(thread, thread.sessionIds.mapNotNull { sessions[id(it)] }) ?: ThreadStatus.Idle

    private fun sessionsById(snapshot: RemoteSnapshot) = snapshot.sessions.associateBy { id(it.id) }

    private fun id(sessionId: String): String = sessionId.substringAfter('_')

    private fun millis(text: String?): Long? = try {
        text?.let { java.time.Instant.parse(it).toEpochMilli() }
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }
}
