package to.wim.clauder.ui.tasks

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.ProjectChat
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.GitHubIssues
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.ReadState
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.LoadingShape
import to.wim.clauder.ui.theme.RefreshBox
import to.wim.clauder.ui.theme.RoundIconButton
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.TileDefaults
import to.wim.clauder.ui.theme.readableWidth
import to.wim.clauder.ui.theme.rememberReducedMotion
import to.wim.clauder.ui.theme.tilePosition

/** What the list shows besides its rows: whether Clauder is signed in, and how the last read went. */
internal data class ListStatus(
    val connected: Boolean = true,
    val needsSignIn: Boolean = false,
    /** claude.ai was read at least once, now or before the app last stopped. */
    val read: Boolean = true,
    /** The read started when the app opened has finished, so a missing answer shows as an error. */
    val firstReadDone: Boolean = true,
    val refreshing: Boolean = false,
    /** The read started when the app opened failed, and the screen hasn't said so yet. */
    val openingFailed: Boolean = false,
)

/** Everything a tap on the list can do. */
internal class ListActions(
    /** For work that goes on when the screen closes. */
    val outlives: CoroutineScope,
    val resolve: suspend (String) -> Boolean,
    val reopen: suspend (String) -> Boolean,
    val markRead: suspend (String) -> Unit,
    val mute: suspend (String, Boolean) -> Unit,
    /** Reads claude.ai now; false when it couldn't be read. */
    val refresh: suspend () -> Boolean,
    val openSettings: () -> Unit,
    val signIn: () -> Unit,
    /** [ListStatus.openingFailed] was said. */
    val openingFailureTold: () -> Unit = {},
)

/** The app's one screen with claude.ai's threads in it: see [TaskListContent]. */
@Composable
fun TaskListScreen(
    app: ClauderApp,
    firstReadDone: Boolean,
    openingFailed: Boolean,
    onOpeningFailureTold: () -> Unit,
    newIssueButton: Boolean,
    filter: String?,
    onFilter: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    onSignIn: () -> Unit,
) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val lists = remember(remote) { RemoteThreads.rows(remote, includeInactive = true) }
    val projects = remember(remote) { ProjectOverview.projects(remote) }
    val muted by app.store.muted.collectAsState(emptySet())
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val needsSignIn by app.claudeAiLogin.needsSignIn.collectAsState(initial = false)
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    TaskListContent(
        lists = lists,
        projects = projects,
        muted = muted,
        status = ListStatus(connected, needsSignIn, read = remote != null, firstReadDone, refreshing, openingFailed),
        newIssueButton = newIssueButton,
        filter = filter,
        onFilter = onFilter,
        actions = ListActions(
            outlives = app.scope,
            resolve = app::resolveThread,
            reopen = app::reopenThread,
            markRead = { app.markRead(it) },
            mute = { key, mute -> app.setMuted(key, mute) },
            refresh = { ClaudeAiRefresh.run(app) },
            openingFailureTold = onOpeningFailureTold,
            openSettings = onOpenSettings,
            signIn = onSignIn,
        ),
    )
}

/**
 * Everything that is still open, in one list ([OpenList]): the chips above it count what is
 * open and filter on a project, and every row can be checked off with its ring, opened in the
 * Claude app with a tap, or unfolded for its details. A tap on a row's project filters on it too.
 * A long press starts a selection. While a project is chosen, two buttons lead to its page on
 * claude.ai and a new GitHub issue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskListContent(
    lists: List<TaskList>,
    projects: List<ProjectOverview.Project>,
    muted: Set<String>,
    status: ListStatus,
    newIssueButton: Boolean,
    filter: String?,
    onFilter: (String?) -> Unit,
    actions: ListActions,
) {
    val snackbar = remember { SnackbarHostState() }
    // The one "Couldn't reach claude.ai" message there is; none once claude.ai was read again, and it never holds up an Undo.
    var failure by remember { mutableStateOf<Job?>(null) }
    val rowActions = rememberRowActions(snackbar, actions.outlives, actions.resolve, actions.reopen, actions.mute, beforeUndo = { failure?.cancel() })
    // Rows being checked off hide while their Undo shows, and are no longer counted.
    val left = remember(lists, rowActions.closing) { RowActions.hidden(lists, rowActions.closing) }
    val groups = remember(left, projects) { OpenList.groups(left, projects) }
    val chosen = OpenList.filter(filter, groups, status.read)
    val group = groups.firstOrNull { it.id == chosen }
    val content = remember(left, chosen) { OpenList.content(OpenList.of(left, chosen)) }

    // Which parts were folded or unfolded, and shown whole, per filter: kept while another one shows.
    var openByFilter by rememberSaveable { mutableStateOf(emptyMap<String, Set<OpenList.Part>>()) }
    var wholeByFilter by rememberSaveable { mutableStateOf(emptyMap<String, Set<OpenList.Part>>()) }
    val openParts = openByFilter[chosen.orEmpty()].orEmpty()
    val wholeParts = wholeByFilter[chosen.orEmpty()].orEmpty()
    var unfolded by rememberSaveable(chosen) { mutableStateOf<String?>(null) }
    // The whole list keeps its place while a project is looked at; a project starts at the top.
    val wholeListState = rememberLazyListState()
    val projectListState = rememberSaveable(chosen, saver = LazyListState.Saver) { LazyListState() }
    val listState = if (chosen == null) wholeListState else projectListState
    val rows = remember(content, openParts, wholeParts) { OpenList.rows(content, openParts, wholeParts) }
    val shown = remember(rows) { OpenList.shownLists(rows) }
    val selection = rememberRowSelection(shown.map { it.key })

    // Details close with their row, so a thread that comes back later isn't open (and read) already. While
    // Undo shows they are kept.
    val open = unfolded?.takeIf { key -> shown.any { it.key == key } }
    LaunchedEffect(open, status.read, rowActions.closing) {
        if (open == null && status.read && unfolded !in rowActions.closing) unfolded = null
    }
    // Checked off for good: it goes on under Checked off, folded.
    val closingOpen = unfolded in rowActions.closing
    val wasClosing = remember { booleanArrayOf(false) }
    LaunchedEffect(closingOpen) {
        if (wasClosing[0] && !closingOpen && lists.any { it.key == unfolded && it.isFinished }) unfolded = null
        wasClosing[0] = closingOpen
    }
    // A project that is gone from the list no longer filters it: Back then leaves the app, as it looks like.
    LaunchedEffect(filter, chosen, status.firstReadDone) {
        if (filter != null && chosen == null && status.read && status.firstReadDone) onFilter(null)
    }

    val marksRead = RowActions.marksReadOnOpen(shown.firstOrNull { it.key == unfolded })
    LaunchedEffect(unfolded, marksRead) {
        // Reading a thread's details here reads it, as in the Claude app; a failure leaves it for the next time.
        unfolded?.takeIf { marksRead }?.let { actions.markRead(it) }
    }

    // The pull's own sign only shows for a pull: a read that starts by itself already shows in the button.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(status.refreshing) { if (!status.refreshing) pulled = false }

    val hasList = status.connected && (lists.isNotEmpty() || projects.isNotEmpty())
    val currentHasRead by rememberUpdatedState(hasList || status.read)
    val currentNeedsSignIn by rememberUpdatedState(status.needsSignIn)
    val scope = rememberCoroutineScope()
    val failedText = stringResource(R.string.tasks_error_title)
    val sayFailed: () -> Unit = {
        failure?.cancel()
        failure = scope.launch { snackbar.showSnackbar(failedText) }
    }
    val refresh: () -> Unit = {
        scope.launch {
            // The rows stay when claude.ai can't be read, so without a word they (or "No threads
            // right now") would look up to date. Before the first read the screen itself says it, and a sign-in that ended has its own notice.
            if (actions.refresh()) failure?.cancel() else if (currentHasRead && !currentNeedsSignIn) sayFailed()
        }
    }
    LaunchedEffect(status.openingFailed) {
        if (!status.openingFailed) return@LaunchedEffect
        // In the screen's own scope: telling it was said ends this effect.
        if (currentHasRead && !currentNeedsSignIn) sayFailed()
        actions.openingFailureTold()
    }
    SheetScaffold(
        title = { Text(stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = if (selection.active) {
            { SelectionTopBar(shown, selection, muted, rowActions.onBulk) }
        } else {
            null
        },
        actions = {
            if (status.connected) RefreshButton(status.refreshing, refresh)
            RoundIconButton(R.drawable.ic_settings_outlined, stringResource(R.string.settings_title), actions.openSettings)
        },
        header = if (hasList && groups.isNotEmpty()) {
            { FilterChips(groups, remember(left) { OpenList.content(left).openCount }, chosen, onFilter) }
        } else {
            null
        },
    ) { padding ->
        when {
            !status.connected -> SignInState(actions.signIn, Modifier.padding(padding))
            // claude.ai no longer accepts the sign-in and nothing is kept to show.
            status.needsSignIn && !hasList -> SignInAgainState(actions.signIn, Modifier.padding(padding))
            else -> RefreshBox(
                isRefreshing = status.refreshing && hasList && pulled,
                onRefresh = {
                    pulled = true
                    refresh()
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (if (hasList) null else ReadState.of(status.read, status.firstReadDone, status.refreshing)) {
                    null -> ThreadList(
                        rows,
                        RowContext(
                            selection = selection,
                            muted = muted,
                            groups = if (chosen == null) groups.associateBy { it.id } else emptyMap(),
                            unfolded = open,
                            noThreads = OpenList.of(lists, chosen).isEmpty(),
                            onUnfold = { unfolded = if (unfolded == it.key) null else it.key },
                            onFilter = { onFilter(it.id) },
                            onAction = rowActions.onAction,
                        ),
                        state = listState,
                        onToggle = { part ->
                            openByFilter = openByFilter + (chosen.orEmpty() to if (part in openParts) openParts - part else openParts + part)
                        },
                        onShowAll = { part -> wholeByFilter = wholeByFilter + (chosen.orEmpty() to wholeParts + part) },
                        contentPadding = padding,
                        top = if (status.needsSignIn || group != null) {
                            {
                                Column {
                                    // What is listed is what was last read: say why, above the rows.
                                    if (status.needsSignIn) SignInAgainNotice(actions.signIn)
                                    if (group != null) GroupButtons(group, OpenList.of(lists, group.id), newIssueButton)
                                }
                            }
                        } else {
                            null
                        },
                    )
                    ReadState.Loading -> SessionsLoading()
                    ReadState.Failed -> ReadFailedState(refresh, Modifier.padding(padding))
                    ReadState.Empty -> EmptyState(
                        icon = R.drawable.ic_inbox,
                        title = stringResource(R.string.tasks_empty_title),
                        body = stringResource(R.string.tasks_empty_body),
                        modifier = Modifier.padding(padding),
                    )
                }
            }
        }
    }
}

/** "All · 7", then every project with its icon in its colour and how many threads are open in it. A tap
 * on the chosen one shows everything again. */
@Composable
private fun FilterChips(groups: List<OpenList.Group>, open: Int, chosen: String?, onFilter: (String?) -> Unit) {
    // A project opened from a shortcut can be off the screen: start with its chip in view.
    val at = groups.indexOfFirst { it.id == chosen } + 1
    val state = rememberLazyListState(remember { if (at >= 2) at else 0 })
    // One chosen on a row can be too: bring its chip into view, also when it is only half in it.
    LaunchedEffect(at) {
        val layout = state.layoutInfo
        val whole = layout.visibleItemsInfo.any {
            it.index == at && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
        }
        if (!whole && layout.visibleItemsInfo.isNotEmpty()) state.animateScrollToItem(at)
    }
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).selectableGroup(),
    ) {
        item(key = "all") { GroupChip(stringResource(R.string.filter_all), open, chosen == null) { onFilter(null) } }
        items(groups, key = { it.id }) { group ->
            val selected = group.id == chosen
            GroupChip(group.name, group.open, selected, icon = { GroupBadge(group, 22.dp) }) { onFilter(if (selected) null else group.id) }
        }
    }
}

@Composable
private fun GroupChip(name: String, open: Int, selected: Boolean, icon: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            // A long name is cut, so that the count and the next chip stay in sight.
            Row(Modifier.widthIn(max = 220.dp)) {
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (open > 0) Text(stringResource(R.string.section_count, "", open), maxLines = 1)
            }
        },
        leadingIcon = icon,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface,
            selectedContainerColor = colors.onPrimaryContainer,
            selectedLabelColor = colors.primaryContainer,
        ),
    )
}

/** What a chosen project offers: its page on claude.ai, and a new issue in the repository of its
 * newest pull request (unless turned off in Settings). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupButtons(group: OpenList.Group, lists: List<TaskList>, newIssueButton: Boolean) {
    val context = LocalContext.current
    val repo = remember(lists) { GitHubIssues.repos(lists).firstOrNull() }?.takeIf { newIssueButton }
    if (group.projectId == null && repo == null) return
    // Side by side at their own width, and under each other once large text leaves no room.
    FlowRow(
        Modifier.readableWidth().fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        group.projectId?.let { id ->
            GroupButton(R.drawable.ic_open_in_new, stringResource(R.string.group_project), group.name) {
                ClaudeApp.open(context, ProjectChat.url(id))
            }
        }
        if (repo != null) {
            GroupButton(R.drawable.ic_issue_add, stringResource(R.string.group_issue), repo.fullName) {
                ClaudeApp.openAny(context, repo.newIssueUrl)
            }
        }
    }
}

/** A short label on a tonal button; screen readers also hear what it is [about]. */
@Composable
private fun GroupButton(@DrawableRes icon: Int, label: String, about: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
        modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = "$label, $about" },
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label)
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

/** claude.ai no longer accepts the sign-in and there are no rows: what happened, and Sign in again. */
@Composable
internal fun SignInAgainState(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        icon = R.drawable.ic_key,
        title = stringResource(R.string.sign_in_again_title),
        actionLabel = stringResource(R.string.action_sign_in_again),
        onAction = onSignIn,
        modifier = modifier,
    )
}

/** The same above the rows that were last read, in the error container colour so it isn't missed. */
@Composable
internal fun SignInAgainNotice(onSignIn: () -> Unit) {
    Column(
        Modifier
            .readableWidth()
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(TileDefaults.GroupShape)
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.sign_in_again_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(
            stringResource(R.string.sign_in_again_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Button(onClick = onSignIn, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in_again)) }
    }
}

/** claude.ai didn't answer and there is nothing kept to show: what to check, and Retry. */
@Composable
internal fun ReadFailedState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        icon = R.drawable.ic_cloud_off,
        title = stringResource(R.string.tasks_error_title),
        body = stringResource(R.string.tasks_error_body),
        actionLabel = stringResource(R.string.action_retry),
        onAction = onRetry,
        modifier = modifier,
    )
}

/** Reads claude.ai now. While a read runs, a morphing shape fills the button. */
@Composable
internal fun RefreshButton(refreshing: Boolean, onRefresh: () -> Unit) {
    IconTooltip(stringResource(R.string.action_refresh), Modifier.padding(horizontal = 4.dp)) {
        FilledIconButton(
            onClick = onRefresh,
            enabled = !refreshing,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ),
        ) {
            if (refreshing) {
                val loading = stringResource(R.string.loading)
                LoadingShape(Modifier.size(40.dp).semantics { contentDescription = loading })
            } else {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.action_refresh))
            }
        }
    }
}

/** Placeholders shaped like the rows of the list while claude.ai is read for the first time. Screen
 * readers hear one "Loading…". With animations off they stay still. */
@Composable
internal fun SessionsLoading(rows: Int = 3) {
    val label = stringResource(R.string.loading)
    val alpha = placeholderAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .padding(TileDefaults.Margin)
            .clearAndSetSemantics { contentDescription = label }
            // Cut off below on a low screen, instead of squeezed.
            .clipToBounds()
            .wrapContentHeight(Alignment.Top, unbounded = true),
        verticalArrangement = Arrangement.spacedBy(TileDefaults.Gap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(rows) { index ->
            Column(
                Modifier
                    .readableWidth()
                    .clip(TileDefaults.shape(tilePosition(index, rows)))
                    .background(TileDefaults.color)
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
private fun PlaceholderLine(fraction: Float, height: androidx.compose.ui.unit.Dp, alpha: State<Float>?) {
    Box(
        Modifier
            .fillMaxWidth(fraction)
            .height(height)
            .graphicsLayer { this.alpha = alpha?.value ?: 1f }
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

/** A slow fade between 0.5 and 1 for placeholders; null, so none, when the user turned animations off. */
@Composable
private fun placeholderAlpha(): State<Float>? {
    if (rememberReducedMotion()) return null
    return rememberInfiniteTransition(label = "placeholder").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "placeholderAlpha",
    )
}
