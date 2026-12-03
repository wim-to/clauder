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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import to.wim.clauder.tasks.Selection
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.readableWidth

/**
 * The Sessions tab: what waits for you first, then everything Claude is working on in one
 * panel, then what finished today, with older threads folded at the end. A tap on a thread opens
 * its details; the buttons at its end mark it read, resolve it or open it in the Claude app. A long
 * press starts a selection: then section headers and Select all pick rows to act on together.
 *
 * [resolveRequest] is a thread the details page asked to resolve: it goes through the same Undo
 * as a row's Resolve, then [onResolveHandled] clears it.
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
    val snackbar = remember { SnackbarHostState() }
    // Rows being resolved hide while their Undo shows.
    val actions = rememberRowActions(app, snackbar)
    val closing = actions.closing
    val onAction = actions.onAction
    val sessions = remember(remote, closing) { RowActions.hidden(RemoteThreads.rows(remote, includeInactive = true), closing) }
    // Resolved starts folded; a tap on its header opens it.
    var foldedOpen by rememberSaveable { mutableStateOf(false) }
    val rows = remember(sessions, foldedOpen) { SessionsLayout.rows(SessionsLayout.layout(sessions), foldedOpen) }
    val shown = remember(rows) { SessionsLayout.shownLists(rows) }
    val selection = rememberRowSelection(shown.map { it.key })
    val muted by app.store.muted.collectAsState(emptySet())
    val claudeAiConnected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    LaunchedEffect(resolveRequest) {
        val key = resolveRequest ?: return@LaunchedEffect
        sessions.firstOrNull { it.key == key }?.let { onAction(it, RowAction.Resolve) }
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
            if (selection.active) {
                SelectionTopBar(shown, selection, actions.onBulk)
                return@Scaffold
            }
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
                    sessions.isNotEmpty() -> SessionList(rows, muted, selection, onOpenThread, onAction, onToggleFolded = { foldedOpen = !foldedOpen })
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
    rows: List<SessionsLayout.Row>,
    muted: Set<String>,
    selection: RowSelection,
    onOpenThread: (String) -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
    onToggleFolded: () -> Unit,
) {
    // The "12 min. ago" depends on the time, so re-read it every minute.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val rowCtx = RowContext(selection, onOpenThread, onAction)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(rows, key = SessionsLayout::key, contentType = { it::class.simpleName }) { row ->
            when (row) {
                is SessionsLayout.Row.Header -> SectionHeader(
                    row,
                    first = row == rows.first(),
                    keys = SessionsLayout.sectionKeys(rows, row.section),
                    selection = selection,
                    onToggle = onToggleFolded,
                )
                is SessionsLayout.Row.WorkingPanel -> WorkingPanel(row.lists, muted, now, first = row == rows.first(), rowCtx)
                is SessionsLayout.Row.Thread -> if (row.section == SessionsLayout.Section.WaitingOnYou || row.section == SessionsLayout.Section.ReadyForReview) {
                    YourTurnRow(row.list, row.list.key in muted, now, rowCtx)
                } else {
                    QuietRow(row.list, row.list.key in muted, now, rowCtx)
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

/** A section's label with its count, in the sans face so the serif thread titles lead. Waiting on
 * you is in the primary colour, Failed in the error colour. Only Resolved folds: it gets a chevron
 * and opens or closes on a tap. While rows are selected, a section with rows shown ([keys]) gets a
 * checkbox, and a tap selects all its rows. */
@Composable
private fun SectionHeader(
    row: SessionsLayout.Row.Header,
    first: Boolean,
    keys: List<String>,
    selection: RowSelection,
    onToggle: () -> Unit,
) {
    val selecting = selection.active && keys.isNotEmpty()
    val folds = row.section == SessionsLayout.FOLDED && !selecting
    val color = when (row.section) {
        SessionsLayout.Section.WaitingOnYou -> MaterialTheme.colorScheme.primary
        SessionsLayout.Section.Failed -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .readableWidth()
            .padding(top = if (first) 0.dp else 12.dp)
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .then(
                when {
                    selecting -> Modifier.clickable(
                        role = Role.Checkbox,
                        onClickLabel = stringResource(R.string.select_section, stringResource(sectionLabelRes(row.section))),
                    ) { selection.toggleAll(keys) }
                    folds -> Modifier.clickable(role = Role.Button, onClick = onToggle)
                    else -> Modifier
                },
            )
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        if (selecting) SectionMark(Selection.state(selection.selected, keys), Modifier.padding(end = 8.dp))
        SectionLabel(stringResource(sectionLabelRes(row.section)), row.count, color, Modifier.weight(1f))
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

/** A thread that waits on you: its ring, title, what Claude asks in two lines, its status and
 * where it lives. */
@Composable
private fun YourTurnRow(list: TaskList, muted: Boolean, now: Long, ctx: RowContext) {
    val status = stringResource(statusLabelRes(list))
    ThreadRow(list, ctx, RingSize.Large) {
        TitleLine(list)
        (list.need ?: list.summary)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        MetaLine(list, listOfNotNull(status, list.group, relativeTime(list, now), list.pr?.let { prLabel(it) }, mutedLabel(muted)))
    }
}

/** Any other thread: its ring, title, status and when. */
@Composable
private fun QuietRow(list: TaskList, muted: Boolean, now: Long, ctx: RowContext) {
    ThreadRow(list, ctx, RingSize.Small) {
        TitleLine(list)
        MetaLine(
            list,
            listOfNotNull(stringResource(statusLabelRes(list)), list.pr?.let { prLabel(it) }, list.group, relativeTime(list, now), mutedLabel(muted)),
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
    ctx: RowContext,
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
        val keys = lists.map { it.key }
        val selection = ctx.selection
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (selection.active) {
                        Modifier.clickable(
                            role = Role.Checkbox,
                            onClickLabel = stringResource(R.string.select_section, stringResource(R.string.status_working)),
                        ) { selection.toggleAll(keys) }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp)
                .semantics(mergeDescendants = true) { heading() },
        ) {
            if (selection.active) SectionMark(Selection.state(selection.selected, keys), Modifier.padding(end = 8.dp))
            SectionLabel(stringResource(R.string.status_working), lists.size, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        lists.forEach { list ->
            val doing = list.current?.subject ?: list.summary ?: activityLine(list, now) ?: stringResource(statusLabelRes(list))
            ThreadRow(list, ctx, RingSize.Medium, background = MaterialTheme.colorScheme.surfaceContainerLow, horizontal = 4.dp) {
                TitleLine(list)
                Text(doing, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                MetaLine(list, listOfNotNull(stepLabel(list), list.group, list.pr?.let { prLabel(it) }, mutedLabel(list.key in muted)))
            }
        }
    }
}

private val PanelShape = RoundedCornerShape(24.dp)

/** What every thread row on the Sessions screen shares: the selection and what a tap or button does. */
private class RowContext(
    val selection: RowSelection,
    val onOpenThread: (String) -> Unit,
    val onAction: (TaskList, RowAction) -> Unit,
)

/**
 * The shared shape of a thread row: ring, [content], and its buttons (Mark as read, Resolve, open in
 * Claude). A tap opens the details page, a long press starts a selection. While one is going, a
 * checkbox takes the ring's place, the buttons step aside and a tap selects the row.
 */
@Composable
private fun ThreadRow(
    list: TaskList,
    ctx: RowContext,
    ring: androidx.compose.ui.unit.Dp,
    background: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    horizontal: androidx.compose.ui.unit.Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val selecting = ctx.selection.active
    val selected = list.key in ctx.selection.selected
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .readableWidth()
            .padding(horizontal = horizontal)
            .clip(MaterialTheme.shapes.large)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else background)
            .rowGestures(list, ctx.selection, onOpen = { ctx.onOpenThread(list.key) }, onAction = ctx.onAction)
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
    ) {
        if (selecting) {
            Box(Modifier.size(ring), contentAlignment = Alignment.Center) { SelectionMark(selected) }
        } else {
            StatusRingGlyph(list, ring, Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
        if (!selecting) {
            RowButtons(list, ctx.onAction)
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
