package to.wim.clauder.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.clauder.ClauderApp
import to.wim.clauder.claudeai.ClaudeAiRefresh

/** The widget's refresh button: reads claude.ai now and redraws the widget. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as ClauderApp
        // Android gives a widget's tap little time, and claude.ai can take longer: the work goes on in the app's scope.
        val work = app.scope.launch {
            ClaudeAiRefresh.run(app)
            Widgets.updateTasks(app)
        }
        withTimeoutOrNull(LIMIT_MS) { work.join() }
    }

    private companion object {
        const val LIMIT_MS = 8_000L
    }
}
