package to.wim.clauder.ui.tasks

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.readableWidth

/**
 * The Sessions tab: what waits for you first, then everything Claude is working on in one
 * panel, then what finished today, with older threads folded at the end. A tap on a thread opens
 * its details; the button at its end opens it in the Claude app.
 *
 * [resolveRequest] is a thread the details page asked to resolve: it goes through the same Undo
 * as a swipe, then [onResolveHandled] clears it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    app: ClauderApp,
    resumes: Int,
    onOpenSettings: () -> Unit,
    onOpenThread: (String) -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    resolveRequest: String? = null,
    onResolveHandled: () -> Unit = {},
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    // Rows being resolved hide while their Undo shows.
    var closing by remember { mutableStateOf(emptySet<String>()) }
    val sessions = remember(remote, closing) { RowActions.hidden(RemoteThreads.rows(remote), closing) }
    val muted by app.store.muted.collectAsState(emptySet())
    val claudeAiConnected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resolveFailed = stringResource(R.string.resolve_failed)
    val resolvedText = stringResource(R.string.resolved_done)
    val undoText = stringResource(R.string.action_undo)
    val markReadLocal = stringResource(R.string.mark_read_local_only)
    val onAction: (TaskList, RowAction) -> Unit = { list, action ->
        when (action) {
            RowAction.MarkRead -> scope.launch { if (!app.markRead(list)) snackbar.showSnackbar(markReadLocal) }
            RowAction.Close -> scope.launch {
                closing = closing + list.key
                // A new Undo replaces the one showing, which then goes ahead.
                snackbar.currentSnackbarData?.dismiss()
                val result = try {
                    snackbar.showSnackbar(resolvedText, actionLabel = undoText, duration = SnackbarDuration.Short)
                } catch (e: CancellationException) {
                    // The screen closed before the Undo timed out: resolve it anyway.
                    app.scope.launch { app.resolveThread(list.key) }
                    throw e
                }
                if (result == SnackbarResult.Dismissed && !app.resolveThread(list.key)) {
                    closing = closing - list.key
                    snackbar.showSnackbar(resolveFailed)
                } else {
                    closing = closing - list.key
                }
            }
        }
    }
    LaunchedEffect(resolveRequest) {
        val key = resolveRequest ?: return@LaunchedEffect
        sessions.firstOrNull { it.key == key }?.let { onAction(it, RowAction.Close) }
        onResolveHandled()
    }
    // Whether the first read since the screen opened has finished, so an empty answer can show as
    // an error instead of placeholders forever.
    var firstReadDone by rememberSaveable { mutableStateOf(false) }
    val refreshing by ClaudeAiRefresh.running.collectAsState()

    LaunchedEffect(resumes) {
        ClaudeAiRefresh.run(app, now = false)
        firstReadDone = true
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tasks_title)) },
                actions = {
                    if (claudeAiConnected) RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } }
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings_outlined), contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        val inner = Modifier.padding(padding)
        when {
            !claudeAiConnected -> SignInState(onSignIn, inner)
            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = inner.fillMaxSize(),
            ) {
                when {
                    sessions.isNotEmpty() -> SessionList(sessions, muted, onOpenThread, onAction)
                    remote == null && (!firstReadDone || refreshing) -> SessionsLoading()
                    remote == null -> EmptyState(
                        icon = R.drawable.ic_cloud_off,
                        title = stringResource(R.string.tasks_error_title),
                        body = stringResource(R.string.tasks_error_body),
                        actionLabel = stringResource(R.string.action_retry),
                        onAction = { scope.launch { ClaudeAiRefresh.run(app) } },
                    )
                    else -> EmptyState(
                        icon = R.drawable.ic_inbox,
                        title = stringResource(R.string.tasks_empty_title),
                        body = stringResource(R.string.tasks_empty_body),
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionList(
    sessions: List<TaskList>,
    muted: Set<String>,
    onOpenThread: (String) -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
) {
    // The shown state and the "12 min. ago" depend on the time, so re-read it every minute.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val startOfToday = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val layout = SessionsLayout.layout(sessions, now, startOfToday)
    // Older starts folded; a tap on its header opens it.
    var olderOpen by rememberSaveable { mutableStateOf(false) }
    val rows = SessionsLayout.rows(layout, olderOpen)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(rows, key = SessionsLayout::key, contentType = { it::class.simpleName }) { row ->
            when (row) {
                is SessionsLayout.Row.Header -> SectionHeader(row, first = row == rows.first(), onToggle = { olderOpen = !olderOpen })
                is SessionsLayout.Row.WorkingPanel -> WorkingPanel(row.lists, muted, now, first = row == rows.first(), onOpenThread, onAction)
                is SessionsLayout.Row.Thread -> if (row.section == SessionsLayout.Section.YourTurn) {
                    YourTurnRow(row.list, row.list.key in muted, now, onOpenThread, onAction)
                } else {
                    QuietRow(row.list, row.list.key in muted, now, onOpenThread, onAction)
                }
            }
        }
    }
}

/** Shown until Clauder is signed in to claude.ai: what it reads, the warning, and Sign in. */
@Composable
internal fun SignInState(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        icon = R.drawable.ic_key,
        title = stringResource(R.string.tasks_setup_title),
        body = stringResource(R.string.tasks_setup_body) + "\n\n" + stringResource(R.string.claude_ai_warning),
        actionLabel = stringResource(R.string.action_sign_in),
        onAction = onSignIn,
        modifier = modifier,
    )
}

private fun sectionTitle(section: SessionsLayout.Section): Int = when (section) {
    SessionsLayout.Section.YourTurn -> R.string.tasks_section_your_turn
    SessionsLayout.Section.Working -> R.string.tasks_section_working
    SessionsLayout.Section.Earlier -> R.string.tasks_section_earlier
    SessionsLayout.Section.Older -> R.string.tasks_section_older
}

/** A section's label with its count, in the sans face so the serif thread titles lead. Your turn
 * is in the primary colour. Only Older folds: it gets a chevron and opens or closes on a tap. */
@Composable
private fun SectionHeader(row: SessionsLayout.Row.Header, first: Boolean, onToggle: () -> Unit) {
    val folds = row.section == SessionsLayout.Section.Older
    val color = if (row.section == SessionsLayout.Section.YourTurn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .readableWidth()
            .padding(top = if (first) 0.dp else 12.dp)
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .then(if (folds) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        SectionLabel(stringResource(sectionTitle(row.section)), row.count, color, Modifier.weight(1f))
        if (folds) {
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = stringResource(if (row.open) R.string.section_expanded else R.string.section_collapsed),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp).rotate(if (row.open) 180f else 0f),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String, count: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = color)
        Spacer(Modifier.width(8.dp))
        Text("$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A thread that waits for you: its ring, title, what Claude asks in two lines and where it lives. */
@Composable
private fun YourTurnRow(list: TaskList, muted: Boolean, now: Long, onOpenThread: (String) -> Unit, onAction: (TaskList, RowAction) -> Unit) {
    val ask = when {
        list.stoppedByError -> stringResource(R.string.state_error)
        else -> list.need ?: list.summary ?: stringResource(stateLabelRes(list))
    }
    ThreadRow(list, onOpenThread, onAction, RingSize.Large) {
        TitleLine(list)
        Text(
            ask,
            style = MaterialTheme.typography.bodyMedium,
            color = if (list.stoppedByError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        MetaLine(list, listOfNotNull(list.group, relativeTime(list, now), list.pr?.let { prLabel(it) }, mutedLabel(muted)))
    }
}

/** A thread that finished or went quiet: its ring, title, state and when. */
@Composable
private fun QuietRow(list: TaskList, muted: Boolean, now: Long, onOpenThread: (String) -> Unit, onAction: (TaskList, RowAction) -> Unit) {
    ThreadRow(list, onOpenThread, onAction, RingSize.Small) {
        TitleLine(list)
        MetaLine(
            list,
            listOfNotNull(stringResource(stateLabelRes(list)), list.pr?.let { prLabel(it) }, list.group, relativeTime(list, now), mutedLabel(muted)),
        )
    }
}

/** Everything Claude is working on, in one panel with a slow glow behind it. */
@Composable
private fun WorkingPanel(
    lists: List<TaskList>,
    muted: Set<String>,
    now: Long,
    first: Boolean,
    onOpenThread: (String) -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
) {
    val glow = rememberGlowPhase()
    Column(
        Modifier
            .padding(top = if (first) 0.dp else 12.dp)
            .readableWidth()
            .clip(PanelShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .runningGlow(glow, 0)
            .padding(vertical = 8.dp),
    ) {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp).semantics(mergeDescendants = true) { heading() }, contentAlignment = Alignment.CenterStart) {
            SectionLabel(stringResource(R.string.tasks_section_working), lists.size, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        lists.forEach { list ->
            val doing = list.current?.subject ?: list.summary ?: activityLine(list, now) ?: stringResource(stateLabelRes(list))
            ThreadRow(list, onOpenThread, onAction, RingSize.Medium, background = MaterialTheme.colorScheme.surfaceContainerLow, horizontal = 4.dp) {
                TitleLine(list)
                Text(doing, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                MetaLine(list, listOfNotNull(stepLabel(list), list.group, list.pr?.let { prLabel(it) }, mutedLabel(list.key in muted)))
            }
        }
    }
}

private val PanelShape = RoundedCornerShape(24.dp)

/**
 * The shared shape of a thread row: ring, [content] and the open-in-Claude button. A tap opens
 * the details page, a swipe or long press its actions.
 */
@Composable
private fun ThreadRow(
    list: TaskList,
    onOpenThread: (String) -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
    ring: androidx.compose.ui.unit.Dp,
    background: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    horizontal: androidx.compose.ui.unit.Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    var menu by rememberMenuState()
    SwipeActions(list, MaterialTheme.shapes.large, onAction, Modifier.readableWidth().padding(horizontal = horizontal)) {
        RowMenu(list, menu, onDismiss = { menu = false }, onAction = onAction)
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(background)
                .rowGestures(list, onOpen = { onOpenThread(list.key) }, onMenu = { menu = true }, onAction = onAction)
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        ) {
            StatusRingGlyph(list, ring, Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
            OpenInClaudeButton(list)
        }
    }
}

/** Opens the thread in the Claude app, from the end of every row. */
@Composable
internal fun OpenInClaudeButton(list: TaskList) {
    val context = LocalContext.current
    IconButton(onClick = { ClaudeApp.open(context, openUrl(list)) }) {
        Icon(
            painterResource(R.drawable.ic_open_in_new),
            contentDescription = stringResource(R.string.session_open),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The serif title, bolder while claude.ai says it is unread, with the unread dot after it. */
@Composable
private fun TitleLine(list: TaskList) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            list.title,
            style = if (list.unread) rowTitleStyle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) else rowTitleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (list.unread) UnreadDot(Modifier.padding(start = 8.dp))
    }
}

/** Small parts joined by dots; in the error colour when the pull request's checks failed. */
@Composable
private fun MetaLine(list: TaskList, parts: List<String>) {
    if (parts.isEmpty()) return
    Text(
        parts.joinToString(" · "),
        style = MaterialTheme.typography.labelMedium,
        color = if (failed(list)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun mutedLabel(muted: Boolean): String? = if (muted) stringResource(R.string.session_muted) else null

/** Reads claude.ai now. While a read runs, a small spinner takes the icon's place. */
@Composable
internal fun RefreshButton(refreshing: Boolean, onRefresh: () -> Unit) {
    IconButton(onClick = onRefresh, enabled = !refreshing) {
        if (refreshing) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.action_refresh))
        }
    }
}

/** Placeholders shaped like session cards while claude.ai is read for the first time. Screen
 * readers hear one "Loading…". With animations off they stay still. */
@Composable
internal fun SessionsLoading(rows: Int = 3) {
    val label = stringResource(R.string.loading)
    val alpha = placeholderAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
            .clearAndSetSemantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(rows) {
            Column(
                Modifier
                    .readableWidth()
                    .clip(CardDefaults.shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlaceholderLine(0.6f, 22.dp, alpha)
                PlaceholderLine(0.35f, 14.dp, alpha)
                PlaceholderLine(1f, 6.dp, alpha)
            }
        }
    }
}

@Composable
private fun PlaceholderLine(fraction: Float, height: androidx.compose.ui.unit.Dp, alpha: Float) {
    Box(
        Modifier
            .fillMaxWidth(fraction)
            .height(height)
            .graphicsLayer { this.alpha = alpha }
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

/** A slow fade between 0.5 and 1 for placeholders; 1 when the user turned animations off. */
@Composable
private fun placeholderAlpha(): Float {
    val context = LocalContext.current
    val reduced = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    if (reduced) return 1f
    val pulse by rememberInfiniteTransition(label = "placeholder").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "placeholderAlpha",
    )
    return pulse
}
