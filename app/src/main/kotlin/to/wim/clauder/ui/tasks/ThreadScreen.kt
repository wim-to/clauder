package to.wim.clauder.ui.tasks

import to.wim.clauder.ui.theme.IconTooltip
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.Decision
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.tasks.ReadState
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.externalHost
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.Tile
import to.wim.clauder.ui.theme.TileDefaults
import to.wim.clauder.ui.theme.readableWidth

/**
 * One thread in full: its ring and state, what Claude asks with the buttons to answer it, the
 * steps, what the thread delivered (pull request, runs, pages) and its model and usage. Resolve
 * goes back to Sessions through [onResolve], which offers Undo there. Until claude.ai has been read
 * ([firstReadDone]) a thread that isn't known yet shows placeholders, not "Thread not found".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(app: ClauderApp, key: String, firstReadDone: Boolean, onBack: () -> Unit, onResolve: (String) -> Unit) {
    val context = LocalContext.current
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val now = rememberNow()
    val sessions = remember(remote) { RemoteThreads.rows(remote, includeInactive = true) }
    val list = sessions.firstOrNull { it.key == key }
    val muted by app.store.muted.collectAsState(emptySet())
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val refreshing by ClaudeAiRefresh.running.collectAsState()
    val marksRead = RowActions.marksReadOnOpen(list)
    LaunchedEffect(key, marksRead) {
        // Opening a thread here reads it, as in the Claude app; a failure leaves it for the next open.
        if (marksRead) app.markRead(key)
    }

    SheetScaffold(
        title = { if (list != null) ProjectTitle(list) },
        snackbarHost = { SnackbarHost(snackbar) },
        scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
        small = true,
        navigationIcon = {
            IconTooltip(stringResource(R.string.action_back)) {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = {
            if (list != null) OpenInClaudeButton(list)
        },
    ) { padding ->
        if (list == null) {
            when (ReadState.of(remote != null, firstReadDone, refreshing)) {
                ReadState.Loading -> SessionsLoading(rows = 2)
                ReadState.Failed -> ReadFailedState { scope.launch { ClaudeAiRefresh.run(app) } }
                ReadState.Empty -> EmptyState(
                    icon = R.drawable.ic_inbox,
                    title = stringResource(R.string.thread_gone_title),
                    body = stringResource(R.string.thread_gone_body),
                )
            }
            return@SheetScaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 16.dp + padding.calculateBottomPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.readableWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Hero(list, now)
                ActionButtons(list, onResolve = { onResolve(list.key) })
                val decision = list.decision
                if (decision != null) {
                    DecisionCard(decision, onAnswer = { ClaudeApp.open(context, openUrl(list)) })
                } else if (list.state == SessionState.Waiting) {
                    AskCard(
                        list,
                        onAnswer = { ClaudeApp.open(context, openUrl(list)) },
                    )
                } else {
                    val about = listOfNotNull(list.current?.subject?.takeIf { list.state == SessionState.Running }, list.summary, activityLine(list, now))
                    if (about.isNotEmpty()) Text(about.joinToString("\n"), style = MaterialTheme.typography.bodyLarge)
                }
                if (list.items.isNotEmpty()) Steps(list)
                Delivered(list)
                Footer(
                    list,
                    muted = list.key in muted,
                    onMute = { mute -> scope.launch { app.setMuted(list.key, mute) } },
                )
            }
        }
    }
}

/** The big ring, the state and when, the serif title and the project. */
@Composable
private fun Hero(list: TaskList, now: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusRingGlyph(list, RingSize.Hero)
            Spacer(Modifier.width(16.dp))
            Text(
                listOfNotNull(stringResource(statusLabelRes(list)), relativeTime(list, now)).joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    list.stoppedByError || list.apiStatus == ThreadStatus.Failed -> MaterialTheme.colorScheme.error
                    list.state == SessionState.Waiting -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(list.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f, fill = false).semantics { heading() })
        }
        val tags = listOfNotNull(list.pr?.let { prTag(it) })
        if (tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { tags.forEach { InfoTag(it) } }
    }
}

/** The project's icon and name in the header; a plain session shows its repository. */
@Composable
private fun ProjectTitle(list: TaskList) {
    val name = list.group ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (list.projectId != null) {
            ProjectBadge(ProjectLook.of(list.projectIcon, list.projectColor), size = 32.dp, modifier = Modifier.padding(end = 12.dp))
        }
        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A decision Claude asks you to make, as the Claude app shows it: the question, every option with
 * what it would do, the recommended one marked. Clauder only reads claude.ai, so the answer is
 * given in the Claude app.
 */
@Composable
private fun DecisionCard(decision: Decision, onAnswer: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(TileDefaults.GroupShape)
            .background(colors.primaryContainer)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.thread_claude_asks), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
        Text(decision.question, style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            decision.options.forEachIndexed { index, option ->
                val recommended = index == decision.recommended
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(colors.surface)
                        .then(if (recommended) Modifier.border(2.dp, colors.primary, MaterialTheme.shapes.large) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(option.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f, fill = false))
                        if (recommended) {
                            InfoTag(
                                Tag(null, stringResource(R.string.decision_recommended), colors.primary, colors.onPrimary),
                                Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    option.consequence?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        Button(onClick = onAnswer, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_answer_in_claude)) }
    }
}

/** Resolve (while open), under the title. */
@Composable
private fun ActionButtons(list: TaskList, onResolve: () -> Unit) {
    val actions = RowActions.buttons(list)
    if (actions.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        actions.forEach { action ->
            val label: @Composable () -> Unit = {
                Icon(painterResource(rowActionIcon(action)), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(rowActionLabel(action)))
            }
            when (action) {
                RowAction.Resolve -> FilledTonalButton(onClick = onResolve, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) { label() }
            }
        }
    }
}

/** What Claude asks, with the way to answer it (in the Claude app). */
@Composable
private fun AskCard(list: TaskList, onAnswer: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(TileDefaults.GroupShape)
            .background(colors.primaryContainer)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.thread_claude_asks), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
        val ask = list.need ?: list.summary ?: stringResource(statusLabelRes(list))
        Text(ask, style = MaterialTheme.typography.bodyLarge, color = colors.onPrimaryContainer)
        Button(onClick = onAnswer, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_answer_in_claude)) }
    }
}

@Composable
private fun Steps(list: TaskList) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupLabel(stringResource(R.string.thread_steps), countsLabel(list))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.items.forEach { TaskRow(it) }
        }
        if (list.hasSteps && list.tasks.isNotEmpty()) TaskDetails(list.tasks)
    }
}

/** The pull request, the workflow run and the pages the thread delivered, each a row that opens it. */
@Composable
private fun Delivered(list: TaskList) {
    val context = LocalContext.current
    val rows = buildList<Triple<String, String?, String>> {
        list.pr?.let { pr ->
            val review = pr.review?.let { reviewLabel(it) }
            add(Triple(prLabel(pr), review, pr.url))
        }
        list.run?.let { add(Triple(it.name, TaskNotifier.runText(context, it), it.url)) }
        // A page outside claude.ai says where it leads: its title alone could name another site.
        list.link?.let { add(Triple(list.linkTitle ?: stringResource(R.string.action_open_link), externalHost(it), it)) }
        list.outputs.filter { it.url != list.link }.forEach {
            add(Triple(it.title ?: stringResource(R.string.action_open_link), it.externalHost, it.url))
        }
    }
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel(stringResource(R.string.thread_delivered), null)
        Column(Modifier.clip(TileDefaults.GroupShape), verticalArrangement = Arrangement.spacedBy(TileDefaults.Gap)) {
            rows.forEach { (title, supporting, url) ->
                Tile {
                    ListItem(
                        headlineContent = {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = supporting?.let { { Text(it) } },
                        trailingContent = {
                            Icon(
                                painterResource(R.drawable.ic_open_in_new),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = Color.Transparent,
                            supportingColor = if (failed(list) && url == list.pr?.url) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.clickable(role = Role.Button) { ClaudeApp.openAny(context, url) },
                    )
                }
            }
        }
    }
}

/** Model and usage, and Mute, or the muted note with Unmute. Only a thread that can notify offers Mute. */
@Composable
private fun Footer(list: TaskList, muted: Boolean, onMute: (Boolean) -> Unit) {
    val context = LocalContext.current
    val line = listOfNotNull(TaskNotifier.modelText(context, list), usageLabel(list))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (line.isNotEmpty()) {
            Text(line.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
                TextButton(onClick = { onMute(false) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_unmute)) }
            }
        } else if (list.state == SessionState.Waiting || list.state == SessionState.Running) {
            TextButton(
                onClick = { onMute(true) },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
            ) {
                Icon(painterResource(R.drawable.ic_notifications_off), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_mute))
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String, count: String?) {
    Row(Modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall)
        count?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
