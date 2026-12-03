package to.wim.clauder.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import to.wim.clauder.ClauderApp
import to.wim.clauder.share.StatusProvider

/** Redraws the widgets after the task lists or the theme changed, Assistant's status row too. */
object Widgets {
    suspend fun updateTasks(context: Context) {
        TasksWidget().updateAll(context)
        CountsWidget().updateAll(context)
        (context.applicationContext as? ClauderApp)?.let { StatusProvider.changed(it) }
    }
}
