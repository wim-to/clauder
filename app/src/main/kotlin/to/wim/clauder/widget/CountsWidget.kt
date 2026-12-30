package to.wim.clauder.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.flow.first
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.shortcuts.AppShortcuts
import to.wim.clauder.tasks.CountsBar
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.tasks.StatusRing

/**
 * The slim status widget (4×1, down to 2×1): one group of tiles next to each other, a tile per
 * count. What waits on you comes first, on the accent's container because it needs you; then what
 * is working and what is ready for review (for your information) on the tile colour. A tile opens
 * Sessions. Narrow, it keeps the most urgent count ([CountsBar]).
 */
class CountsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(SIZES)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as ClauderApp
        val firstRemote = app.claudeAiLogin.snapshot.first()
        val firstConnected = app.claudeAiLogin.isConnected.first()
        val firstMuted = app.store.muted.first()
        val firstOn = app.store.on.first()
        provideContent {
            val remote by app.claudeAiLogin.snapshot.collectAsState(firstRemote)
            val connected by app.claudeAiLogin.isConnected.collectAsState(firstConnected)
            val muted by app.store.muted.collectAsState(firstMuted)
            val on by app.store.on.collectAsState(firstOn)
            // Counts leave muted sessions out, as the badge, the tile and the summary notification do.
            val layout = SessionsLayout.layout(RemoteThreads.rows(remote).filter { it.key !in muted })
            GlanceTheme { Content(connected, on, layout) }
        }
    }

    @Composable
    private fun Content(connected: Boolean, on: Boolean, layout: SessionsLayout.Layout) {
        val context = LocalContext.current
        val openSessions = actionStartActivity(AppShortcuts.intent(context, AppLaunch.ACTION_SESSIONS))
        val waiting = layout.of(SessionsLayout.Section.WaitingOnYou).size
        val working = layout.of(SessionsLayout.Section.Working).size
        val review = layout.of(SessionsLayout.Section.ReadyForReview).size
        Row(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(WidgetPalette.page)
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(horizontal = WidgetTiles.Padding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The group fills the bar and clips its outer corners; the tiles in
            // it have small corners and a thin gap that shows the widget's background.
            Row(GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(WidgetTiles.OuterCorner), verticalAlignment = Alignment.CenterVertically) {
                when {
                    !connected -> Message(context.getString(R.string.tasks_setup_title), openSessions)
                    !on -> Message(context.getString(R.string.clauder_off), openSessions)
                    waiting + working + review == 0 -> Message(context.getString(R.string.widget_nothing), openSessions)
                    else -> {
                        // Every count that fits, most urgent first, with its words where there is room.
                        val counts = mapOf(CountsBar.Kind.Waiting to waiting, CountsBar.Kind.Working to working, CountsBar.Kind.Review to review)
                        val pills = CountsBar.plan(
                            LocalSize.current.width.value.toInt(),
                            counts,
                            CountsBar.Kind.entries.associateWith { look(it).label(context, counts.getValue(it)).length },
                            context.resources.configuration.fontScale,
                        )
                        val stretched = CountsBar.stretched(pills)
                        pills.forEachIndexed { i, pill ->
                            if (i > 0) Spacer(GlanceModifier.width(WidgetTiles.Gap))
                            CountTile(context, pill, stretch = stretched[i], openSessions)
                        }
                    }
                }
            }
        }
    }

    private class Look(val plural: Int, val label: (Context, Int) -> String, val ring: StatusRing.Kind, val urgent: Boolean)

    /** The words of "2 waiting on you", without the number that is already there: they differ between one and more. */
    private fun waitingWords(context: Context, count: Int): String =
        context.resources.getQuantityString(R.plurals.chip_waiting, count, count).removePrefix("$count").trim().replaceFirstChar { it.uppercase() }

    private fun look(kind: CountsBar.Kind) = when (kind) {
        CountsBar.Kind.Waiting -> Look(R.plurals.chip_waiting, ::waitingWords, StatusRing.Kind.YourTurn, urgent = true)
        CountsBar.Kind.Working -> Look(R.plurals.chip_working, { c, _ -> c.getString(R.string.status_working) }, StatusRing.Kind.Working, urgent = false)
        CountsBar.Kind.Review -> Look(R.plurals.chip_review, { c, _ -> c.getString(R.string.status_ready_for_review) }, StatusRing.Kind.Done, urgent = false)
    }

    /** One count as a tile: its status ring, the count in the serif face, and its words when there is room. */
    @Composable
    private fun RowScope.CountTile(context: Context, pill: CountsBar.Pill, stretch: Boolean, onClick: Action) {
        val look = look(pill.kind)
        val words = context.resources.getQuantityString(look.plural, pill.count, pill.count)
        val container = if (look.urgent) WidgetPalette.urgent else WidgetPalette.tile
        val content = WidgetPalette.text
        Row(
            (if (stretch) GlanceModifier.defaultWeight() else GlanceModifier)
                .fillMaxHeight()
                .background(container)
                .cornerRadius(WidgetTiles.InnerCorner)
                .semantics { contentDescription = words }
                .clickable(onClick)
                .padding(start = 10.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RingImage(context, StatusRing(RING_SEGMENTS, RING_SEGMENTS, null, look.ring), RING_SIZE, RingTints.single(content))
            Spacer(GlanceModifier.width(6.dp))
            Text(
                "${pill.count}",
                style = TextStyle(color = content, fontSize = 22.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            if (pill.label) {
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    look.label(context, pill.count),
                    style = TextStyle(color = content, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }

    /** Signed out, turned off, or nothing to count: one tile with a line of text that opens Sessions. */
    @Composable
    private fun RowScope.Message(text: String, onClick: Action) {
        Row(
            GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .background(WidgetPalette.tile)
                .cornerRadius(WidgetTiles.InnerCorner)
                .clickable(onClick)
                .padding(horizontal = WidgetTiles.Inset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = TextStyle(color = WidgetPalette.text, fontSize = 14.sp), maxLines = 2)
        }
    }

    private companion object {
        val RING_SIZE = 22.dp
        const val RING_SEGMENTS = 6

        // The widths the launcher can pick from; CountsBar decides what fits in each.
        val SIZES = setOf(110, 180, 250, 320, 400).map { DpSize(it.dp, 40.dp) }.toSet()
    }
}

class CountsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountsWidget()
}
