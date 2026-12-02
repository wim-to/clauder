package to.wim.clauder.widget

import android.content.Context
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
import androidx.glance.layout.fillMaxHeight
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
import to.wim.clauder.tasks.LiveUpdate
import to.wim.clauder.tasks.SegmentBar
import to.wim.clauder.tasks.SessionBoard
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.Summary
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.tasks.stateLabelRes

/** Home screen widget: the sessions that need input or are running, by project, with their progress. */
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
            val (finished, active) = SessionBoard.sort(sessions).map { it.shown(now) }.partition { SessionBoard.isInactive(it) }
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
    // title, Title Medium (16sp) for section and session titles, Title Small (14sp) for projects,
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
            // Header: the title in the serif face with what Claude is doing overall under it, and
            // a refresh button that reads claude.ai now.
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
            // Needs input first, then Running, each grouped by project like the app. Running
            // sessions are compact rows, so what waits for you keeps the room. Idle and finished
            // sessions stay in the app.
            val rows = SessionBoard.rows(SessionBoard.board(active, now), inactiveOpen = false, withInactive = false)
            when {
                !connected -> Message(context.getString(R.string.tasks_setup_title), surfaces)
                rows.isEmpty() -> Message(context.getString(R.string.tasks_empty_title), surfaces)
                else -> LazyColumn {
                    items(rows, itemId = { SessionBoard.key(it).hashCode().toLong() }) { row ->
                        when (row) {
                            is SessionBoard.Row.StatusHeader -> StatusHeader(context, row)
                            is SessionBoard.Row.ProjectHeader -> ProjectHeader(row.group ?: context.getString(R.string.tasks_section_other))
                            is SessionBoard.Row.Session ->
                                if (row.status == SessionBoard.Status.Running) {
                                    RunningRow(context, row.list, row.list.key in muted, surfaces)
                                } else {
                                    Session(context, row.list, row.list.key in muted, surfaces)
                                }
                            is SessionBoard.Row.RunningBar, is SessionBoard.Row.WaitingLongHeader -> Unit
                        }
                    }
                }
            }
        }
    }

    /** "Needs input" or "Running" with a count, in the serif face like the app's section titles. */
    @Composable
    private fun StatusHeader(context: Context, row: SessionBoard.Row.StatusHeader) {
        val title = context.getString(
            if (row.status == SessionBoard.Status.NeedsInput) R.string.tasks_section_needs_input else R.string.tasks_section_running,
        )
        Row(GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = TextStyle(
                    color = if (row.status == SessionBoard.Status.NeedsInput) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Serif,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Text("${row.count}", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
    }

    /** A project's name above its sessions; it doesn't fold. */
    @Composable
    private fun ProjectHeader(text: String) {
        Text(
            text,
            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            modifier = GlanceModifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
    }

    /** One segment per step, like the app and the notification. */
    @Composable
    private fun Segments(bar: SegmentBar) {
        Row(GlanceModifier.fillMaxWidth().height(6.dp)) {
            repeat(bar.segments) { index ->
                Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp)) {
                    Box(
                        GlanceModifier
                            .fillMaxSize()
                            .cornerRadius(2.dp)
                            .background(if (index < bar.filled) GlanceTheme.colors.primary else GlanceTheme.colors.outline),
                    ) {}
                }
            }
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

    private fun countsLine(context: Context, list: TaskList, muted: Boolean): String {
        // A thread only claude.ai knows has no steps to count.
        val counts = if (list.items.isEmpty()) {
            null
        } else {
            context.resources.getQuantityString(
                if (list.hasSteps) R.plurals.step_counts else R.plurals.notification_counts,
                list.items.size,
                list.doneCount,
                list.items.size,
            )
        }
        return listOfNotNull(context.getString(stateLabelRes(list)), counts, context.getString(R.string.session_muted).takeIf { muted })
            .joinToString(" · ")
    }

    private fun openAction(context: Context, list: TaskList) =
        startIntent(ClaudeApp.openIntent(context, LiveUpdate.from(list)?.openUrl ?: ClaudeApp.safeUrl(list.url) ?: LiveUpdate.CODE_URL))

    /** A session that waits for you, as a card like the app's: title, the state in the primary
     * colour, what Claude asks (or its summary) and the steps. */
    @Composable
    private fun Session(context: Context, list: TaskList, muted: Boolean, surfaces: WidgetSurfaces) {
        val waiting = list.state == SessionState.Waiting
        Column(GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Column(
                GlanceModifier
                    .fillMaxWidth()
                    .background(surfaces.card)
                    .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clickable(openAction(context, list)),
            ) {
                Text(
                    if (list.unread) "● " + list.title else list.title,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    countsLine(context, list, muted),
                    style = TextStyle(
                        color = if (waiting) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                // While waiting, what Claude asks matters more than the step it's on; after a turn,
                // its summary says more than the step.
                val detail = list.need?.takeIf { waiting } ?: list.summary
                (detail ?: list.current?.subject)?.let {
                    Spacer(GlanceModifier.height(4.dp))
                    Text(
                        it,
                        style = TextStyle(color = if (detail != null) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                        maxLines = if (detail != null) 2 else 1,
                    )
                }
                if (list.items.isNotEmpty()) {
                    Spacer(GlanceModifier.height(8.dp))
                    Segments(SegmentBar.of(list, SegmentBar.WIDGET_MAX))
                }
            }
        }
    }

    /** A running session in two lines, like a card in the app's Running strip: title, then what
     * it is doing now (or its state and step count), with the steps under it. */
    @Composable
    private fun RunningRow(context: Context, list: TaskList, muted: Boolean, surfaces: WidgetSurfaces) {
        Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Column(
                GlanceModifier
                    .fillMaxWidth()
                    .background(surfaces.card)
                    .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable(openAction(context, list)),
            ) {
                Text(
                    if (list.unread) "● " + list.title else list.title,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    list.current?.subject ?: list.summary ?: countsLine(context, list, muted),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                    maxLines = 1,
                )
                if (list.items.isNotEmpty()) {
                    Spacer(GlanceModifier.height(6.dp))
                    Segments(SegmentBar.of(list, SegmentBar.WIDGET_MAX))
                }
            }
        }
    }
}


class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}
