package to.wim.clauder.ui.tasks

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import to.wim.clauder.claudeai.ClaudeAiRefresh
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.LiveUpdate
import to.wim.clauder.tasks.MuteList
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.Review
import to.wim.clauder.tasks.SegmentBar
import to.wim.clauder.tasks.SessionBoard
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.TaskStatus
import to.wim.clauder.tasks.Usage
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.readableWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    app: ClauderApp,
    resumes: Int,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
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
            !claudeAiConnected -> EmptyState(
                icon = R.drawable.ic_key,
                title = stringResource(R.string.tasks_setup_title),
                body = stringResource(R.string.tasks_setup_body),
                actionLabel = stringResource(R.string.action_open_settings),
                onAction = onOpenSettings,
                modifier = inner,
            )
            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = inner.fillMaxSize(),
            ) {
                when {
                    sessions.isNotEmpty() -> SessionList(
                        sessions,
                        muted,
                        onUnmute = { list ->
                            scope.launch {
                                val after = MuteList.unmute(muted, list.key)
                                app.store.setMuted(after)
                                TaskNotifier.apply(app, list, sessions, after, app.store.current().notify)
                            }
                        },
                        onAction = onAction,
                    )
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
    onUnmute: (TaskList) -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
) {
    // The shown state depends on the time (a long silence makes a session idle), so re-read it
    // every minute.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val board = SessionBoard.board(sessions, now)
    // The Inactive section starts folded; the user opens it by tapping its header.
    var inactiveOpen by rememberSaveable { mutableStateOf(false) }
    // Sessions that have waited for you over a day sit folded at the end of Needs input.
    var waitingLongOpen by rememberSaveable { mutableStateOf(false) }
    val rows = SessionBoard.rows(
        board,
        inactiveOpen = inactiveOpen,
        compactRunning = true,
        foldWaitingLong = true,
        waitingLongOpen = waitingLongOpen,
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(rows, key = SessionBoard::key) { row ->
            when (row) {
                is SessionBoard.Row.RunningBar -> RunningBar(row.sessions, first = row == rows.first(), onAction = onAction)
                is SessionBoard.Row.StatusHeader -> StatusHeader(
                    row.status,
                    count = row.count,
                    open = row.open,
                    onToggle = { inactiveOpen = !row.open },
                    first = row == rows.first(),
                    modifier = Modifier.readableWidth(),
                )
                is SessionBoard.Row.WaitingLongHeader ->
                    WaitingLongHeader(row.count, row.open, onToggle = { waitingLongOpen = !row.open })
                is SessionBoard.Row.ProjectHeader -> ProjectHeader(row.group ?: stringResource(R.string.tasks_section_other))
                is SessionBoard.Row.Session ->
                    if (row.status == SessionBoard.Status.Inactive) {
                        InactiveRow(row.list, row.list.key in muted, onAction)
                    } else {
                        SessionCard(row.list, row.list.key in muted, onUnmute, onAction)
                    }
            }
        }
    }
}

/** The running sessions side by side in one bar that scrolls sideways: each one's title, what it
 * is doing now and its steps, so the sessions that wait for you get the room below. A tap opens
 * the session in the Claude app. */
@Composable
private fun RunningBar(sessions: List<TaskList>, first: Boolean, onAction: (TaskList, RowAction) -> Unit) {
    Column(Modifier.readableWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusHeader(SessionBoard.Status.Running, count = sessions.size, open = true, onToggle = {}, first = first)
        val glow = rememberGlowPhase()
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(sessions, key = { _, it -> it.key }) { index, list -> RunningItem(list, glow, index, onAction) }
        }
    }
}

@Composable
private fun RunningItem(list: TaskList, glow: State<Float>?, index: Int, onAction: (TaskList, RowAction) -> Unit) {
    val context = LocalContext.current
    val url = LiveUpdate.from(list)?.openUrl ?: LiveUpdate.CODE_URL
    var menu by rememberMenuState()
    // Sideways in a scrolling bar, so a long press (not a swipe) offers its actions.
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.width(RunningItemWidth),
    ) {
        RowMenu(list, menu, onDismiss = { menu = false }, onAction = onAction)
        Column(
            Modifier
                .rowGestures(list, onOpen = { ClaudeApp.open(context, url) }, onMenu = { menu = true }, onAction = onAction)
                .runningGlow(glow, index)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(list.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                list.current?.subject ?: list.summary ?: stringResource(stateLabelRes(list)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (list.items.isNotEmpty()) {
                SegmentedProgress(list)
                countsLabel(list)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private val RunningItemWidth = 240.dp

@StringRes
private fun statusTitleRes(status: SessionBoard.Status): Int = when (status) {
    SessionBoard.Status.NeedsInput -> R.string.tasks_section_needs_input
    SessionBoard.Status.Running -> R.string.tasks_section_running
    SessionBoard.Status.Inactive -> R.string.tasks_section_inactive
}

/** A status section's title in the serif face, with its count. Every section but the first is set
 * off by a line. Only Inactive folds: it gets a chevron and opens or closes on a tap. */
@Composable
private fun StatusHeader(
    status: SessionBoard.Status,
    count: Int,
    open: Boolean,
    onToggle: () -> Unit,
    first: Boolean,
    modifier: Modifier = Modifier,
) {
    val folds = status == SessionBoard.Status.Inactive
    Column(modifier) {
        if (!first) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(bottom = 4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (folds) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                .padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) { heading() },
        ) {
            Text(
                stringResource(statusTitleRes(status)),
                style = MaterialTheme.typography.headlineSmall,
                color = if (status == SessionBoard.Status.NeedsInput) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                "$count",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (folds) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = stringResource(if (open) R.string.section_expanded else R.string.section_collapsed),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f),
                )
            }
        }
    }
}

/** The fold at the end of Needs input for sessions that have waited over a day: a quieter line
 * than a section title, with the count and a chevron. A tap opens or closes it. */
@Composable
private fun WaitingLongHeader(count: Int, open: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .readableWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        Text(
            stringResource(R.string.tasks_waiting_long),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text("$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Icon(
            painterResource(R.drawable.ic_expand_more),
            contentDescription = stringResource(if (open) R.string.section_expanded else R.string.section_collapsed),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f),
        )
    }
}

/** A project's (or repository's) name above its sessions inside a status section. It doesn't fold. */
@Composable
private fun ProjectHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .readableWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics { heading() },
    )
}

/** An idle or finished session: its title and state, without the steps (its project is the header above). */
@Composable
private fun InactiveRow(list: TaskList, muted: Boolean, onAction: (TaskList, RowAction) -> Unit) {
    val context = LocalContext.current
    var menu by rememberMenuState()
    val url = LiveUpdate.from(list)?.openUrl ?: LiveUpdate.CODE_URL
    val line = listOfNotNull(
        stringResource(stateLabelRes(list)),
        countsLabel(list),
        usageLabel(list),
        stringResource(R.string.session_muted).takeIf { muted },
    ).joinToString(" · ")
    SwipeActions(list, MaterialTheme.shapes.medium, onAction, Modifier.readableWidth()) {
        RowMenu(list, menu, onDismiss = { menu = false }, onAction = onAction)
        ListItem(
            headlineContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (list.unread) UnreadDot(Modifier.padding(end = 8.dp))
                    Text(list.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            supportingContent = { Text(line) },
            trailingContent = {
                Icon(
                    painterResource(R.drawable.ic_open_in_new),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .rowGestures(list, onOpen = { ClaudeApp.open(context, url) }, onMenu = { menu = true }, onAction = onAction),
        )
    }
}

/** The pull request and its CI, a reminder, the tool Claude runs or what it changed, the model
 * and the cost, in one line. Shows nothing when there is none of these. */
@Composable
private fun SessionExtras(list: TaskList) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val update = LiveUpdate.from(list, now)
    val line = listOfNotNull(
        list.pr?.let { prLabel(it) },
        list.pr?.takeIf { it.state == PrState.Open }?.review?.let { reviewLabel(it) },
        list.run?.let { TaskNotifier.runText(context, it) },
        update?.holding?.takeIf { it != LiveUpdate.Holding.Ci && it != LiveUpdate.Holding.Run }?.let { TaskNotifier.holdingText(context, update) },
        list.doing?.takeIf { list.state == SessionState.Running }?.let { TaskNotifier.activityText(context, it) },
        list.work?.takeIf { list.state != SessionState.Running }?.let { TaskNotifier.receiptText(context, it) },
        TaskNotifier.modelText(context, list),
        usageLabel(list),
    )
    if (line.isNotEmpty()) {
        Text(
            line.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = if (list.pr?.ci == CiState.Failed || list.run?.state == CiState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The card's buttons at its end: Mark resolved when the session waits, then the page Claude
 * attached, the other pages the thread delivered, the pull request and the workflow run. They wrap onto a second line on narrow screens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionActions(list: TaskList, onAction: (TaskList, RowAction) -> Unit) {
    val context = LocalContext.current
    val resolve = list.state == SessionState.Waiting
    if (!resolve && list.link == null && list.pr == null && list.run == null && list.outputs.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Resolves the thread on claude.ai, as the Claude app's own Resolve does.
        if (resolve) {
            FilledTonalButton(onClick = { onAction(list, RowAction.Close) }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.action_resolve))
            }
        }
        list.link?.let { url ->
            OutlinedButton(onClick = { ClaudeApp.openAny(context, url) }) {
                Text(
                    list.linkTitle?.let { stringResource(R.string.action_open_named, it) } ?: stringResource(R.string.action_open_link),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // The rest of what the thread delivered (its outputs on claude.ai).
        list.outputs.take(MAX_OUTPUT_BUTTONS).forEach { output ->
            OutlinedButton(onClick = { ClaudeApp.openAny(context, output.url) }) {
                Text(
                    output.title?.let { stringResource(R.string.action_open_named, it) } ?: stringResource(R.string.action_open_link),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        list.pr?.let { pr ->
            OutlinedButton(onClick = { ClaudeApp.openAny(context, pr.url) }) {
                Text(stringResource(R.string.action_open_pr, pr.number), maxLines = 1)
            }
        }
        list.run?.takeIf { list.pr == null || list.link == null }?.let { run ->
            OutlinedButton(onClick = { ClaudeApp.openAny(context, run.url) }) {
                Text(stringResource(R.string.action_open_named, run.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private const val MAX_OUTPUT_BUTTONS = 3

@Composable
private fun reviewLabel(review: Review): String = stringResource(
    when (review) {
        Review.Approved -> R.string.pr_review_approved
        Review.ChangesRequested -> R.string.pr_review_changes
    },
)

@Composable
private fun prLabel(pr: PullRequest): String = when {
    pr.state == PrState.Merged -> stringResource(R.string.pr_merged, pr.number)
    pr.state == PrState.Closed -> stringResource(R.string.pr_closed, pr.number)
    pr.ci == CiState.Running -> stringResource(R.string.pr_ci_running, pr.number)
    pr.ci == CiState.Passed -> stringResource(R.string.pr_ci_passed, pr.number)
    pr.ci == CiState.Failed -> stringResource(R.string.pr_ci_failed, pr.number)
    else -> stringResource(R.string.pr_open, pr.number)
}

@Composable
private fun usageLabel(list: TaskList): String? =
    if (list.tokens > 0) stringResource(R.string.usage_line, Usage.tokens(list.tokens), Usage.dollars(list.cost)) else null

@Composable
private fun countsLabel(list: TaskList): String? = if (list.items.isEmpty()) {
    null // a thread only claude.ai reports: Clauder doesn't know its steps
} else {
    pluralStringResource(
        if (list.hasSteps) R.plurals.step_counts else R.plurals.notification_counts,
        list.items.size,
        list.doneCount,
        list.items.size,
    )
}

/** claude.ai's "not read yet": a small dot in the primary colour before the title. */
@Composable
private fun UnreadDot(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.unread_marker)
    Box(
        modifier
            .size(8.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun SessionCard(list: TaskList, muted: Boolean, onUnmute: (TaskList) -> Unit, onAction: (TaskList, RowAction) -> Unit) {
    val context = LocalContext.current
    val url = LiveUpdate.from(list)?.openUrl ?: LiveUpdate.CODE_URL
    var menu by rememberMenuState()
    SwipeActions(list, CardDefaults.shape, onAction, Modifier.readableWidth()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardDefaults.shape)
                .rowGestures(list, onOpen = { ClaudeApp.open(context, url) }, onMenu = { menu = true }, onAction = onAction),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            RowMenu(list, menu, onDismiss = { menu = false }, onAction = onAction)
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (list.unread) UnreadDot(Modifier.padding(end = 8.dp))
                    Text(
                        list.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painterResource(R.drawable.ic_open_in_new),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    listOfNotNull(stringResource(stateLabelRes(list)), countsLabel(list)).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (list.state == SessionState.Waiting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                list.need?.takeIf { list.state == SessionState.Waiting }?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge)
                }
                // Where the work stands after Claude's last turn, in one line.
                list.summary?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SessionExtras(list)
                if (list.items.isNotEmpty()) SegmentedProgress(list)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.items.forEach { TaskRow(it) }
                }
                if (list.hasSteps && list.tasks.isNotEmpty()) TaskDetails(list.tasks)
                if (muted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_notifications_off),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.session_muted),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onUnmute(list) }) { Text(stringResource(R.string.action_unmute)) }
                    }
                }
                SessionActions(list, onAction)
            }
        }
    }
}

/** One segment per step, like the notification. The empty segments use outlineVariant, which
 * stays visible on the card in dark mode, and the filled ones primary (at least 3:1 against both). */
@Composable
private fun SegmentedProgress(list: TaskList) {
    val bar = SegmentBar.of(list)
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(list.doneCount.toFloat(), 0f..maxOf(list.items.size, 1).toFloat(), maxOf(list.items.size, 1))
            },
    ) {
        repeat(bar.segments) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(if (index < bar.filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

/** Claude Code's own tasks under a project thread's steps, folded away by default. */
@Composable
private fun TaskDetails(tasks: List<TaskItem>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val done = tasks.count { it.status == TaskStatus.Completed }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(stringResource(R.string.tasks_toggle, done, tasks.size))
            Spacer(Modifier.width(4.dp))
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = stringResource(if (open) R.string.section_expanded else R.string.section_collapsed),
                modifier = Modifier.size(18.dp).rotate(if (open) 180f else 0f),
            )
        }
        if (open) tasks.forEach { TaskRow(it) }
    }
}

@Composable
private fun TaskRow(task: TaskItem) {
    val (icon, label, tint) = when (task.status) {
        TaskStatus.Completed -> Triple(R.drawable.ic_check_circle, R.string.task_done, MaterialTheme.colorScheme.primary)
        TaskStatus.InProgress -> Triple(R.drawable.ic_circle_active, R.string.task_in_progress, MaterialTheme.colorScheme.primary)
        TaskStatus.Pending -> Triple(R.drawable.ic_circle_outline, R.string.task_pending, MaterialTheme.colorScheme.outline)
    }
    Row(verticalAlignment = Alignment.Top) {
        Icon(painterResource(icon), contentDescription = stringResource(label), tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            task.subject,
            style = MaterialTheme.typography.bodyMedium,
            color = if (task.status == TaskStatus.Completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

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
