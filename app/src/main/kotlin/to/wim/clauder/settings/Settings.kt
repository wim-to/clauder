package to.wim.clauder.settings

enum class ThemeMode { System, Light, Dark }

/** The app's settings: theme, notification style, the New issue button and starting with the phone. Android backs them up. */
data class Settings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    /** One notification for all sessions instead of one each; a session that waits for you is
     * still posted on its own. */
    val summaryNotification: Boolean = false,
    /** "Alert when Claude waits". Off when the Claude app's own notifications already say so:
     * sessions that wait for you are then shown quietly, in their Live Update or the summary. */
    val waitingAlerts: Boolean = true,
    /** An Issue button on a filtered project, for the repository of the project's newest pull request. */
    val newIssueButton: Boolean = true,
    /** "Start with the phone": reads start again after a restart or an update, without opening the app. */
    val startWithPhone: Boolean = false,
) {
    val notify: to.wim.clauder.tasks.NotifyPrefs get() = to.wim.clauder.tasks.NotifyPrefs(summaryNotification, waitingAlerts)
}
