package to.wim.clauder.widget

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.ui.unit.Dp
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.size
import to.wim.clauder.claudeai.ClaudeAiRefresh
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.actionStartActivity as startIntent
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.flow.first
import to.wim.clauder.ClauderApp
import to.wim.clauder.MainActivity
import to.wim.clauder.R
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.shortcuts.AppShortcuts
import to.wim.clauder.tasks.LiveUpdate
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.tasks.StatusRing
import to.wim.clauder.tasks.TaskStatus
import to.wim.clauder.tasks.SessionBoard
import to.wim.clauder.tasks.Summary
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.tasks.statusLabelRes

/** Home screen widget: the threads that wait for you, then the ones Claude is working on, each with its status ring. */
class TasksWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as ClauderApp
        val store = app.store
        val firstMuted = store.muted.first()
        val firstRemote = app.claudeAiLogin.snapshot.first()
        val firstClaudeAi = app.claudeAiLogin.isConnected.first()
        provideContent {
            // Read inside the content, so a widget that is already showing follows every change.
            val muted by store.muted.collectAsState(firstMuted)
            // claude.ai's last read, when signed in there.
            val remote by app.claudeAiLogin.snapshot.collectAsState(firstRemote)
            val sessions = RemoteThreads.rows(remote)
            val connected by app.claudeAiLogin.isConnected.collectAsState(firstClaudeAi)
            val now = System.currentTimeMillis()
            val (finished, active) = SessionBoard.sort(sessions).partition { SessionBoard.isInactive(it) }
            val refreshing by ClaudeAiRefresh.running.collectAsState()
            GlanceTheme { Content(connected, active, finished, muted, refreshing) }
        }
    }

    // Text sizes follow Material's type scale, as in the app: Title Large (22sp, serif) for the
    // title, Title Medium (16sp, serif) for thread titles, Label Large (14sp) for section labels,
    // Body Medium (14sp) and Body Small (12sp) for the lines under them. Titles are bold: a widget
    // has no semi-bold.

    @Composable
    private fun Content(
        connected: Boolean,
        active: List<TaskList>,
        finished: List<TaskList>,
        muted: Set<String>,
        refreshing: Boolean,
    ) {
        val context = LocalContext.current
        val now = System.currentTimeMillis()
        Column(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(WidgetPalette.page)
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(WidgetTiles.Padding),
        ) {
            // Header: the title in the serif face with what Claude is doing overall under it, a
            // New note button and a refresh button that reads claude.ai now, round like the app's.
            Row(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    GlanceModifier.defaultWeight().padding(start = WidgetTiles.Inset, end = 8.dp).clickable(actionStartActivity<MainActivity>()),
                ) {
                    Text(
                        context.getString(R.string.widget_tasks_title),
                        style = TextStyle(color = WidgetPalette.text, fontSize = 22.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    if (connected) {
                        Text(
                            TaskNotifier.summaryText(context, Summary.from(active + finished, muted, now)),
                            style = TextStyle(color = WidgetPalette.secondaryText, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                }
                RoundIconButton(
                    R.drawable.ic_edit,
                    context.getString(R.string.notes_new),
                    WidgetPalette.tile,
                    WidgetPalette.text,
                    startIntent(AppShortcuts.intent(context, AppLaunch.ACTION_NEW_NOTE)),
                )
                if (connected) {
                    Spacer(GlanceModifier.width(4.dp))
                    if (refreshing) {
                        Box(
                            GlanceModifier.size(WidgetTiles.Touch).background(WidgetPalette.tile).cornerRadius(WidgetTiles.Touch / 2),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(GlanceModifier.size(24.dp), color = WidgetPalette.text)
                        }
                    } else {
                        RoundIconButton(
                            R.drawable.ic_refresh,
                            context.getString(R.string.action_refresh),
                            WidgetPalette.tile,
                            WidgetPalette.text,
                            actionRunCallback<RefreshAction>(),
                        )
                    }
                }
            }
            // The app's sections for what is open: Waiting on you, Working and Ready for review,
            // each a group of tiles. Failed, idle and resolved threads stay in the app.
            val layout = SessionsLayout.layout(active)
            val waiting = layout.of(SessionsLayout.Section.WaitingOnYou)
            val review = layout.of(SessionsLayout.Section.ReadyForReview)
            val working = layout.of(SessionsLayout.Section.Working)
            when {
                !connected -> Message(context.getString(R.string.tasks_setup_title))
                waiting.isEmpty() && review.isEmpty() && working.isEmpty() -> Message(context.getString(R.string.tasks_empty_title))
                // A section is one item of the list (its label, then its group), so the group can
                // round its outer corners around all of its tiles.
                else -> LazyColumn {
                    if (waiting.isNotEmpty()) {
                        item(itemId = ITEM_WAITING) {
                            Section(context.getString(R.string.section_waiting_on_you), waiting.size, WidgetPalette.accent(context), first = true) {
                                TileGroup(waiting, WidgetPalette.tile, { openAction(context, it) }) { YourTurnTile(context, it, it.key in muted, now) }
                            }
                        }
                    }
                    if (working.isNotEmpty()) {
                        item(itemId = ITEM_WORKING) {
                            Section(context.getString(R.string.status_working), working.size, WidgetPalette.secondaryText, first = waiting.isEmpty()) {
                                TileGroup(working, WidgetPalette.tile, { openAction(context, it) }) { WorkingTile(context, it, it.key in muted) }
                            }
                        }
                    }
                    if (review.isNotEmpty()) {
                        item(itemId = ITEM_REVIEW) {
                            Section(
                                context.getString(R.string.status_ready_for_review),
                                review.size,
                                WidgetPalette.secondaryText,
                                first = waiting.isEmpty() && working.isEmpty(),
                            ) {
                                TileGroup(review, WidgetPalette.tile, { openAction(context, it) }) { YourTurnTile(context, it, it.key in muted, now) }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * A section: its label with its count, in the sans face like the app (Waiting on you in the
     * primary colour, on the widget's background where it meets WCAG AA), then its group of
     * tiles. The label starts where the content of the tiles starts.
     */
    @Composable
    private fun Section(title: String, count: Int, color: ColorProvider, first: Boolean, group: @Composable () -> Unit) {
        Column(GlanceModifier.fillMaxWidth()) {
            Row(
                GlanceModifier.fillMaxWidth().padding(start = WidgetTiles.Inset, end = WidgetTiles.Inset, top = if (first) 4.dp else 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = TextStyle(color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Spacer(GlanceModifier.width(8.dp))
                Text("$count", style = TextStyle(color = WidgetPalette.secondaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            }
            group()
        }
    }

    /** Signed out, or nothing open: one tile that fills the widget and opens the app. */
    @Composable
    private fun Message(text: String) {
        Box(
            GlanceModifier
                .fillMaxSize()
                .background(WidgetPalette.tile)
                .cornerRadius(WidgetTiles.OuterCorner)
                .clickable(actionStartActivity<MainActivity>()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                style = TextStyle(color = WidgetPalette.text, fontSize = 14.sp, textAlign = TextAlign.Center),
                modifier = GlanceModifier.padding(16.dp),
            )
        }
    }

    private fun openAction(context: Context, list: TaskList) =
        startIntent(ClaudeApp.openIntent(context, LiveUpdate.openUrl(list)))

    /** The thread's status ring, in the widget's own colours. */
    @Composable
    private fun Ring(context: Context, list: TaskList, size: Dp) = RingImage(context, StatusRing.of(list), size, RingTints.themed(context))

    private fun title(list: TaskList) = if (list.unread) list.title + " ●" else list.title

    /** A thread that waits for you, as in the app: ring, serif title, what Claude asks and where. */
    @Composable
    private fun RowScope.YourTurnTile(context: Context, list: TaskList, muted: Boolean, now: Long) {
        val ask = list.need ?: list.summary ?: context.getString(statusLabelRes(list))
        val meta = listOfNotNull(
            context.getString(statusLabelRes(list)).takeIf { it != ask },
            list.group,
            relativeTime(list, now),
            context.getString(R.string.session_muted).takeIf { muted },
        ).joinToString(" · ")
        Ring(context, list, 32.dp)
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(
                title(list),
                style = TextStyle(color = WidgetPalette.text, fontSize = 16.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(ask, style = TextStyle(color = WidgetPalette.text, fontSize = 14.sp), maxLines = 2)
            if (meta.isNotEmpty()) {
                Text(meta, style = TextStyle(color = WidgetPalette.secondaryText, fontSize = 12.sp), maxLines = 1)
            }
        }
    }

    /** A working thread: ring, title, the step it is on and "Step x of y". */
    @Composable
    private fun RowScope.WorkingTile(context: Context, list: TaskList, muted: Boolean) {
        val step = if (list.items.isEmpty()) {
            null
        } else {
            val index = list.items.indexOfFirst { it.status == TaskStatus.InProgress }.takeIf { it >= 0 } ?: list.doneCount
            context.getString(R.string.step_of, minOf(index + 1, list.items.size), list.items.size)
        }
        val meta = listOfNotNull(step, list.group, context.getString(R.string.session_muted).takeIf { muted }).joinToString(" · ")
        Ring(context, list, 32.dp)
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(
                title(list),
                style = TextStyle(color = WidgetPalette.text, fontSize = 16.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                list.current?.subject ?: list.summary ?: context.getString(statusLabelRes(list)),
                style = TextStyle(color = WidgetPalette.text, fontSize = 14.sp),
                maxLines = 1,
            )
            if (meta.isNotEmpty()) {
                Text(meta, style = TextStyle(color = WidgetPalette.secondaryText, fontSize = 12.sp), maxLines = 1)
            }
        }
    }

    private companion object {
        // One list item per section.
        const val ITEM_WAITING = 1L
        const val ITEM_WORKING = 2L
        const val ITEM_REVIEW = 3L
    }
}

/** "12 min. ago", as in the app. */
internal fun relativeTime(list: TaskList, now: Long): String? = list.updatedMillis()?.let {
    DateUtils.getRelativeTimeSpanString(minOf(it, now), now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}
