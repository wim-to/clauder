package to.wim.clauder.ui.tasks

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import to.wim.clauder.R
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.Selection
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.IconTooltip

@StringRes
internal fun rowActionLabel(action: RowAction): Int = when (action) {
    RowAction.Resolve -> R.string.action_resolve
    RowAction.Reopen -> R.string.action_put_back
    RowAction.Mute -> R.string.action_mute
    RowAction.Unmute -> R.string.action_unmute
}

@DrawableRes
internal fun rowActionIcon(action: RowAction): Int = when (action) {
    RowAction.Resolve -> R.drawable.ic_task_alt
    RowAction.Reopen -> R.drawable.ic_inbox
    RowAction.Mute -> R.drawable.ic_notifications_off
    RowAction.Unmute -> R.drawable.ic_notifications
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
 * A tap opens the thread in the Claude app, or selects the row while a selection is going; a long
 * press starts one. Screen readers get the thread's [actions] as custom actions too.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.rowGestures(
    list: TaskList,
    selection: RowSelection,
    actions: List<RowAction>,
    onOpen: () -> Unit,
    onAction: (TaskList, RowAction) -> Unit,
): Modifier {
    val labels = actions.map { stringResource(rowActionLabel(it)) }
    val isSelected = list.key in selection.selected
    return this
        .combinedClickable(
            onClickLabel = stringResource(if (selection.active) R.string.action_select else R.string.session_open),
            onLongClickLabel = stringResource(R.string.action_select),
            role = Role.Button,
            onLongClick = { selection.toggle(list.key) },
            onClick = { if (selection.active) selection.toggle(list.key) else onOpen() },
        )
        .semantics {
            if (selection.active) selected = isSelected
            if (!selection.active) customActions = actions.zip(labels) { action, label ->
                CustomAccessibilityAction(label) { onAction(list, action); true }
            }
        }
}

/** The checkbox that takes a row's ring place while a selection is going. RowMark handles the tap. */
@Composable
internal fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Checkbox(checked = selected, onCheckedChange = null, modifier = modifier)
}

/**
 * The top bar while rows are selected: how many, Select all, then Check off and
 * Mute for the selected rows they fit. [lists] are all rows on the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionTopBar(
    lists: List<TaskList>,
    selection: RowSelection,
    muted: Set<String>,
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
            // Large text shrinks to one line instead of breaking in the middle of the word.
            Text(
                pluralStringResource(R.plurals.selection_count, count, count),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize),
            )
        },
        actions = {
            IconTooltip(stringResource(R.string.action_select_all)) {
                IconButton(onClick = { selection.toggleAll(lists.map { it.key }) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_select_all), contentDescription = stringResource(R.string.action_select_all))
                }
            }
            RowActions.bulk(lists, selection.selected, muted).forEach { action ->
                val targets = RowActions.targets(lists, selection.selected, action, muted)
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

/** The list's row actions: the keys of rows being checked off (they hide while their Undo shows),
 * and what an action does for one row ([onAction]) or for several ([onBulk]). */
internal class RowActionHandler(
    val closing: Set<String>,
    val onBulk: (List<TaskList>, RowAction) -> Unit,
) {
    val onAction: (TaskList, RowAction) -> Unit = { list, action -> onBulk(listOf(list), action) }
}

/**
 * The row actions of the list, which shows its messages in [snackbar]. Checking off ([resolve] on
 * claude.ai) waits until its Undo times out, with one Undo for a whole selection; it goes on in
 * [outlives] when the screen closes first. [reopen] puts a thread back, [mute] mutes one
 * or lifts that. [beforeUndo] takes back messages that would hold up the Undo.
 */
@Composable
internal fun rememberRowActions(
    snackbar: SnackbarHostState,
    outlives: CoroutineScope,
    resolve: suspend (String) -> Boolean,
    reopen: suspend (String) -> Boolean,
    mute: suspend (String, Boolean) -> Unit,
    beforeUndo: () -> Unit,
): RowActionHandler {
    var closing by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val onBulk: (List<TaskList>, RowAction) -> Unit = { lists, action ->
        if (lists.isNotEmpty()) when (action) {
            RowAction.Resolve -> scope.launch {
                val keys = lists.map { it.key }
                closing = closing + keys
                // A new Undo replaces the one showing, which then goes ahead.
                beforeUndo()
                snackbar.currentSnackbarData?.dismiss()
                val text = if (keys.size == 1) {
                    resources.getString(R.string.resolved_done)
                } else {
                    resources.getQuantityString(R.plurals.resolved_count, keys.size, keys.size)
                }
                val result = try {
                    snackbar.showSnackbar(text, actionLabel = resources.getString(R.string.action_undo), duration = SnackbarDuration.Long)
                } catch (e: CancellationException) {
                    // The screen closed before the Undo timed out: resolve them anyway.
                    outlives.launch { keys.forEach { resolve(it) } }
                    throw e
                }
                if (result == SnackbarResult.Dismissed) {
                    // Goes on when the screen closes meanwhile, so none is left out and what it did is kept.
                    val failed = outlives.async { keys.filterNot { resolve(it) } }.await()
                    closing = closing - keys.toSet()
                    if (failed.isNotEmpty()) snackbar.showSnackbar(resources.getString(R.string.resolve_failed))
                } else {
                    closing = closing - keys.toSet()
                }
            }
            RowAction.Reopen -> scope.launch {
                val failed = outlives.async { lists.filterNot { reopen(it.key) } }.await()
                if (failed.isNotEmpty()) snackbar.showSnackbar(resources.getString(R.string.reopen_failed))
            }
            // Goes on when the screen closes, so a selection is never muted by half.
            RowAction.Mute, RowAction.Unmute -> outlives.launch { lists.forEach { mute(it.key, action == RowAction.Mute) } }
        }
    }
    return RowActionHandler(closing, onBulk)
}
