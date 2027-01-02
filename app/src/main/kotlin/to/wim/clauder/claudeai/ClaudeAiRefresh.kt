package to.wim.clauder.claudeai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import to.wim.clauder.ClauderApp

/** A read of claude.ai that someone asked for (pull to refresh, the widget's button), so
 * every place that shows a refresh spinner shows the same one. */
object ClaudeAiRefresh {
    private val count = MutableStateFlow(0)
    private val runningFlow = MutableStateFlow(false)

    /** True while an asked-for read runs. */
    val running: StateFlow<Boolean> = runningFlow.asStateFlow()

    /** Reads claude.ai now, and sets [running] unless [reason] is that the app opened: the list shows its own sign for that.
     * False when claude.ai couldn't be read. */
    suspend fun run(app: ClauderApp, reason: ReadReason = ReadReason.Asked): Boolean {
        if (reason != ReadReason.Asked) {
            app.syncClaudeAi(reason)
            return ClaudeAiSync.failedReads == 0
        }
        runningFlow.value = count.updateAndGet { it + 1 } > 0
        try {
            app.syncClaudeAi(reason)
            return ClaudeAiSync.failedReads == 0
        } finally {
            runningFlow.value = count.updateAndGet { it - 1 } > 0
        }
    }
}
