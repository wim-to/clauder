package to.wim.clauder.ui.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.setValue
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.tasks.RowButtons
import to.wim.clauder.ui.tasks.RowSelection
import to.wim.clauder.ui.tasks.SelectionMark
import to.wim.clauder.ui.tasks.SelectionTopBar
import to.wim.clauder.ui.tasks.rememberRowSelection
import to.wim.clauder.ui.tasks.rememberRowActions
import to.wim.clauder.ui.tasks.rowGestures
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.ui.tasks.RefreshButton
import to.wim.clauder.ui.tasks.SessionsLoading
import to.wim.clauder.ui.tasks.statusLabelRes
import to.wim.clauder.ui.tasks.RingSize
import to.wim.clauder.ui.tasks.SignInState
import to.wim.clauder.ui.tasks.StatusRingGlyph
import to.wim.clauder.ui.tasks.UnreadDot
import to.wim.clauder.ui.tasks.rowTitleStyle
import to.wim.clauder.tasks.StatusRing
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.readableWidth

/** Every claude.ai project of the last week: what waits for you, what runs, and how many threads
 * are open. A tap opens the project's threads. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    app: ClauderApp,
    onOpenProject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val projects = remember(remote) { ProjectOverview.projects(remote) }
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_projects)) },
                actions = {
                    if (connected) RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } }
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings_outlined), contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        val inner = Modifier.padding(padding)
        when {
            !connected -> SignInState(onSignIn, inner)
            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = inner.fillMaxSize(),
            ) {
                when {
                    projects.isNotEmpty() -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        items(projects, key = { it.id }) { ProjectRow(it, onClick = { onOpenProject(it.id) }) }
                    }
                    remote == null -> SessionsLoading()
                    else -> EmptyState(
                        icon = R.drawable.ic_folder_outlined,
                        title = stringResource(R.string.projects_empty_title),
                        body = stringResource(R.string.projects_empty_body),
                    )
                }
            }
        }
    }
}

/** A project: its ring (a segment per open thread, filled while busy), its name, then what waits for you (in the primary colour), what runs and how many
 * threads are open. */
@Composable
private fun ProjectRow(project: ProjectOverview.Project, onClick: () -> Unit) {
    val waiting = project.waiting.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.chip_waiting, it, it) }
    val rest = listOfNotNull(
        project.working.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.chip_working, it, it) },
        pluralStringResource(R.plurals.project_open_threads, project.open, project.open),
    ).joinToString(" · ")
    val primary = MaterialTheme.colorScheme.primary
    val line = buildAnnotatedString {
        if (waiting != null) {
            withStyle(SpanStyle(color = primary)) { append(waiting) }
            append(" · ")
        }
        append(rest)
    }
    ListItem(
        leadingContent = {
            StatusRingGlyph(StatusRing.forProject(project.waiting, project.working, project.open), RingSize.Large)
        },
        headlineContent = { RowTitle(project.name, project.unread) },
        supportingContent = { Text(line, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .readableWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick),
    )
}

/** A serif title with claude.ai's "not read yet" dot after it, as on the Sessions screen. */
@Composable
private fun RowTitle(title: String, unread: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = rowTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (unread) UnreadDot(Modifier.padding(start = 8.dp))
    }
}

/** One project's threads, newest first within waiting, working, idle and finished. A tap opens the
 * thread's session in the Claude app; its buttons mark it read or resolve it, and a long press starts
 * a selection, as on the Sessions screen. A child page: back arrow, no navigation bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(app: ClauderApp, projectId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val project = remember(remote, projectId) { ProjectOverview.project(remote, projectId) }
    val snackbar = remember { SnackbarHostState() }
    val actions = rememberRowActions(app, snackbar)
    val threads = remember(remote, projectId, actions.closing) {
        ProjectOverview.threads(remote, projectId).filter { RemoteThreads.KEY_PREFIX + it.id !in actions.closing }
    }
    val rows = remember(threads) { threads.map { it.row } }
    val selection = rememberRowSelection(rows.map { it.key })
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (selection.active) {
                SelectionTopBar(rows, selection, actions.onBulk)
                return@Scaffold
            }
            TopAppBar(
                title = { Text(project?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = { RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } } },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            if (threads.isEmpty()) {
                EmptyState(icon = R.drawable.ic_inbox, title = stringResource(R.string.project_threads_empty))
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top,
                ) {
                    items(threads, key = { it.id }) { thread -> ProjectThreadRow(thread, selection, actions.onAction) }
                }
            }
        }
    }
}

/** One thread of a project: its ring, title and state. */
@Composable
private fun ProjectThreadRow(thread: ProjectOverview.Thread, selection: RowSelection, onAction: (TaskList, RowAction) -> Unit) {
    val context = LocalContext.current
    val row = thread.row
    val waiting = thread.state == SessionState.Waiting
    val selected = row.key in selection.selected
    ListItem(
        leadingContent = {
            if (selection.active) {
                SelectionMark(selected)
            } else {
                StatusRingGlyph(StatusRing.forStatus(thread.status), RingSize.Small)
            }
        },
        headlineContent = { RowTitle(thread.title, thread.unread) },
        supportingContent = {
            Text(
                stringResource(statusLabelRes(thread.status)),
                color = if (waiting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = if (selection.active) {
            null
        } else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RowButtons(row, onAction)
                    if (thread.url != null) {
                        Icon(
                            painterResource(R.drawable.ic_open_in_new),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp).size(20.dp),
                        )
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ),
        modifier = Modifier
            .readableWidth()
            .clip(MaterialTheme.shapes.medium)
            .rowGestures(row, selection, onOpen = { thread.url?.let { ClaudeApp.open(context, it) } }, onAction = onAction),
    )
}
