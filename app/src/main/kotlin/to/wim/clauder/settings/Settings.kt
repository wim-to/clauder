package to.wim.clauder.settings

enum class ThemeMode { System, Light, Dark }

/** The tab the app opens on. */
enum class StartTab {
    Projects,
    Sessions,
    ;

    companion object {
        /** The stored name, or Projects when nothing (or something unknown, such as the removed
         * Notes or Issues tab) is stored. */
        fun parse(name: String?): StartTab = entries.firstOrNull { it.name == name } ?: Projects
    }
}

/** The app's settings: theme, notification style, the start screen, the New issue button and starting with the phone. Android backs them up. */
data class Settings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    /** One notification for all sessions instead of one each; a session that waits for you is
     * still posted on its own. */
    val summaryNotification: Boolean = false,
    /** "Alert when Claude waits". Off when the Claude app's own notifications already say so:
     * sessions that wait for you are then shown quietly, in their Live Update or the summary. */
    val waitingAlerts: Boolean = true,
    val startTab: StartTab = StartTab.Projects,
    /** A New issue button on each Projects row, for the repository of the project's newest pull request. */
    val newIssueButton: Boolean = true,
    /** "Start with the phone": reads start again after a restart or an update, without opening the app. */
    val startWithPhone: Boolean = false,
) {
    val notify: to.wim.clauder.tasks.NotifyPrefs get() = to.wim.clauder.tasks.NotifyPrefs(summaryNotification, waitingAlerts)
}
