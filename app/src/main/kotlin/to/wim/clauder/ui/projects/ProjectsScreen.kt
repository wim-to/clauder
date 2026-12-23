package to.wim.clauder.ui.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import to.wim.clauder.claudeai.ProjectChat
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.GitHubIssues
import to.wim.clauder.tasks.ProjectLibrary
import to.wim.clauder.tasks.ReadState
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.ui.tasks.InfoTag
import to.wim.clauder.ui.tasks.ProjectBadge
import to.wim.clauder.ui.tasks.ReadFailedState
import to.wim.clauder.ui.tasks.RefreshButton
import to.wim.clauder.ui.tasks.RowContext
import to.wim.clauder.ui.tasks.SelectionTopBar
import to.wim.clauder.ui.tasks.SessionsLoading
import to.wim.clauder.ui.tasks.SignInAgainNotice
import to.wim.clauder.ui.tasks.SignInAgainState
import to.wim.clauder.ui.tasks.SignInState
import to.wim.clauder.ui.tasks.ThreadSections
import to.wim.clauder.ui.tasks.prTag
import to.wim.clauder.ui.tasks.rememberNow
import to.wim.clauder.ui.tasks.rememberRowActions
import to.wim.clauder.ui.tasks.rememberRowSelection
import to.wim.clauder.ui.tasks.rememberSectionFolds
import to.wim.clauder.ui.tasks.reviewLabel
import to.wim.clauder.ui.tasks.rowTitleStyle
import to.wim.clauder.ui.tasks.shortTimeLabel
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.RefreshBox
import to.wim.clauder.ui.theme.RoundIconButton
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.readableWidth

/** Every claude.ai project of the last week, each with the icon and colour picked for it in
 * claude.ai: what waits for you, what runs, how many threads are open and when it last changed. A
 * tap opens the project's page; the buttons at a row's end open the project on claude.ai and a new
 * GitHub issue in its repository, once a thread opened a pull request there and unless that button
 * is turned off in Settings. [firstReadDone] says the read started when the app opened has finished. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    app: ClauderApp,
    firstReadDone: Boolean,
    onOpenProject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val projects = remember(remote) { ProjectOverview.projects(remote) }
    val settings by app.store.settings.collectAsState(initial = null)
    val showNewIssue = settings?.newIssueButton ?: false
    val repos = remember(remote) { GitHubIssues.byProject(RemoteThreads.rows(remote, includeInactive = true)) }
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val needsSignIn by app.claudeAiLogin.needsSignIn.collectAsState(initial = false)
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val scope = rememberCoroutineScope()
    val now = rememberNow()

    SheetScaffold(
        title = { Text(stringResource(R.string.nav_projects), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        actions = {
            if (connected) RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } }
            RoundIconButton(R.drawable.ic_settings_outlined, stringResource(R.string.settings_title), onOpenSettings)
        },
    ) { padding ->
        when {
            !connected -> SignInState(onSignIn)
            // claude.ai no longer accepts the sign-in and nothing is kept to show (as on Sessions).
            needsSignIn && projects.isEmpty() -> SignInAgainState(onSignIn)
            else -> RefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (if (projects.isNotEmpty()) null else ReadState.of(remote != null, firstReadDone, refreshing)) {
                    null -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp + padding.calculateBottomPadding()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // What is listed is what was last read: say why, above the rows (as on Sessions).
                        if (needsSignIn) item(key = "sign-in-again") { SignInAgainNotice(onSignIn) }
                        items(projects, key = { it.id }) { ProjectRow(it, repos[it.id]?.firstOrNull()?.takeIf { showNewIssue }, now, onClick = { onOpenProject(it.id) }) }
                    }
                    ReadState.Loading -> SessionsLoading()
                    ReadState.Failed -> ReadFailedState { scope.launch { ClaudeAiRefresh.run(app) } }
                    ReadState.Empty -> EmptyState(
                        icon = R.drawable.ic_folder_outlined,
                        title = stringResource(R.string.projects_empty_title),
                        body = stringResource(R.string.projects_empty_body),
                    )
                }
            }
        }
    }
}

/** A project: its icon on its colour, its name and when it last changed, then
 * what waits for you (in the primary colour), what runs and how many threads are open. The buttons
 * at the end sit beside the row, not in it, so a tap on the row still opens the project; New issue
 * goes to [repo], the repository of its newest pull request. Without one the link to claude.ai sits
 * at the end on its own. */
@Composable
private fun ProjectRow(project: ProjectOverview.Project, repo: GitHubIssues.Repo?, now: Long, onClick: () -> Unit) {
    val waiting = project.waiting.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.chip_waiting, it, it) }
    val rest = listOfNotNull(
        project.review.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.chip_review, it, it) },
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
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.readableWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            ProjectBadge(project.look)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(project.name, style = rowTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.weight(0.0001f).width(8.dp))
                    project.lastActivityMillis?.let {
                        Text(
                            shortTimeLabel(it, now),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ProjectLinkButton(project.id, project.name)
        if (repo != null) NewIssueButton(repo)
    }
}

/** Opens the project itself on claude.ai (the Claude app, or the browser when the app doesn't open
 * project pages). */
@Composable
private fun ProjectLinkButton(projectId: String, name: String) {
    val context = LocalContext.current
    IconTooltip(stringResource(R.string.project_open, name)) {
        IconButton(onClick = { ClaudeApp.open(context, ProjectChat.url(projectId)) }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                painterResource(R.drawable.ic_open_in_new),
                contentDescription = stringResource(R.string.project_open, name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Opens a new issue in [repo] on GitHub (the GitHub app or the browser). */
@Composable
private fun NewIssueButton(repo: GitHubIssues.Repo) {
    val context = LocalContext.current
    IconTooltip(stringResource(R.string.issue_new_in, repo.fullName)) {
        IconButton(onClick = { ClaudeApp.openAny(context, repo.newIssueUrl) }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                painterResource(R.drawable.ic_issue_add),
                contentDescription = stringResource(R.string.issue_new_in, repo.fullName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The tabs of a project's page. */
private enum class ProjectTab { Threads, Library, PullRequests }

/**
 * One project's page, as in the Claude app: its icon and name over three tabs. Threads lists its
 * threads in the same folding sections as the Sessions screen (a tap opens the thread's details);
 * Library lists the pages and files its threads delivered; Pull requests lists theirs. A child page:
 * back arrow, no navigation bar. [resolveRequest] is a thread its details page asked to resolve:
 * it goes through the same Undo as a row's Resolve, then [onResolveHandled] clears it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(
    app: ClauderApp,
    projectId: String,
    onBack: () -> Unit,
    onOpenThread: (String) -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    firstReadDone: Boolean = true,
    resolveRequest: String? = null,
    onResolveHandled: () -> Unit = {},
) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val project = remember(remote, projectId) { ProjectOverview.project(remote, projectId) }
    val snackbar = remember { SnackbarHostState() }
    val actions = rememberRowActions(app, snackbar)
    val all = remember(remote, projectId) { ProjectOverview.threads(remote, projectId) }
    val threads = remember(all, actions.closing) { RowActions.hidden(all, actions.closing) }
    val folds = rememberSectionFolds(projectId)
    val collapsed = folds.collapsed
    val rows = remember(threads, collapsed, folds.allResolved) {
        SessionsLayout.rows(SessionsLayout.layout(threads), collapsed, folds.allResolved)
    }
    val shown = remember(rows) { SessionsLayout.shownLists(rows) }
    val selection = rememberRowSelection(shown.map { it.key })
    val outputs = remember(all) { ProjectLibrary.outputs(all) }
    val prs = remember(all) { ProjectLibrary.pullRequests(all) }
    val muted by app.store.muted.collectAsState(emptySet())
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val needsSignIn by app.claudeAiLogin.needsSignIn.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable(projectId) { mutableIntStateOf(ProjectTab.Threads.ordinal) }
    LaunchedEffect(resolveRequest) {
        val key = resolveRequest ?: return@LaunchedEffect
        threads.firstOrNull { it.key == key }?.let { actions.onAction(it, RowAction.Resolve) }
        onResolveHandled()
    }

    SheetScaffold(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                project?.let { ProjectBadge(it.look, size = 36.dp, modifier = Modifier.padding(end = 12.dp)) }
                Text(project?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = if (selection.active) {
            { SelectionTopBar(shown, selection, actions.onBulk) }
        } else {
            null
        },
        navigationIcon = {
            IconTooltip(stringResource(R.string.action_back)) {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = {
            // Without a project (signed out, or it is gone from claude.ai) there is no name to show.
            project?.let { ProjectLinkButton(projectId, it.name) }
            if (connected) RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } }
        },
    ) { padding ->
        // A shortcut can open this page while signed out, or after claude.ai refused the sign-in.
        if (!connected) {
            SignInState(onSignIn)
            return@SheetScaffold
        }
        if (needsSignIn && project == null) {
            SignInAgainState(onSignIn)
            return@SheetScaffold
        }
        Column(Modifier.fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
                ProjectTab.entries.forEach { t ->
                    Tab(
                        selected = tab == t.ordinal,
                        onClick = {
                            tab = t.ordinal
                            // The selection bar acts on threads; it doesn't stay over another tab's list.
                            selection.clear()
                        },
                        text = {
                            Text(
                                when (t) {
                                    ProjectTab.Threads -> stringResource(R.string.tab_threads)
                                    ProjectTab.Library -> stringResource(R.string.tab_library)
                                    ProjectTab.PullRequests -> stringResource(R.string.tab_prs)
                                },
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
            RefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (ProjectTab.entries[tab]) {
                    ProjectTab.Threads -> if (threads.isEmpty()) {
                        when (ReadState.of(remote != null, firstReadDone, refreshing)) {
                            ReadState.Loading -> SessionsLoading()
                            ReadState.Failed -> ReadFailedState { scope.launch { ClaudeAiRefresh.run(app) } }
                            ReadState.Empty -> EmptyState(icon = R.drawable.ic_inbox, title = stringResource(R.string.project_threads_empty))
                        }
                    } else {
                        ThreadSections(
                            rows,
                            RowContext(selection, onOpenThread, actions.onAction, showProject = false, muted = muted),
                            onToggleSection = folds::toggle,
                            onShowMore = folds::showAll,
                            contentPadding = padding,
                            notice = if (needsSignIn) {
                                { SignInAgainNotice(onSignIn) }
                            } else {
                                null
                            },
                        )
                    }
                    ProjectTab.Library -> if (outputs.isEmpty()) {
                        EmptyState(
                            icon = R.drawable.ic_output,
                            title = stringResource(R.string.library_empty),
                            body = stringResource(R.string.library_empty_body),
                        )
                    } else {
                        LinkList(
                            outputs.map {
                                // A page outside claude.ai says where it leads, before the thread's name.
                                val under = it.link.externalHost?.let { host -> stringResource(R.string.summary_line, host, it.thread.title) } ?: it.thread.title
                                LinkRow(it.link.title ?: stringResource(R.string.action_open_link), under, it.link.url, it.thread.key)
                            },
                            padding,
                            onOpenThread,
                        )
                    }
                    ProjectTab.PullRequests -> if (prs.isEmpty()) {
                        EmptyState(icon = R.drawable.ic_pull_request, title = stringResource(R.string.prs_empty))
                    } else {
                        PrList(prs, padding, onOpenThread)
                    }
                }
            }
        }
    }
}

private data class LinkRow(val title: String, val thread: String, val url: String, val threadKey: String)

/** What the project's threads delivered: a tap opens it, the thread's name under it opens the thread. */
@Composable
private fun LinkList(rows: List<LinkRow>, padding: PaddingValues, onOpenThread: (String) -> Unit) {
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp + padding.calculateBottomPadding()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(rows, key = { it.url }) { row ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .readableWidth()
                    .heightIn(min = 64.dp)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(role = Role.Button) { ClaudeApp.openAny(context, row.url) }
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_output),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        row.thread,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ThreadButton { onOpenThread(row.threadKey) }
            }
        }
    }
}

/** The project's pull requests with their checks, newest first. */
@Composable
private fun PrList(prs: List<ProjectLibrary.Pr>, padding: PaddingValues, onOpenThread: (String) -> Unit) {
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp + padding.calculateBottomPadding()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(prs, key = { it.pr.url }) { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .readableWidth()
                    .heightIn(min = 64.dp)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(role = Role.Button) { ClaudeApp.openAny(context, item.pr.url) }
                    .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        item.thread.title,
                        style = rowTitleStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The review state drops under the tag when large text leaves no room beside it.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        InfoTag(prTag(item.pr))
                        item.pr.review?.let {
                            Text(
                                reviewLabel(it),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                ThreadButton { onOpenThread(item.thread.key) }
            }
        }
    }
}

/** Opens the thread something came from. */
@Composable
private fun ThreadButton(onClick: () -> Unit) {
    IconTooltip(stringResource(R.string.thread_open)) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = stringResource(R.string.thread_open),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
