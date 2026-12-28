package to.wim.clauder.shortcuts

/**
 * Where a long-press shortcut on the app icon or a widget button asks Clauder to open. It travels
 * as the action (and project id) of the Intent that starts the main screen.
 */
sealed interface AppLaunch {
    /** The whole list. */
    data object Sessions : AppLaunch

    /** The list with only one project. */
    data class Project(val projectId: String) : AppLaunch

    companion object {
        const val ACTION_SESSIONS = "to.wim.clauder.action.SESSIONS"
        const val ACTION_PROJECT = "to.wim.clauder.action.PROJECT"
        const val EXTRA_PROJECT = "project_id"

        /** The launch an Intent with [action] and [projectId] asks for, or null for a plain start. */
        fun parse(action: String?, projectId: String?): AppLaunch? {
            val project = projectId?.takeIf { it.isNotBlank() }
            return when (action) {
                ACTION_SESSIONS -> Sessions
                ACTION_PROJECT -> project?.let { Project(it) }
                else -> null
            }
        }
    }
}

/** Which shortcuts the app icon offers on a long press. */
object ShortcutPlan {
    /** Every id Clauder uses starts with this, so shortcuts pinned by older versions can be told apart. */
    const val PREFIX = "v2."
    /** New note, which notes took with them. */
    private const val NEW_NOTE = PREFIX + "new_note"
    const val SESSIONS = PREFIX + "sessions"
    private const val PROJECT = PREFIX + "project."

    /** Launchers show about four shortcuts: the list and the latest projects. */
    const val MAX_PROJECTS = 3

    data class ProjectShortcut(val id: String, val projectId: String, val name: String)

    /** A project with when it last changed, as claude.ai gives it. */
    data class Candidate(val id: String, val name: String, val lastActivityMillis: Long?)

    /** The shortcut that leads to [launch], so the launcher can learn which ones get used. */
    fun idOf(launch: AppLaunch): String = when (launch) {
        AppLaunch.Sessions -> SESSIONS
        is AppLaunch.Project -> PROJECT + launch.projectId
    }

    /** The [MAX_PROJECTS] projects that changed last, newest first. */
    fun projects(candidates: List<Candidate>): List<ProjectShortcut> =
        candidates.filter { it.name.isNotBlank() }
            .sortedByDescending { it.lastActivityMillis ?: 0L }
            .take(MAX_PROJECTS)
            .map { ProjectShortcut(PROJECT + it.id, it.id, it.name) }

    /** The project each shortcut that was pinned to the home screen opens, by shortcut id. */
    fun pinnedProjects(pinnedIds: List<String>): Map<String, String> =
        pinnedIds.filter { it.startsWith(PROJECT) }.associateWith { it.removePrefix(PROJECT) }

    /** Pinned shortcuts from older versions, which pointed at screens that are gone. */
    fun retired(pinnedIds: List<String>): List<String> = pinnedIds.filter { !it.startsWith(PREFIX) || it == NEW_NOTE }
}
