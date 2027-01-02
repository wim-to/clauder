package to.wim.clauder.claudeai

/** Why claude.ai is read, which decides how much is read and when a read is skipped. */
enum class ReadReason(
    /** Skipped when another read started less than this long ago. */
    val minGapMillis: Long,
    /** Reads every thread list again, also one that looks unchanged (see [ClaudeAiSync.read]). */
    val everything: Boolean,
    /** Also reads when claude.ai no longer accepted the sign-in. */
    val despiteRefusal: Boolean,
) {
    /** Clauder by itself. */
    Background(ClaudeAiSync.MIN_GAP_MS, everything = false, despiteRefusal = false),

    /** [LiveSyncService], after something changed. */
    Live(LiveStreams.MIN_GAP_MS - 1_000, everything = false, despiteRefusal = false),

    /** The app opened or came back to the screen: always a full read. */
    Opened(0, everything = true, despiteRefusal = false),

    /** The person pulled the list down or tapped the widget's refresh button. */
    Asked(0, everything = true, despiteRefusal = true),
}
