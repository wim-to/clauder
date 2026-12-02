package to.wim.clauder.ui.tasks

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.TaskList

@StringRes
internal fun rowActionLabel(action: RowAction): Int = when (action) {
    RowAction.Close -> R.string.action_resolve
}

@DrawableRes
private fun rowActionIcon(action: RowAction): Int = when (action) {
    RowAction.Close -> R.drawable.ic_check_circle
}

/**
 * A session row that a swipe to the left resolves (see [RowActions]). While it moves, the action
 * shows behind it on its own colour. [shape] is the row's.
 */
@Composable
internal fun SwipeActions(
    list: TaskList,
    shape: Shape,
    onAction: (TaskList, RowAction) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val left = RowActions.swipeLeft(list)
    if (left == null) {
        Box(modifier) { content() }
        return
    }
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onAction(list, left)
            // A resolved row hides while its Undo shows. Slide it back for when it returns.
            scope.launch { state.reset() }
        },
        backgroundContent = {
            val direction = state.dismissDirection
            if (direction != SwipeToDismissBoxValue.EndToStart) return@SwipeToDismissBox
            val action = left
            val container = MaterialTheme.colorScheme.primaryContainer
            val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(container)
                    .padding(horizontal = 24.dp),
            ) {
                Icon(painterResource(rowActionIcon(action)), contentDescription = null, tint = onContainer, modifier = Modifier.size(24.dp))
                Text(
                    stringResource(rowActionLabel(action)),
                    style = MaterialTheme.typography.labelLarge,
                    color = onContainer,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        },
    ) { content() }
}

/**
 * A tap opens the session; a long press opens a menu with [RowActions.menu]. Screen readers get the
 * same actions as custom actions, since they can't swipe the row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.rowGestures(
    list: TaskList,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
): Modifier {
    val actions = RowActions.menu(list)
    val labels = actions.map { stringResource(rowActionLabel(it)) }
    return this
        .combinedClickable(
            onClickLabel = stringResource(R.string.session_open),
            onLongClickLabel = stringResource(R.string.row_more_actions).takeIf { actions.isNotEmpty() },
            role = Role.Button,
            onLongClick = onMenu.takeIf { actions.isNotEmpty() },
            onClick = onOpen,
        )
        .semantics {
            customActions = actions.zip(labels) { action, label ->
                CustomAccessibilityAction(label) { onAction(list, action); true }
            }
        }
}

/** The long-press menu of a row, anchored where the row is. Shows nothing without actions. */
@Composable
internal fun RowMenu(list: TaskList, expanded: Boolean, onDismiss: () -> Unit, onAction: (TaskList, RowAction) -> Unit) {
    val actions = RowActions.menu(list)
    if (actions.isEmpty()) return
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        actions.forEach { action ->
            DropdownMenuItem(
                text = { Text(stringResource(rowActionLabel(action))) },
                leadingIcon = { Icon(painterResource(rowActionIcon(action)), contentDescription = null) },
                onClick = {
                    onDismiss()
                    onAction(list, action)
                },
            )
        }
    }
}

/** Remembers whether a row's long-press menu is open. */
@Composable
internal fun rememberMenuState() = remember { mutableStateOf(false) }

/** A screen's row actions: the keys of rows being resolved (they hide while their Undo shows), and
 * what a swipe, long-press item or screen-reader action does. */
internal class RowActionHandler(val closing: Set<String>, val onAction: (TaskList, RowAction) -> Unit)

/**
 * The row actions of a screen that shows its messages in [snackbar], the same on every screen with
 * session or thread rows. Resolve waits until its Undo times out.
 */
@Composable
internal fun rememberRowActions(app: ClauderApp, snackbar: SnackbarHostState): RowActionHandler {
    var closing by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    val resolveFailed = stringResource(R.string.resolve_failed)
    val resolvedText = stringResource(R.string.resolved_done)
    val undoText = stringResource(R.string.action_undo)
    val onAction: (TaskList, RowAction) -> Unit = { list, action ->
        when (action) {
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
    return RowActionHandler(closing, onAction)
}
