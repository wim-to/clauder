package to.wim.clauder.ui.tasks

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import to.wim.clauder.R
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.RowActions
import to.wim.clauder.tasks.ShortTime
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.ui.theme.EmptyMessage
import to.wim.clauder.ui.theme.TileDefaults
import to.wim.clauder.ui.theme.Unfolding
import to.wim.clauder.ui.theme.arrowRotation
import to.wim.clauder.ui.theme.readableWidth
import to.wim.clauder.ui.theme.rememberReducedMotion
import to.wim.clauder.ui.theme.tilePosition
import to.wim.clauder.ui.theme.tintColors

/* The list of the one screen: what is open on tiles, most urgent first, then what is idle, what
 * Claude works on, and what was checked off. */

/** What every row shares: the selection, which row is unfolded, and what a tap or button does. */
internal class RowContext(
    val selection: RowSelection,
    val muted: Set<String>,
    /** The projects and repositories rows name, by id; empty while the list shows only one. */
    val groups: Map<String, OpenList.Group>,
    /** Nothing is listed here at all, checked off or not. */
    val noThreads: Boolean,
    /** The key of the row that shows its details. */
    val unfolded: String?,
    val onUnfold: (TaskList) -> Unit,
    /** Shows only this project's threads. */
    val onFilter: (OpenList.Group) -> Unit,
    val onAction: (TaskList, RowAction) -> Unit,
) {
    /** What the row of [list] names as its project, or null when every row has the same one. */
    fun groupOf(list: TaskList): OpenList.Group? = OpenList.groupId(list)?.let { groups[it] }
}

private const val WORKING_ROW = "working"

/** Rows that look alike are reused for each other; a working one also says whether the glow is in view. */
private fun contentTypeOf(row: OpenList.Row): String? =
    if (row is OpenList.Row.Thread && row.part == OpenList.Part.Working) WORKING_ROW else row::class.simpleName

/** The rows of [OpenList] in a lazy list. [top] shows above the first row, such as the buttons of
 * the chosen project. */
@Composable
internal fun ThreadList(
    rows: List<OpenList.Row>,
    ctx: RowContext,
    state: LazyListState,
    onToggle: (OpenList.Part) -> Unit,
    onShowAll: (OpenList.Part) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    top: (@Composable () -> Unit)? = null,
) {
    val now = rememberNow()
    // The glow draws a new frame all the time, so it only runs while a working row is in view.
    val glowing by remember(state) {
        derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.contentType == WORKING_ROW } }
    }
    val glow = if (glowing) rememberGlowPhase() else null
    val reduced = rememberReducedMotion()
    val resizing = rememberResizing(ctx.unfolded.takeUnless { ctx.selection.active })
    // One that left the list takes its details along: then the rows below glide up as for any other.
    val lastUnfolded = remember { arrayOfNulls<String>(1) }
    ctx.unfolded?.let { lastUnfolded[0] = it }
    val unfoldedLeft = remember(rows, ctx.unfolded) { rows.none { it is OpenList.Row.Thread && it.list.key == lastUnfolded[0] } }
    KeepAtTop(state, first = if (top != null) "top" else rows.firstOrNull()?.let(OpenList::key), enabled = ctx.unfolded == null && !ctx.selection.active)
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TileDefaults.Margin,
            end = TileDefaults.Margin,
            top = 16.dp,
            bottom = 16.dp + contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(TileDefaults.Gap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (top != null) item(key = "top", contentType = "top") { top() }
        items(rows, key = OpenList::key, contentType = ::contentTypeOf) { row ->
            // Rows below a checked-off one move up, so it is clear which one left.
            // While a row unfolds the ones below follow its edge; gliding after it they would cover its details.
            Box(if (reduced) Modifier else if (resizing && !unfoldedLeft) Modifier.animateItem(placementSpec = null) else Modifier.animateItem()) {
                when (row) {
                    OpenList.Row.AllDone -> if (ctx.noThreads) NoThreads() else AllDone()
                    is OpenList.Row.Header -> PartHeader(row, onToggle = { onToggle(row.part) })
                    is OpenList.Row.Thread -> ThreadRow(row, now, ctx, glow)
                    is OpenList.Row.More -> TextButton(
                        onClick = { onShowAll(row.part) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.readableWidth(),
                    ) {
                        Text(stringResource(R.string.show_more, row.hidden), modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** A list that shows its top keeps doing so when another row comes [first]: a thread that starts to wait
 * would otherwise land just above the screen, as a lazy list holds on to the row it showed first. */
@Composable
private fun KeepAtTop(state: LazyListState, first: String?, enabled: Boolean) {
    val last = remember { arrayOf(first) }
    // While details are open or rows are selected the list holds still, and goes to its top afterwards.
    val owed = remember { booleanArrayOf(false) }
    SideEffect {
        if (last[0] != first) {
            last[0] = first
            owed[0] = owed[0] || (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0)
        }
        if (!enabled || !owed[0]) return@SideEffect
        owed[0] = false
        // An offset means the person scrolled in the meantime.
        if (state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
    }
}

/** True for the moment a row takes to unfold or fold, after every change of [unfolded]. */
@Composable
private fun rememberResizing(unfolded: String?): Boolean {
    val started = remember { booleanArrayOf(false) }
    var resizing by remember(unfolded) { mutableStateOf(started[0]) }
    LaunchedEffect(unfolded) {
        started[0] = true
        delay(UNFOLD_MILLIS)
        resizing = false
    }
    return resizing
}

private const val UNFOLD_MILLIS = 700L

/** The time, re-read every minute and when the screen shows again, so "4m" moves on. */
@Composable
internal fun rememberNow(): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000)
            }
        }
    }
    return now
}

/** There never was a thread here, so nothing was checked off either. */
@Composable
private fun NoThreads() = Box(Modifier.readableWidth().fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
    EmptyMessage(R.drawable.ic_inbox, stringResource(R.string.tasks_empty_title), body = stringResource(R.string.tasks_empty_body))
}

/** Nothing is open and nothing runs: a big check. */
@Composable
private fun AllDone() {
    Column(
        Modifier.readableWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CheckRing(MaterialTheme.colorScheme.primary, Modifier.size(88.dp), checked = true, filled = false)
        Text(
            stringResource(R.string.all_done_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Text(
            stringResource(R.string.all_done_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A part's title and count: "Idle · 3", "Claude is working · 2", "Landing · 1", or
 * "Checked off · 5", which a tap folds and unfolds. */
@Composable
private fun PartHeader(row: OpenList.Row.Header, onToggle: () -> Unit) {
    val label = when (row.part) {
        OpenList.Part.Idle -> stringResource(R.string.status_idle)
        OpenList.Part.Working -> stringResource(R.string.part_working)
        OpenList.Part.Landing -> stringResource(R.string.status_landing)
        OpenList.Part.Checked -> stringResource(R.string.part_checked)
        OpenList.Part.Open -> return
    }
    val folds = row.part.folds
    val state = stringResource(if (row.open) R.string.section_expanded else R.string.section_collapsed)
    Box(Modifier.readableWidth().fillMaxWidth().padding(top = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .then(if (folds) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                .padding(horizontal = 14.dp)
                .semantics(mergeDescendants = true) {
                    heading()
                    if (folds) stateDescription = state
                },
        ) {
            Text(
                stringResource(R.string.section_count, label, row.count),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (folds) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp).size(20.dp).rotate(arrowRotation(row.open)),
                )
            }
        }
    }
}

/**
 * One thread on its tile. The ring in front checks it off; a tap on the text opens the thread in
 * the Claude app; the arrow at the end unfolds its details in place. Under the serif title come
 * claude.ai's own word for the status and the time, what Claude asks or reports, then labels to tap:
 * the project (which shows only that project) and the pull request. A working thread shows its
 * progress ring, which is no button; a checked-off one can be put back with its ring. A long press starts a selection: then a checkbox takes the ring's place, the
 * arrow steps aside and a tap selects.
 */
@Composable
private fun ThreadRow(row: OpenList.Row.Thread, now: Long, ctx: RowContext, glow: State<Float>?) {
    val list = row.list
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val selecting = ctx.selection.active
    val selected = list.key in ctx.selection.selected
    val waiting = list.apiStatus.section == ThreadStatus.Section.WaitingOnYou
    val unfolded = !selecting && ctx.unfolded == list.key
    // Text and icons take the role that belongs to the row's container, so they stay readable in
    // every theme, wallpaper colours included.
    val container = when {
        selected -> colors.secondaryContainer
        waiting -> colors.primaryContainer
        row.part == OpenList.Part.Checked -> Color.Transparent
        else -> TileDefaults.color
    }
    val content = when {
        selected -> colors.onSecondaryContainer
        waiting -> colors.onPrimaryContainer
        row.part == OpenList.Part.Checked -> colors.onSurfaceVariant
        else -> colors.onSurface
    }
    val quiet = if (selected || waiting) content else colors.onSurfaceVariant
    Column(
        Modifier
            .readableWidth()
            .clip(TileDefaults.shape(tilePosition(row.index, row.count)))
            .background(container)
            .then(if (row.part == OpenList.Part.Working && !selected) Modifier.runningGlow(glow, row.index) else Modifier),
    ) {
        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.Top) {
            RowMark(row, selecting, selected, waiting, ctx)
            // The arrow lies over the corner: only the title and the line under it make room for it, also
            // while selecting, so nothing wraps differently then. The rest has the full width.
            Box(Modifier.weight(1f)) {
                val besideArrow = Modifier.padding(end = 40.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .rowGestures(list, ctx.selection, RowActions.buttons(list, list.key in ctx.muted), onOpen = { ClaudeApp.open(context, openUrl(list)) }, onAction = ctx.onAction)
                        .padding(start = 6.dp, end = 12.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    Text(
                        list.title,
                        style = rowTitleStyle,
                        color = content,
                        maxLines = if (unfolded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = besideArrow,
                    )
                    metaLine(row, now, list.key in ctx.muted)?.let {
                        val spoken = metaLine(row, now, list.key in ctx.muted, spoken = true).orEmpty()
                        Text(it, style = MaterialTheme.typography.bodySmall, color = quiet, modifier = besideArrow.semantics { contentDescription = spoken })
                    }
                    aboutLine(row, now)?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = content,
                            maxLines = if (unfolded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    RowLabels(list, ctx, tinted = selected || waiting)
                }
                if (!selecting) {
                    val label = stringResource(R.string.details_of, list.title)
                    val state = stringResource(if (unfolded) R.string.section_expanded else R.string.section_collapsed)
                    IconButton(
                        onClick = { ctx.onUnfold(list) },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp).semantics { stateDescription = state },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_expand_more),
                            contentDescription = label,
                            tint = quiet,
                            modifier = Modifier.size(22.dp).rotate(arrowRotation(unfolded)),
                        )
                    }
                }
            }
        }
        Unfolding(unfolded) { ThreadDetails(row, now, list.key in ctx.muted, content, ctx) }
    }
}

/** What stands in front of a row: the ring that checks it off, the progress of a working thread,
 * the check of a finished one, or a checkbox while selecting. */
@Composable
private fun RowMark(row: OpenList.Row.Thread, selecting: Boolean, selected: Boolean, waiting: Boolean, ctx: RowContext) {
    val list = row.list
    val colors = MaterialTheme.colorScheme
    // The checkbox selects as the rest of the row does. Screen readers already hear that on the row.
    val tap = if (selecting) Modifier.pointerInput(list.key, ctx.selection) { detectTapGestures { ctx.selection.toggle(list.key) } } else Modifier
    Box(Modifier.padding(top = 6.dp).size(48.dp).then(tap), contentAlignment = Alignment.Center) {
        when {
            selecting -> SelectionMark(selected)
            row.part == OpenList.Part.Working && list.items.isEmpty() -> WorkingSpinner()
            row.part == OpenList.Part.Working -> StatusRingGlyph(list, RING)
            row.part == OpenList.Part.Checked -> if (RowActions.applies(list, RowAction.Reopen, muted = false)) {
                val label = stringResource(R.string.put_back, list.title)
                IconButton(onClick = { ctx.onAction(list, RowAction.Reopen) }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.semantics { contentDescription = label }) {
                    CheckRing(colors.primary, Modifier.size(RING), checked = true)
                }
            } else {
                CheckRing(colors.outline, Modifier.size(RING), checked = true, filled = false)
            }
            else -> {
                val label = stringResource(R.string.check_off, list.title)
                IconButton(
                    onClick = { ctx.onAction(list, RowAction.Resolve) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.semantics { contentDescription = label },
                ) {
                    CheckRing(if (waiting) colors.primary else colors.outline, Modifier.size(RING))
                }
            }
        }
    }
}

/** A working thread whose steps aren't known. A whole ring would look like the one that checks off. */
@Composable
private fun WorkingSpinner() {
    val modifier = Modifier.size(RING).clearAndSetSemantics {}
    val track = MaterialTheme.colorScheme.outlineVariant
    if (rememberReducedMotion()) {
        CircularProgressIndicator(progress = { 0.25f }, modifier = modifier, strokeWidth = 3.dp, trackColor = track)
    } else {
        CircularProgressIndicator(modifier = modifier, strokeWidth = 3.dp, trackColor = track)
    }
}

/** An empty ring to check off, or one with a check: on a [filled] circle, or only the outline. */
@Composable
internal fun CheckRing(color: Color, modifier: Modifier = Modifier, checked: Boolean = false, filled: Boolean = true) {
    val check = if (checked && filled) MaterialTheme.colorScheme.onPrimary else color
    Canvas(modifier) {
        val unit = size.minDimension / 28f
        val stroke = if (checked) 2f * unit else 3f * unit
        if (checked && filled) {
            drawCircle(color, radius = 13f * unit)
        } else {
            drawCircle(color, radius = 11.5f * unit, style = Stroke(stroke))
        }
        if (checked) {
            val path = Path().apply {
                moveTo(center.x - 5f * unit, center.y + 0.4f * unit)
                lineTo(center.x - 1.6f * unit, center.y + 3.8f * unit)
                lineTo(center.x + 5.2f * unit, center.y - 3f * unit)
            }
            drawPath(path, check, style = Stroke(2.2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private val RING = 28.dp

/** The labels under a row: its project and its pull request, also while it is unfolded or checked off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowLabels(list: TaskList, ctx: RowContext, tinted: Boolean) {
    val group = ctx.groupOf(list)
    val pr = list.pr
    if (group == null && pr == null) {
        Spacer(Modifier.height(9.dp))
        return
    }
    // The 48dp to tap leave room around the labels, so the row needs no padding under them.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (group != null) ProjectLabel(group, enabled = !ctx.selection.active, outlined = tinted) { ctx.onFilter(group) }
        if (pr != null) PrLabel(pr, enabled = !ctx.selection.active, outlined = tinted)
    }
}

/** "Needs you · 3m": the status where no header already says it, the time, and that the thread is
 * muted. [spoken] has the time in full, as a screen reader makes nothing of "3m". */
@Composable
private fun metaLine(row: OpenList.Row.Thread, now: Long, muted: Boolean, spoken: Boolean = false): String? = listOfNotNull(
    if (row.part == OpenList.Part.Open) stringResource(statusLabelRes(row.list)) else null,
    if (spoken) spokenTimeLabel(row.list, now) else shortTimeLabel(row.list, now),
    if (muted) stringResource(R.string.session_muted) else null,
).joinToString(" · ").ifEmpty { null }

/** What Claude asks or reports, or the step it is on. Idle and checked-off threads stay quiet. */
@Composable
private fun aboutLine(row: OpenList.Row.Thread, now: Long): String? = when (row.part) {
    OpenList.Part.Open -> row.list.need ?: row.list.decision?.question ?: row.list.summary
    OpenList.Part.Working -> listOfNotNull(
        stepLabel(row.list),
        row.list.current?.subject ?: row.list.summary ?: activityLine(row.list, now),
    ).joinToString(" · ").ifEmpty { null }
    else -> null
}

/** A small label on a row: an icon, text and its colours. Not a button. */
internal data class Tag(@DrawableRes val icon: Int?, val text: String, val container: Color, val content: Color)

/** "#92" with its state in the tag's colour: green while checks pass or once merged, red when
 * they failed, grey while they run or for a closed one. Screen readers hear the full state. */
@Composable
internal fun prTag(pr: PullRequest): Tag {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        pr.state == PrState.Merged -> colors.secondaryContainer to colors.onSecondaryContainer
        pr.state == PrState.Closed -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        pr.ci == CiState.Failed -> colors.errorContainer to colors.onErrorContainer
        pr.ci == CiState.Passed -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.surfaceContainerHigh to colors.onSurfaceVariant
    }
    return Tag(R.drawable.ic_pull_request, prLabel(pr), container, content)
}

@Composable
internal fun InfoTag(tag: Tag, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            // At least 28dp, and taller when the phone's font size is set larger.
            .heightIn(min = 28.dp)
            .clip(MaterialTheme.shapes.small)
            .background(tag.container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        tag.icon?.let {
            Icon(painterResource(it), contentDescription = null, tint = tag.content, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(tag.text, style = MaterialTheme.typography.labelMedium, color = tag.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** When [list] last changed, short: "now", "4m", "2h", "3d", then "25 Nov". */
@Composable
internal fun shortTimeLabel(list: TaskList, nowMillis: Long): String? = list.updatedMillis()?.let { shortTimeLabel(it, nowMillis) }

@Composable
internal fun shortTimeLabel(millis: Long, nowMillis: Long): String = when (val time = ShortTime.of(millis, nowMillis)) {
    ShortTime.Now -> stringResource(R.string.time_now)
    is ShortTime.Minutes -> stringResource(R.string.time_minutes, time.count)
    is ShortTime.Hours -> stringResource(R.string.time_hours, time.count)
    is ShortTime.Days -> stringResource(R.string.time_days, time.count)
    is ShortTime.Date -> {
        val locale = LocalConfiguration.current.locales[0]
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM")
        java.text.SimpleDateFormat(pattern, locale).format(java.util.Date(time.millis))
    }
}

/** The same in full, in the phone's language: "3 minutes ago". */
@Composable
private fun spokenTimeLabel(list: TaskList, nowMillis: Long): String? = list.updatedMillis()?.let {
    when (ShortTime.of(it, nowMillis)) {
        ShortTime.Now, is ShortTime.Date -> shortTimeLabel(it, nowMillis)
        else -> android.text.format.DateUtils.getRelativeTimeSpanString(it, nowMillis, android.text.format.DateUtils.MINUTE_IN_MILLIS, 0).toString()
    }
}

/** A project's icon on its colour, as picked in claude.ai, in a rounded square. */
@Composable
internal fun ProjectBadge(look: ProjectLook, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val colors = tintColors(look.tint)
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(colors.container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(glyphIcon(look.glyph)), contentDescription = null, tint = colors.content, modifier = Modifier.size(size * 0.55f))
    }
}

@DrawableRes
internal fun glyphIcon(glyph: ProjectLook.Glyph): Int = when (glyph) {
    ProjectLook.Glyph.Folder -> R.drawable.ic_project_folder
    ProjectLook.Glyph.Code -> R.drawable.ic_project_code
    ProjectLook.Glyph.Terminal -> R.drawable.ic_project_terminal
    ProjectLook.Glyph.Calendar -> R.drawable.ic_project_calendar
    ProjectLook.Glyph.Bookmark -> R.drawable.ic_project_bookmark
    ProjectLook.Glyph.Note -> R.drawable.ic_project_note
    ProjectLook.Glyph.Book -> R.drawable.ic_project_book
    ProjectLook.Glyph.Chart -> R.drawable.ic_project_chart
    ProjectLook.Glyph.Home -> R.drawable.ic_project_home
    ProjectLook.Glyph.Mail -> R.drawable.ic_project_mail
    ProjectLook.Glyph.School -> R.drawable.ic_project_school
    ProjectLook.Glyph.Bell -> R.drawable.ic_project_bell
    ProjectLook.Glyph.Sun -> R.drawable.ic_project_sun
    ProjectLook.Glyph.Person -> R.drawable.ic_project_person
    ProjectLook.Glyph.Star -> R.drawable.ic_project_star
    ProjectLook.Glyph.Heart -> R.drawable.ic_project_heart
    ProjectLook.Glyph.Science -> R.drawable.ic_project_science
    ProjectLook.Glyph.Pen -> R.drawable.ic_project_pen
    ProjectLook.Glyph.Lightbulb -> R.drawable.ic_project_lightbulb
    ProjectLook.Glyph.Music -> R.drawable.ic_project_music
    ProjectLook.Glyph.Chat -> R.drawable.ic_project_chat
    ProjectLook.Glyph.Globe -> R.drawable.ic_project_globe
    ProjectLook.Glyph.Rocket -> R.drawable.ic_project_rocket
}
