package to.wim.clauder.claudeai

/** What the "Start with the phone" setting reacts to. */
object PhoneStart {
    const val BOOTED = "android.intent.action.BOOT_COMPLETED"
    const val UPDATED = "android.intent.action.MY_PACKAGE_REPLACED"

    /** Only Android's own "the phone has started" and "this app was updated" messages count. */
    fun starts(action: String?): Boolean = action == BOOTED || action == UPDATED
}
