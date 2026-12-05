package to.wim.clauder.ui.issues

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.GitHubIssues
import to.wim.clauder.tasks.ReadState
import to.wim.clauder.ui.tasks.ProjectBadge
import to.wim.clauder.ui.tasks.ReadFailedState
import to.wim.clauder.ui.tasks.RefreshButton
import to.wim.clauder.ui.tasks.SessionsLoading
import to.wim.clauder.ui.tasks.SignInState
import to.wim.clauder.ui.tasks.rowTitleStyle
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.RoundIconButton
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.readableWidth

/**
 * The GitHub issues of every project, in the Projects tab's order: a heading per project with its
 * icon and name, then a row per repository its threads opened pull requests in. A tap opens the
 * repository's issues on GitHub; the button at the end opens a new issue there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssuesScreen(
    app: ClauderApp,
    firstReadDone: Boolean,
    onOpenSettings: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val sections = remember(remote) {
        val repos = GitHubIssues.byProject(RemoteThreads.rows(remote, includeInactive = true))
        ProjectOverview.projects(remote).mapNotNull { p -> repos[p.id]?.let { p to it } }
    }
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val scope = rememberCoroutineScope()

    SheetScaffold(
        title = { Text(stringResource(R.string.nav_issues)) },
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        actions = {
            if (connected) RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } }
            RoundIconButton(R.drawable.ic_settings_outlined, stringResource(R.string.settings_title), onOpenSettings)
        },
    ) { padding ->
        when {
            !connected -> SignInState(onSignIn)
            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (if (sections.isNotEmpty()) null else ReadState.of(remote != null, firstReadDone, refreshing)) {
                    null -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp + padding.calculateBottomPadding()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        sections.forEach { (project, repos) ->
                            item(key = "header:" + project.id, contentType = "header") { ProjectHeading(project) }
                            repoItems(repos, keyPrefix = project.id)
                        }
                    }
                    ReadState.Loading -> SessionsLoading()
                    ReadState.Failed -> ReadFailedState { scope.launch { ClaudeAiRefresh.run(app) } }
                    ReadState.Empty -> IssuesEmptyState()
                }
            }
        }
    }
}

/** What the Issues tab and a project's Issues tab show before any thread opened a pull request. */
@Composable
internal fun IssuesEmptyState() {
    EmptyState(
        icon = R.drawable.ic_issues_outlined,
        title = stringResource(R.string.issues_empty_title),
        body = stringResource(R.string.issues_empty_body),
    )
}

/**
 * Rows for [repos]: one repository fills its row, several become cards, three per row.
 * [keyPrefix] keeps a repository shared by two projects apart.
 */
internal fun LazyListScope.repoItems(repos: List<GitHubIssues.Repo>, keyPrefix: String = "") {
    if (repos.size == 1) {
        val repo = repos.single()
        item(key = "$keyPrefix/${repo.fullName}", contentType = "repo") { RepoRow(repo) }
        return
    }
    val rows = repos.zip(GitHubIssues.labels(repos)).chunked(REPO_COLUMNS)
    items(rows, key = { row -> "$keyPrefix/" + row.joinToString("+") { it.first.fullName } }, contentType = { "repoCards" }) { row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .readableWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            row.forEach { (repo, label) -> RepoCard(repo, label, Modifier.weight(1f).fillMaxHeight()) }
            repeat(REPO_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private const val REPO_COLUMNS = 3

/** A project's icon and name above its repositories. */
@Composable
private fun ProjectHeading(project: ProjectOverview.Project) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .readableWidth()
            .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        ProjectBadge(project.look, size = 28.dp)
        Spacer(Modifier.width(12.dp))
        Text(project.name, style = rowTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A repository on its own: a tap opens its issues on GitHub, the button at the end a new issue. */
@Composable
private fun RepoRow(repo: GitHubIssues.Repo) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.readableWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button) { ClaudeApp.openAny(context, repo.issuesUrl) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_issues_outlined),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Text(repo.fullName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        NewIssueButton(repo)
    }
}

/** One of a project's repositories, shown as [label]: a tap opens its issues, the button in the corner a new issue. */
@Composable
private fun RepoCard(repo: GitHubIssues.Repo, label: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(
        modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .heightIn(min = 96.dp)
                .clickable(role = Role.Button) { ClaudeApp.openAny(context, repo.issuesUrl) }
                .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_issues_outlined),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.align(Alignment.TopEnd)) { NewIssueButton(repo) }
    }
}

/** Opens a new issue in [repo] on GitHub. */
@Composable
internal fun NewIssueButton(repo: GitHubIssues.Repo) {
    val context = LocalContext.current
    IconButton(onClick = { ClaudeApp.openAny(context, repo.newIssueUrl) }) {
        Icon(
            painterResource(R.drawable.ic_issue_add),
            contentDescription = stringResource(R.string.issue_new_in, repo.fullName),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
