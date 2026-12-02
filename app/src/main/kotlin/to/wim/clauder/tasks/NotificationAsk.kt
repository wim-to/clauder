package to.wim.clauder.tasks

/**
 * Whether the app asks for the notification permission as it opens. Only Android 13 (API 33) and
 * later have a permission to ask for, and only a fresh start asks, so turning the phone or coming
 * back to the app doesn't ask again. Android itself stops showing the popup after two refusals.
 */
object NotificationAsk {
    private const val TIRAMISU = 33

    fun onStart(sdkInt: Int, granted: Boolean, freshStart: Boolean): Boolean =
        sdkInt >= TIRAMISU && !granted && freshStart
}
