package to.wim.clauder.settings

enum class ThemeMode { System, Light, Dark }

/** The app's settings: theme, the New issue button and starting with the phone. Android backs them up. */
data class Settings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    /** An Issue button on a filtered project, for the repository of the project's newest pull request. */
    val newIssueButton: Boolean = true,
    /** "Start with the phone": reads start again after a restart or an update, without opening the app. */
    val startWithPhone: Boolean = false,
)
