package to.wim.clauder.ui.tasks

import androidx.compose.material3.ButtonDefaults
import to.wim.clauder.ui.theme.RefreshBox
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.tasks.ReadState
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.RoundIconButton
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.TileDefaults
import to.wim.clauder.ui.theme.readableWidth
import to.wim.clauder.ui.theme.rememberReducedMotion

/**
 * The Sessions tab, in the Claude app's style: a large serif title over a rounded sheet, then one
 * section per status (Waiting on you, Working in one panel, Ready for review, Failed, Idle,
 * Resolved). Every section folds with a tap on its title; Resolved shows its newest five and "Show
 * N more". A tap on a thread opens its details; the buttons at its end mark it read, resolve it or
 * open it in the Claude app. A long press starts a selection.
 *
 * [resolveRequest] is a thread the details page asked to resolve: it goes through the same Undo
 * as a row's Resolve, then [onResolveHandled] clears it. [firstReadDone] says the read started
 * when the app opened has finished, so a missing answer shows as an error.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    app: ClauderApp,
    firstReadDone: Boolean,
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
    val folds = rememberSectionFolds()
    val collapsed = folds.collapsed
    val rows = remember(sessions, collapsed, folds.allResolved) {
        SessionsLayout.rows(SessionsLayout.layout(sessions), collapsed, folds.allResolved)
    }
    val shown = remember(rows) { SessionsLayout.shownLists(rows) }
    val selection = rememberRowSelection(shown.map { it.key })
    val muted by app.store.muted.collectAsState(emptySet())
    val claudeAiConnected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val needsSignIn by app.claudeAiLogin.needsSignIn.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    LaunchedEffect(resolveRequest) {
        val key = resolveRequest ?: return@LaunchedEffect
        sessions.firstOrNull { it.key == key }?.let { onAction(it, RowAction.Resolve) }
        onResolveHandled()
    }
    val refreshing by ClaudeAiRefresh.running.collectAsState()

    SheetScaffold(
        title = { Text(stringResource(R.string.tasks_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = if (selection.active) {
            { SelectionTopBar(shown, selection, actions.onBulk) }
        } else {
            null
        },
        actions = {
            if (claudeAiConnected) RefreshButton(refreshing) { scope.launch { ClaudeAiRefresh.run(app) } }
            RoundIconButton(R.drawable.ic_settings_outlined, stringResource(R.string.settings_title), onOpenSettings)
        },
    ) { padding ->
        when {
            !claudeAiConnected -> SignInState(onSignIn)
            // claude.ai no longer accepts the sign-in and nothing is kept to show.
            needsSignIn && sessions.isEmpty() -> SignInAgainState(onSignIn)
            else -> RefreshBox(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { ClaudeAiRefresh.run(app) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (if (sessions.isNotEmpty()) null else ReadState.of(remote != null, firstReadDone, refreshing)) {
                    null -> ThreadSections(
                        rows,
                        RowContext(selection, onOpenThread, onAction, showProject = true, muted = muted),
                        onToggleSection = folds::toggle,
                        onShowMore = folds::showAll,
                        contentPadding = padding,
                        // What is listed is what was last read: say why, above the rows.
                        notice = if (needsSignIn) {
                            { SignInAgainNotice(onSignIn) }
                        } else {
                            null
                        },
                    )
                    ReadState.Loading -> SessionsLoading()
                    ReadState.Failed -> ReadFailedState { scope.launch { ClaudeAiRefresh.run(app) } }
                    ReadState.Empty -> EmptyState(
                        icon = R.drawable.ic_inbox,
                        title = stringResource(R.string.tasks_empty_title),
                        body = stringResource(R.string.tasks_empty_body),
                    )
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

/** claude.ai no longer accepts the sign-in and there are no rows: what happened, and Sign in again. */
@Composable
internal fun SignInAgainState(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        icon = R.drawable.ic_key,
        title = stringResource(R.string.sign_in_again_title),
        body = stringResource(R.string.sign_in_again_body),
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
internal fun ReadFailedState(onRetry: () -> Unit) {
    EmptyState(
        icon = R.drawable.ic_cloud_off,
        title = stringResource(R.string.tasks_error_title),
        body = stringResource(R.string.tasks_error_body),
        actionLabel = stringResource(R.string.action_retry),
        onAction = onRetry,
    )
}

/** Reads claude.ai now. While a read runs, a small spinner takes the icon's place. */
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
                CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = loading }, strokeWidth = 2.dp)
            } else {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.action_refresh))
            }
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
                    .clip(TileDefaults.GroupShape)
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
    if (rememberReducedMotion()) return 1f
    val pulse by rememberInfiniteTransition(label = "placeholder").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "placeholderAlpha",
    )
    return pulse
}
