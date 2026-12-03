package to.wim.clauder.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.shortcuts.AppShortcuts
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.tasks.StatusRing

/**
 * The slim status widget (4×1, down to 2×1): what waits on you, in the primary colour because it
 * needs you, then what is working and what is ready for review (for your information), as pills
 * that open Sessions, and a New note button. Narrow, it keeps the most urgent count and the button.
 */
class CountsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(NARROW, WIDE))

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
        val wide = LocalSize.current.width >= WIDE.width
        val openSessions = actionStartActivity(AppShortcuts.intent(context, AppLaunch.ACTION_SESSIONS))
        val waiting = layout.of(SessionsLayout.Section.WaitingOnYou).size
        val working = layout.of(SessionsLayout.Section.Working).size
        val review = layout.of(SessionsLayout.Section.ReadyForReview).size
        Row(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(surfaces.page)
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                !connected -> Message(context.getString(R.string.tasks_setup_title), openSessions)
                waiting + working + review == 0 -> Message(context.getString(R.string.widget_nothing), openSessions)
                else -> {
                    val pills = buildList {
                        if (waiting > 0) add(Pill(waiting, R.plurals.chip_waiting, R.string.section_waiting_on_you, StatusRing.Kind.YourTurn, urgent = true))
                        if (working > 0) add(Pill(working, R.plurals.chip_working, R.string.status_working, StatusRing.Kind.Working, urgent = false))
                        if (review > 0) add(Pill(review, R.plurals.chip_review, R.string.status_ready_for_review, StatusRing.Kind.Done, urgent = false))
                    }
                    // Narrow, the most urgent count alone; wide, all of them with their words.
                    (if (wide) pills else pills.take(1)).forEachIndexed { i, pill ->
                        if (i > 0) Spacer(GlanceModifier.width(6.dp))
                        PillView(context, pill, wide, surfaces, openSessions)
                    }
                    Spacer(GlanceModifier.defaultWeight())
                }
            }
            NoteButton(context)
        }
    }

    private data class Pill(val count: Int, val plural: Int, val label: Int, val ring: StatusRing.Kind, val urgent: Boolean)

    /** Its status ring, a count in the serif face, and its words when there is room. Needs you: primary container. */
    @Composable
    private fun PillView(context: Context, pill: Pill, wide: Boolean, surfaces: WidgetSurfaces, onClick: Action) {
        val words = context.resources.getQuantityString(pill.plural, pill.count, pill.count)
        val container = if (pill.urgent) GlanceTheme.colors.primaryContainer else surfaces.card
        val content = if (pill.urgent) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface
        Row(
            GlanceModifier
                .height(48.dp)
                .background(container)
                .cornerRadius(24.dp)
                .padding(start = 10.dp, end = 14.dp)
                .semantics { contentDescription = words }
                .clickable(onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = content.getColor(context).toArgb()
            val colors = RingColors(primary = tint, idle = tint, track = tint, error = tint)
            val px = (RING_SIZE.value * context.resources.displayMetrics.density).toInt()
            Image(
                ImageProvider(RingBitmap.draw(StatusRing(RING_SEGMENTS, RING_SEGMENTS, null, pill.ring), px, colors)),
                contentDescription = null,
                modifier = GlanceModifier.size(RING_SIZE),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text("${pill.count}", style = TextStyle(color = content, fontSize = 22.sp, fontFamily = FontFamily.Serif), maxLines = 1)
            if (wide) {
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    context.getString(pill.label),
                    style = TextStyle(color = content, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun RowScope.Message(text: String, onClick: Action) {
        Text(
            text,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
            maxLines = 2,
            modifier = GlanceModifier.defaultWeight().padding(start = 8.dp).clickable(onClick),
        )
    }

    /** A round New note button at the end. */
    @Composable
    private fun NoteButton(context: Context) {
        Image(
            ImageProvider(R.drawable.ic_edit),
            contentDescription = context.getString(R.string.notes_new),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
            modifier = GlanceModifier
                .size(48.dp)
                .background(GlanceTheme.colors.secondaryContainer)
                .cornerRadius(24.dp)
                .padding(12.dp)
                .clickable(actionStartActivity(AppShortcuts.intent(context, AppLaunch.ACTION_NEW_NOTE))),
        )
    }

    private companion object {
        val RING_SIZE = 22.dp
        const val RING_SEGMENTS = 6
        val NARROW = DpSize(110.dp, 48.dp)
        val WIDE = DpSize(250.dp, 48.dp)
    }
}

class CountsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountsWidget()
}
