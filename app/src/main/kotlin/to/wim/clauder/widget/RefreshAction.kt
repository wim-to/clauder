package to.wim.clauder.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import to.wim.clauder.ClauderApp
import to.wim.clauder.claudeai.ClaudeAiRefresh

/** The widget's refresh button: reads claude.ai now and redraws the widget. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as ClauderApp
        ClaudeAiRefresh.run(app)
        Widgets.updateTasks(app)
    }
}
