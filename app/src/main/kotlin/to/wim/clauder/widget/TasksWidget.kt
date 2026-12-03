package to.wim.clauder.widget

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.ui.graphics.toArgb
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
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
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
        val firstSettings = store.current()
        val firstMuted = store.muted.first()
        val firstRemote = app.claudeAiLogin.snapshot.first()
        val firstClaudeAi = app.claudeAiLogin.isConnected.first()
        provideContent {
            // Read inside the content, so a widget that is already showing follows every change.
            val settings by store.settings.collectAsState(firstSettings)
            val muted by store.muted.collectAsState(firstMuted)
            // claude.ai's last read, when signed in there.
            val remote by app.claudeAiLogin.snapshot.collectAsState(firstRemote)
            val sessions = RemoteThreads.rows(remote)
            val connected by app.claudeAiLogin.isConnected.collectAsState(firstClaudeAi)
            val now = System.currentTimeMillis()
            val (finished, active) = SessionBoard.sort(sessions).partition { SessionBoard.isInactive(it) }
            val refreshing by ClaudeAiRefresh.running.collectAsState()
            val colors = widgetColors(settings.dynamicColor)
            if (colors != null) {
                GlanceTheme(colors = colors) { Content(connected, active, finished, muted, refreshing, widgetSurfaces(dynamic = false)) }
            } else {
                GlanceTheme { Content(connected, active, finished, muted, refreshing, widgetSurfaces(dynamic = true)) }
            }
        }
    }

    // Text sizes follow Material's type scale, as in the app: Title Large (22sp, serif) for the
    // title, Title Medium (16sp, serif) for thread titles, Title Small (14sp) for section labels,
    // Body Medium (14sp) and Body Small (12sp) for the lines under them.

    @Composable
    private fun Content(
        connected: Boolean,
        active: List<TaskList>,
        finished: List<TaskList>,
        muted: Set<String>,
        refreshing: Boolean,
        surfaces: WidgetSurfaces,
    ) {
        val context = LocalContext.current
        val now = System.currentTimeMillis()
        Column(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(surfaces.page)
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            // Header: the title in the serif face with what Claude is doing overall under it, a
            // New note button and a refresh button that reads claude.ai now.
            Row(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    GlanceModifier.defaultWeight().padding(start = 4.dp).clickable(actionStartActivity<MainActivity>()),
                ) {
                    Text(
                        context.getString(R.string.widget_tasks_title),
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 22.sp, fontFamily = FontFamily.Serif),
                        maxLines = 1,
                    )
                    if (connected) {
                        Text(
                            TaskNotifier.summaryText(context, Summary.from(active + finished, muted, now)),
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                }
                Image(
                    ImageProvider(R.drawable.ic_edit),
                    contentDescription = context.getString(R.string.notes_new),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(48.dp).padding(12.dp).cornerRadius(24.dp)
                        .clickable(startIntent(AppShortcuts.intent(context, AppLaunch.ACTION_NEW_NOTE))),
                )
                if (connected) {
                    Box(GlanceModifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (refreshing) {
                            CircularProgressIndicator(GlanceModifier.size(24.dp), color = GlanceTheme.colors.onSurfaceVariant)
                        } else {
                            Image(
                                ImageProvider(R.drawable.ic_refresh),
                                contentDescription = context.getString(R.string.action_refresh),
                                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                                modifier = GlanceModifier.size(48.dp).padding(12.dp).cornerRadius(24.dp)
                                    .clickable(actionRunCallback<RefreshAction>()),
                            )
                        }
                    }
                }
            }
            // The app's sections for what is open: Waiting on you, Ready for review and Working
            // (in one panel). Failed, idle and resolved threads stay in the app.
            val layout = SessionsLayout.layout(active)
            val waiting = layout.of(SessionsLayout.Section.WaitingOnYou)
            val review = layout.of(SessionsLayout.Section.ReadyForReview)
            val working = layout.of(SessionsLayout.Section.Working)
            when {
                !connected -> Message(context.getString(R.string.tasks_setup_title), surfaces)
                waiting.isEmpty() && review.isEmpty() && working.isEmpty() -> Message(context.getString(R.string.tasks_empty_title), surfaces)
                else -> LazyColumn {
                    if (waiting.isNotEmpty()) {
                        item(itemId = 1L) { SectionLabel(context.getString(R.string.section_waiting_on_you), waiting.size, GlanceTheme.colors.primary) }
                        items(waiting, itemId = { it.key.hashCode().toLong() }) { YourTurnRow(context, it, it.key in muted, now, surfaces) }
                    }
                    if (working.isNotEmpty()) {
                        item(itemId = 2L) { SectionLabel(context.getString(R.string.status_working), working.size, GlanceTheme.colors.onSurfaceVariant) }
                        item(itemId = 3L) { WorkingPanel(context, working, muted, surfaces) }
                    }
                    if (review.isNotEmpty()) {
                        item(itemId = 4L) { SectionLabel(context.getString(R.string.status_ready_for_review), review.size, GlanceTheme.colors.onSurfaceVariant) }
                        items(review, itemId = { it.key.hashCode().toLong() }) { YourTurnRow(context, it, it.key in muted, now, surfaces) }
                    }
                }
            }
        }
    }

    /** A section's label with its count, in the sans face like the app; Your turn in primary. */
    @Composable
    private fun SectionLabel(title: String, count: Int, color: ColorProvider) {
        Row(GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = TextStyle(color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            Spacer(GlanceModifier.width(8.dp))
            Text("$count", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
    }

    @Composable
    private fun Message(text: String, surfaces: WidgetSurfaces) {
        Box(
            GlanceModifier
                .fillMaxSize()
                .background(surfaces.card)
                .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                .clickable(actionStartActivity<MainActivity>()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center),
                modifier = GlanceModifier.padding(16.dp),
            )
        }
    }

    private fun openAction(context: Context, list: TaskList) =
        startIntent(ClaudeApp.openIntent(context, LiveUpdate.openUrl(list)))

    /** The thread's status ring, drawn in the widget's own colours. */
    @Composable
    private fun Ring(context: Context, list: TaskList, size: Dp) {
        val colors = RingColors(
            primary = GlanceTheme.colors.primary.getColor(context).toArgb(),
            idle = GlanceTheme.colors.outline.getColor(context).toArgb(),
            track = GlanceTheme.colors.surfaceVariant.getColor(context).toArgb(),
            error = GlanceTheme.colors.error.getColor(context).toArgb(),
        )
        val px = (size.value * context.resources.displayMetrics.density).toInt()
        Image(
            ImageProvider(RingBitmap.draw(StatusRing.of(list), px, colors)),
            contentDescription = null,
            modifier = GlanceModifier.size(size),
        )
    }

    private fun title(list: TaskList) = if (list.unread) list.title + " ●" else list.title

    /** A thread that waits for you, as in the app: ring, serif title, what Claude asks and where. */
    @Composable
    private fun YourTurnRow(context: Context, list: TaskList, muted: Boolean, now: Long, surfaces: WidgetSurfaces) {
        val ask = list.need ?: list.summary ?: context.getString(statusLabelRes(list))
        val meta = listOfNotNull(
            context.getString(statusLabelRes(list)).takeIf { it != ask },
            list.group,
            relativeTime(list, now),
            context.getString(R.string.session_muted).takeIf { muted },
        ).joinToString(" · ")
        Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .background(surfaces.card)
                    .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                    .padding(12.dp)
                    .clickable(openAction(context, list)),
            ) {
                Ring(context, list, 32.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(title(list), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontFamily = FontFamily.Serif), maxLines = 1)
                    Text(
                        ask,
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp),
                        maxLines = 2,
                    )
                    if (meta.isNotEmpty()) {
                        Text(meta, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                    }
                }
            }
        }
    }

    /** Every working thread in one panel: ring, title, the step it is on and "Step x of y". */
    @Composable
    private fun WorkingPanel(context: Context, lists: List<TaskList>, muted: Set<String>, surfaces: WidgetSurfaces) {
        Column(
            GlanceModifier
                .fillMaxWidth()
                .background(surfaces.card)
                .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                .padding(vertical = 4.dp),
        ) {
            lists.forEach { list ->
                val step = if (list.items.isEmpty()) {
                    null
                } else {
                    val index = list.items.indexOfFirst { it.status == TaskStatus.InProgress }.takeIf { it >= 0 } ?: list.doneCount
                    context.getString(R.string.step_of, minOf(index + 1, list.items.size), list.items.size)
                }
                val meta = listOfNotNull(step, list.group, context.getString(R.string.session_muted).takeIf { list.key in muted }).joinToString(" · ")
                Row(
                    GlanceModifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clickable(openAction(context, list)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ring(context, list, 28.dp)
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        Text(title(list), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontFamily = FontFamily.Serif), maxLines = 1)
                        Text(
                            list.current?.subject ?: list.summary ?: context.getString(statusLabelRes(list)),
                            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp),
                            maxLines = 1,
                        )
                        if (meta.isNotEmpty()) {
                            Text(meta, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** "12 min. ago", as in the app. */
internal fun relativeTime(list: TaskList, now: Long): String? = list.updatedMillis()?.let {
    DateUtils.getRelativeTimeSpanString(minOf(it, now), now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}
