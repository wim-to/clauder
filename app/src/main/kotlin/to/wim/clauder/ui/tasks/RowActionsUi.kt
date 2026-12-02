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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import to.wim.clauder.R
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.TaskList

@StringRes
internal fun rowActionLabel(action: RowAction): Int = when (action) {
    RowAction.MarkRead -> R.string.action_mark_read
    RowAction.Close -> R.string.action_resolve
}

@DrawableRes
private fun rowActionIcon(action: RowAction): Int = when (action) {
    RowAction.MarkRead -> R.drawable.ic_done_all
    RowAction.Close -> R.drawable.ic_check_circle
}

/**
 * A session row that a swipe to the right marks as read and a swipe to the left resolves (see
 * [RowActions]). While it moves, the action shows behind it on its own colour. [shape] is the row's.
 */
@Composable
internal fun SwipeActions(
    list: TaskList,
    shape: Shape,
    onAction: (TaskList, RowAction) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val right = RowActions.swipeRight(list)
    val left = RowActions.swipeLeft(list)
    if (right == null && left == null) {
        Box(modifier) { content() }
        return
    }
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = right != null,
        enableDismissFromEndToStart = left != null,
        onDismiss = { value ->
            val action = if (value == SwipeToDismissBoxValue.StartToEnd) right else left
            action?.let { onAction(list, it) }
            // The row stays where it is: marking read only drops its dot, and a resolved row hides
            // while its Undo shows. Slide it back for when it returns.
            scope.launch { state.reset() }
        },
        backgroundContent = {
            val direction = state.dismissDirection
            val action = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> right
                SwipeToDismissBoxValue.EndToStart -> left
                SwipeToDismissBoxValue.Settled -> null
            } ?: return@SwipeToDismissBox
            val (container, onContainer) = when (action) {
                RowAction.MarkRead -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                RowAction.Close -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (direction == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End,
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
