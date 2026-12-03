package to.wim.clauder.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first
import to.wim.clauder.ClauderApp
import to.wim.clauder.MainActivity
import to.wim.clauder.R
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.tasks.SessionsLayout

/** A small (2×2) widget with two numbers: how many threads wait for you and how many are working.
 * A tap opens Clauder. */
class CountsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as ClauderApp
        val store = app.store
        val firstSettings = store.current()
        val firstRemote = app.claudeAiLogin.snapshot.first()
        val firstConnected = app.claudeAiLogin.isConnected.first()
        provideContent {
            val settings by store.settings.collectAsState(firstSettings)
            val remote by app.claudeAiLogin.snapshot.collectAsState(firstRemote)
            val connected by app.claudeAiLogin.isConnected.collectAsState(firstConnected)
            val layout = SessionsLayout.layout(RemoteThreads.rows(remote))
            val colors = widgetColors(settings.dynamicColor)
            if (colors != null) {
                GlanceTheme(colors = colors) { Content(connected, layout, widgetSurfaces(dynamic = false)) }
            } else {
                GlanceTheme { Content(connected, layout, widgetSurfaces(dynamic = true)) }
            }
        }
    }

    @Composable
    private fun Content(connected: Boolean, layout: SessionsLayout.Layout, surfaces: WidgetSurfaces) {
        val context = LocalContext.current
        Column(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(surfaces.page)
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(16.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!connected) {
                Text(
                    context.getString(R.string.tasks_setup_title),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                )
                return@Column
            }
            Count(layout.of(SessionsLayout.Section.WaitingOnYou).size, context.getString(R.string.section_waiting_on_you), GlanceTheme.colors.primary)
            Spacer(GlanceModifier.height(8.dp))
            Count(layout.of(SessionsLayout.Section.Working).size, context.getString(R.string.status_working), GlanceTheme.colors.onSurface)
            val review = layout.of(SessionsLayout.Section.ReadyForReview).size
            if (review > 0) {
                Spacer(GlanceModifier.height(8.dp))
                Count(review, context.getString(R.string.status_ready_for_review), GlanceTheme.colors.onSurface)
            }
        }
    }

    /** A big serif number with its label beside it. */
    @Composable
    private fun Count(count: Int, label: String, color: ColorProvider) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$count", style = TextStyle(color = color, fontSize = 36.sp, fontFamily = FontFamily.Serif), maxLines = 1)
            Spacer(GlanceModifier.padding(start = 8.dp))
            Text(label, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 2)
        }
    }
}

class CountsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountsWidget()
}
