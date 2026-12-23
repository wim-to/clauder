package to.wim.clauder.claudeai

import to.wim.clauder.tasks.ProjectLook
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
        /** Threads in the Waiting on you section, as the Sessions screen, its badge and the widgets count them. */
        val waiting: Int,
        val working: Int,
        /** Threads in the Ready for review section. */
        val review: Int = 0,
        /** Threads that are not resolved, archived or failed. */
        val open: Int,
        /** claude.ai's `has_unread` for the project, or for one of its threads. */
        val unread: Boolean,
        val lastActivityAt: String?,
        /** The icon and colour picked for the project in claude.ai. */
        val look: ProjectLook = ProjectLook.of(null, null),
    ) {
        /** [lastActivityAt] in milliseconds, or null when it can't be read. */
        val lastActivityMillis: Long? get() = millis(lastActivityAt)
    }

    /** Projects with a thread waiting for you or ready for review first, then ones with work running, then by latest activity. */
    fun projects(snapshot: RemoteSnapshot?): List<Project> {
        snapshot ?: return emptyList()
        return snapshot.projects.map { p ->
            val statuses = snapshot.threads.filter { it.project.id == p.id }.map { statusOf(it) }
            val states = statuses.map { it.state }
            Project(
                id = p.id,
                name = p.name,
                waiting = statuses.count { it.section == ThreadStatus.Section.WaitingOnYou },
                review = statuses.count { it.section == ThreadStatus.Section.ReadyForReview },
                working = states.count { it == SessionState.Running },
                open = states.count { it != SessionState.Done && it != SessionState.Ended },
                unread = p.hasUnread || snapshot.threads.any { it.project.id == p.id && it.hasUnread },
                lastActivityAt = p.lastActivityAt,
                look = ProjectLook.of(p.icon, p.color),
            )
        }.sortedWith(
            compareByDescending<Project> { it.waiting + it.review > 0 }
                .thenByDescending { it.working > 0 }
                .thenByDescending { millis(it.lastActivityAt) ?: 0L },
        )
    }

    /** The project with [projectId], or null when claude.ai no longer lists it. */
    fun project(snapshot: RemoteSnapshot?, projectId: String): Project? = projects(snapshot).firstOrNull { it.id == projectId }

    /** One project's threads as rows, as the Sessions screen shows them (every status but
     * archived), for the project's own page. */
    fun threads(snapshot: RemoteSnapshot?, projectId: String): List<TaskList> =
        RemoteThreads.rows(snapshot, includeInactive = true).filter { it.projectId == projectId }

    private fun statusOf(thread: RemoteThread): ThreadStatus =
        RemoteThreads.threadStatus(thread) ?: ThreadStatus.Idle

    private fun millis(text: String?): Long? = try {
        text?.let { java.time.Instant.parse(it).toEpochMilli() }
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }
}
