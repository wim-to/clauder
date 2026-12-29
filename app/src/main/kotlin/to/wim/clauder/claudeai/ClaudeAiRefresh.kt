package to.wim.clauder.claudeai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import to.wim.clauder.ClauderApp

/** A read of claude.ai that someone asked for (a refresh button, pull to refresh, the widget), so
 * every place that shows a refresh spinner shows the same one. */
object ClaudeAiRefresh {
    private val count = MutableStateFlow(0)
    private val runningFlow = MutableStateFlow(false)

    /** True while an asked-for read runs. */
    val running: StateFlow<Boolean> = runningFlow.asStateFlow()

    /** Reads claude.ai now, or (with [now] false) only when the last read is a while ago, without a spinner.
     * False when claude.ai couldn't be read. */
    suspend fun run(app: ClauderApp, now: Boolean = true): Boolean {
        if (!now) {
            app.syncClaudeAi()
            return ClaudeAiSync.failedReads == 0
        }
        runningFlow.value = count.updateAndGet { it + 1 } > 0
        try {
            app.syncClaudeAi(minGapMillis = 0, asked = true)
            return ClaudeAiSync.failedReads == 0
        } finally {
            runningFlow.value = count.updateAndGet { it - 1 } > 0
        }
    }
}
