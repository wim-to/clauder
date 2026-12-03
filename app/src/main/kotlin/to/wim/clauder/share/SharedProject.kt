package to.wim.clauder.share

import to.wim.clauder.claudeai.ProjectChat
import to.wim.clauder.claudeai.ProjectOverview

/**
 * One project row for the Assistant app's widget, with the same mark claude.ai's projects page
 * shows next to it: a count of threads waiting on you, else a spinner while something works, else
 * the blue unread dot, else nothing. [mark] is decided here, so Assistant only draws it.
 */
data class SharedProject(
    val id: String,
    val name: String,
    val mark: Mark,
    val waiting: Int,
    val working: Int,
    val unread: Boolean,
    /** The icon and colour picked in claude.ai, as Clauder names them (`ProjectLook`). */
    val icon: String,
    val color: String,
    /** Last activity in milliseconds, 0 when claude.ai gave none. */
    val lastActivity: Long,
    val url: String,
) {
    enum class Mark(val value: String) { Waiting("waiting"), Working("working"), Unread("unread"), None("none") }

    /** One row of the provider's cursor, in [COLUMNS]' order. */
    fun row(): Array<Any> =
        arrayOf(id, name, mark.value, waiting, working, if (unread) 1 else 0, icon, color, lastActivity, url)

    companion object {
        val COLUMNS = arrayOf("id", "name", "mark", "waiting", "working", "unread", "icon", "color", "last_activity", "url")

        /** claude.ai's order of precedence: a count beats the spinner, the spinner beats the dot. */
        fun markOf(waiting: Int, working: Int, unread: Boolean): Mark = when {
            waiting > 0 -> Mark.Waiting
            working > 0 -> Mark.Working
            unread -> Mark.Unread
            else -> Mark.None
        }

        fun of(project: ProjectOverview.Project) = SharedProject(
            id = project.id,
            name = project.name,
            mark = markOf(project.waiting, project.working, project.unread),
            waiting = project.waiting,
            working = project.working,
            unread = project.unread,
            icon = project.look.glyph.name.lowercase(),
            color = project.look.tint.name.lowercase(),
            lastActivity = project.lastActivityMillis ?: 0L,
            url = ProjectChat.url(project.id),
        )

        /** The Projects screen's rows, in its order (waiting first, then working, then latest). */
        fun all(projects: List<ProjectOverview.Project>): List<SharedProject> = projects.map(::of)
    }
}
