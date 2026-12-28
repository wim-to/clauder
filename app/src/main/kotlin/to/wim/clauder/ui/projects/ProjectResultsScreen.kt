package to.wim.clauder.ui.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.ProjectLibrary
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.tasks.InfoTag
import to.wim.clauder.ui.tasks.ProjectBadge
import to.wim.clauder.ui.tasks.RefreshButton
import to.wim.clauder.ui.tasks.openUrl
import to.wim.clauder.ui.tasks.prTag
import to.wim.clauder.ui.tasks.reviewLabel
import to.wim.clauder.ui.tasks.rowTitleStyle
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.RefreshBox
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.readableWidth

/** The tabs of a project's results. */
private enum class ResultsTab { Library, PullRequests }

/**
 * What the threads of one project (or repository, [filter] as in [OpenList]) delivered: the pages
 * and files in Library, and their pull requests. A child page of the list, with a back arrow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectResultsScreen(app: ClauderApp, filter: String, onBack: () -> Unit) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val all = remember(remote) { RemoteThreads.rows(remote, includeInactive = true) }
    val group = remember(all, remote, filter) { OpenList.groups(all, ProjectOverview.projects(remote)).firstOrNull { it.id == filter } }
    val threads = remember(all, filter) { OpenList.of(all, filter) }
    val outputs = remember(threads) { ProjectLibrary.outputs(threads) }
    val prs = remember(threads) { ProjectLibrary.pullRequests(threads) }
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var tab by rememberSaveable(filter) { mutableIntStateOf(ResultsTab.Library.ordinal) }
    val openThread: (TaskList) -> Unit = { ClaudeApp.open(context, openUrl(it)) }

    SheetScaffold(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                group?.look?.let { ProjectBadge(it, size = 36.dp, modifier = Modifier.padding(end = 12.dp)) }
                Text(group?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            IconTooltip(stringResource(R.string.action_back)) {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = { RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } } },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
                ResultsTab.entries.forEach { t ->
                    Tab(
                        selected = tab == t.ordinal,
                        onClick = { tab = t.ordinal },
                        text = {
                            Text(stringResource(if (t == ResultsTab.Library) R.string.tab_library else R.string.tab_prs), maxLines = 1)
                        },
                    )
                }
            }
            RefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (ResultsTab.entries[tab]) {
                    ResultsTab.Library -> if (outputs.isEmpty()) {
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
                                LinkRow(it.link.title ?: stringResource(R.string.action_open_link), under, it.link.url, it.thread)
                            },
                            padding,
                            openThread,
                        )
                    }
                    ResultsTab.PullRequests -> if (prs.isEmpty()) {
                        EmptyState(icon = R.drawable.ic_pull_request, title = stringResource(R.string.prs_empty))
                    } else {
                        PrList(prs, padding, openThread)
                    }
                }
            }
        }
    }
}

private data class LinkRow(val title: String, val under: String, val url: String, val thread: TaskList)

/** What the project's threads delivered: a tap opens it, the button at the end its thread. */
@Composable
private fun LinkList(rows: List<LinkRow>, padding: PaddingValues, onOpenThread: (TaskList) -> Unit) {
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
                        row.under,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ThreadButton { onOpenThread(row.thread) }
            }
        }
    }
}

/** The project's pull requests with their checks, newest first. */
@Composable
private fun PrList(prs: List<ProjectLibrary.Pr>, padding: PaddingValues, onOpenThread: (TaskList) -> Unit) {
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
                ThreadButton { onOpenThread(item.thread) }
            }
        }
    }
}

/** Opens the thread something came from in the Claude app. */
@Composable
private fun ThreadButton(onClick: () -> Unit) {
    IconTooltip(stringResource(R.string.session_open)) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(
                painterResource(R.drawable.ic_open_in_new),
                contentDescription = stringResource(R.string.session_open),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
