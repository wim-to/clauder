package to.wim.clauder.ui.tasks

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.Selection
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.IconTooltip
import kotlin.coroutines.cancellation.CancellationException

@StringRes
internal fun rowActionLabel(action: RowAction): Int = when (action) {
    RowAction.Resolve -> R.string.action_resolve
}

@DrawableRes
internal fun rowActionIcon(action: RowAction): Int = when (action) {
    RowAction.Resolve -> R.drawable.ic_task_alt
}

/** A row's own buttons: Resolve while it isn't finished. */
@Composable
internal fun RowButtons(
    list: TaskList,
    onAction: (TaskList, RowAction) -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    RowActions.buttons(list).forEach { action ->
        IconTooltip(stringResource(rowActionLabel(action))) {
            IconButton(onClick = { onAction(list, action) }, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    painterResource(rowActionIcon(action)),
                    contentDescription = stringResource(rowActionLabel(action)),
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** The rows selected on a screen. While any is, a tap selects instead of opening. */
internal class RowSelection(val selected: Set<String>, val onChange: (Set<String>) -> Unit) {
    val active: Boolean get() = selected.isNotEmpty()
    fun toggle(key: String) = onChange(Selection.toggle(selected, key))
    fun toggleAll(keys: Collection<String>) = onChange(Selection.toggleAll(selected, keys))
    fun clear() = onChange(emptySet())
}

/**
 * Remembers a screen's selection, keeping only rows that are still [shown]. Back ends a selection
 * before it leaves the screen.
 */
@Composable
internal fun rememberRowSelection(shown: List<String>): RowSelection {
    var raw by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selected = Selection.prune(raw.toSet(), shown)
    val selection = RowSelection(selected) { raw = it.toList() }
    // A row that left the list is forgotten, so it isn't selected again when it comes back.
    LaunchedEffect(selected) { if (selected.size != raw.size) raw = selected.toList() }
    BackHandler(enabled = selection.active) { selection.clear() }
    return selection
}

/**
 * A tap opens the row, or selects it while a selection is going; a long press starts one. Screen
 * readers get the row's buttons as custom actions too.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.rowGestures(
    list: TaskList,
    selection: RowSelection,
    onOpen: () -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
): Modifier {
    val actions = if (selection.active) emptyList() else RowActions.buttons(list)
    val labels = actions.map { stringResource(rowActionLabel(it)) }
    val isSelected = list.key in selection.selected
    return this
        .combinedClickable(
            onClickLabel = stringResource(if (selection.active) R.string.action_select else R.string.thread_open),
            onLongClickLabel = stringResource(R.string.action_select),
            role = Role.Button,
            onLongClick = { selection.toggle(list.key) },
            onClick = { if (selection.active) selection.toggle(list.key) else onOpen() },
        )
        .semantics {
            if (selection.active) selected = isSelected
            customActions = actions.zip(labels) { action, label ->
                CustomAccessibilityAction(label) { onAction(list, action); true }
            }
        }
}

/** The checkbox that takes a row's ring place while a selection is going. The row handles the tap. */
@Composable
internal fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Checkbox(checked = selected, onCheckedChange = null, modifier = modifier)
}

/** A section header's checkbox: all, some or none of its rows selected. The header handles the tap. */
@Composable
internal fun SectionMark(state: Selection.State, modifier: Modifier = Modifier) {
    TriStateCheckbox(
        state = when (state) {
            Selection.State.All -> ToggleableState.On
            Selection.State.Some -> ToggleableState.Indeterminate
            Selection.State.None -> ToggleableState.Off
        },
        onClick = null,
        modifier = modifier,
    )
}

/**
 * The top bar while rows are selected: how many, Select all, and Mark as read and Resolve for the
 * selected rows they fit. [lists] are all rows on the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionTopBar(
    lists: List<TaskList>,
    selection: RowSelection,
    onBulk: (List<TaskList>, RowAction) -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        navigationIcon = {
            IconTooltip(stringResource(R.string.action_stop_selecting)) {
                IconButton(onClick = selection::clear, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_stop_selecting))
                }
            }
        },
        title = {
            val count = selection.selected.size
            Text(pluralStringResource(R.plurals.selection_count, count, count))
        },
        actions = {
            IconTooltip(stringResource(R.string.action_select_all)) {
                IconButton(onClick = { selection.toggleAll(lists.map { it.key }) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_select_all), contentDescription = stringResource(R.string.action_select_all))
                }
            }
            listOf(RowAction.Resolve).forEach { action ->
                val targets = RowActions.targets(lists, selection.selected, action)
                IconTooltip(stringResource(rowActionLabel(action))) {
                    IconButton(
                        onClick = {
                            selection.clear()
                            onBulk(targets, action)
                        },
                        enabled = targets.isNotEmpty(),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(painterResource(rowActionIcon(action)), contentDescription = stringResource(rowActionLabel(action)))
                    }
                }
            }
        },
    )
}

/** A screen's row actions: the keys of rows being resolved (they hide while their Undo shows), and
 * what a button does for one row ([onAction]) or for a selection ([onBulk]). */
internal class RowActionHandler(
    val closing: Set<String>,
    val onBulk: (List<TaskList>, RowAction) -> Unit,
) {
    val onAction: (TaskList, RowAction) -> Unit = { list, action -> onBulk(listOf(list), action) }
}

/**
 * The row actions of a screen that shows its messages in [snackbar], the same on every screen with
 * session or thread rows. Resolve waits until its Undo times out, with one Undo for a whole selection.
 */
@Composable
internal fun rememberRowActions(app: ClauderApp, snackbar: SnackbarHostState): RowActionHandler {
    var closing by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val onBulk: (List<TaskList>, RowAction) -> Unit = { lists, action ->
        if (lists.isNotEmpty()) when (action) {
            RowAction.Resolve -> scope.launch {
                val keys = lists.map { it.key }
                closing = closing + keys
                // A new Undo replaces the one showing, which then goes ahead.
                snackbar.currentSnackbarData?.dismiss()
                val text = if (keys.size == 1) {
                    resources.getString(R.string.resolved_done)
                } else {
                    resources.getQuantityString(R.plurals.resolved_count, keys.size, keys.size)
                }
                val result = try {
                    snackbar.showSnackbar(text, actionLabel = resources.getString(R.string.action_undo), duration = SnackbarDuration.Short)
                } catch (e: CancellationException) {
                    // The screen closed before the Undo timed out: resolve them anyway.
                    app.scope.launch { keys.forEach { app.resolveThread(it) } }
                    throw e
                }
                if (result == SnackbarResult.Dismissed) {
                    val failed = keys.filterNot { app.resolveThread(it) }
                    closing = closing - keys.toSet()
                    if (failed.isNotEmpty()) snackbar.showSnackbar(resources.getString(R.string.resolve_failed))
                } else {
                    closing = closing - keys.toSet()
                }
            }
        }
    }
    return RowActionHandler(closing, onBulk)
}
