package to.wim.clauder.ui.tasks

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import to.wim.clauder.R
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.ProjectLibrary
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.Selection
import to.wim.clauder.tasks.SessionsLayout
import to.wim.clauder.tasks.ShortTime
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.TileDefaults
import to.wim.clauder.ui.theme.readableWidth
import to.wim.clauder.ui.theme.tintColors

/* The thread list the Sessions screen and a project's page share, in the Claude app's style:
 * sections that fold ("Working · 2"), and rows with the ring, the title and its time, a preview
 * line and tags for the pull request and what the thread delivered. */

/** What every thread row shares: the selection, what a tap or button does, and whether rows say
 * which project they belong to (not on a project's own page). */
internal class RowContext(
    val selection: RowSelection,
    val onOpenThread: (String) -> Unit,
    val onAction: (TaskList, RowAction) -> Unit,
    val showProject: Boolean,
    val muted: Set<String> = emptySet(),
)

/** The rows of [SessionsLayout] in a lazy list. A tap on a section's title folds it
 * ([onToggleSection]); "Show N more" calls [onShowMore]. [notice] shows above the first row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ThreadSections(
    rows: List<SessionsLayout.Row>,
    ctx: RowContext,
    onToggleSection: (SessionsLayout.Section) -> Unit,
    onShowMore: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    notice: (@Composable () -> Unit)? = null,
) {
    val now = rememberNow()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 8.dp,
            bottom = 16.dp + contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (notice != null) item(key = "notice", contentType = "notice") { notice() }
        items(rows, key = SessionsLayout::key, contentType = { it::class.simpleName }) { row ->
            when (row) {
                is SessionsLayout.Row.Header -> SectionHeader(
                    row,
                    first = row == rows.first(),
                    keys = SessionsLayout.sectionKeys(rows, row.section),
                    selection = ctx.selection,
                    onToggle = { onToggleSection(row.section) },
                )
                is SessionsLayout.Row.WorkingPanel -> WorkingPanel(row.lists, now, ctx)
                is SessionsLayout.Row.Thread -> ThreadRow(row.list, row.section, now, ctx)
                is SessionsLayout.Row.More -> TextButton(
                    onClick = onShowMore,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.readableWidth(),
                ) {
                    Text(
                        stringResource(R.string.show_more, row.hidden),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Which sections are folded and whether every resolved thread shows, kept while the screen
 * turns. Every section starts open; Resolved shows its newest few until "Show N more". */
internal class SectionFolds(collapsedText: MutableState<String>, allResolved: MutableState<Boolean>) {
    private var text by collapsedText
    var allResolved by allResolved
        private set
    val collapsed: Set<SessionsLayout.Section> get() = SessionsLayout.decode(text)

    fun toggle(section: SessionsLayout.Section) {
        text = SessionsLayout.encode(SessionsLayout.toggle(collapsed, section))
    }

    fun showAll() {
        allResolved = true
    }
}

@Composable
internal fun rememberSectionFolds(key: String = ""): SectionFolds {
    val text = rememberSaveable(key) { mutableStateOf("") }
    val all = rememberSaveable(key) { mutableStateOf(false) }
    return remember(text, all) { SectionFolds(text, all) }
}

/** The time, re-read every minute so "4m" moves on. */
@Composable
internal fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * A section's title and count, "Working · 2", with an arrow after it: a tap folds or opens the
 * section. Waiting on you is in the primary colour, Failed in the error colour. While rows are
 * selected, a section with rows shown ([keys]) gets a checkbox, and a tap selects all its rows.
 */
@Composable
private fun SectionHeader(
    row: SessionsLayout.Row.Header,
    first: Boolean,
    keys: List<String>,
    selection: RowSelection,
    onToggle: () -> Unit,
) {
    val selecting = selection.active && keys.isNotEmpty()
    val label = stringResource(sectionLabelRes(row.section))
    val color = when (row.section) {
        SessionsLayout.Section.WaitingOnYou -> MaterialTheme.colorScheme.primary
        SessionsLayout.Section.Failed -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val state = stringResource(if (row.open) R.string.section_expanded else R.string.section_collapsed)
    Row(Modifier.readableWidth().padding(top = if (first) 0.dp else 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .then(
                    if (selecting) {
                        Modifier.clickable(role = Role.Checkbox, onClickLabel = stringResource(R.string.select_section, label)) {
                            selection.toggleAll(keys)
                        }
                    } else {
                        Modifier.clickable(role = Role.Button, onClick = onToggle)
                    },
                )
                .padding(horizontal = 8.dp)
                .semantics(mergeDescendants = true) {
                    heading()
                    if (!selecting) stateDescription = state
                },
        ) {
            if (selecting) SectionMark(Selection.state(selection.selected, keys), Modifier.padding(end = 8.dp))
            Text(
                stringResource(R.string.section_count, label, row.count),
                style = MaterialTheme.typography.titleSmall,
                color = color,
            )
            if (!selecting) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.padding(start = 2.dp).size(20.dp).rotate(if (row.open) 0f else -90f),
                )
            }
        }
    }
}

/** Everything Claude is working on, as one group of cards, each with its own slow glow. */
@Composable
private fun WorkingPanel(lists: List<TaskList>, now: Long, ctx: RowContext) {
    val glow = rememberGlowPhase()
    Column(
        Modifier
            .readableWidth()
            .clip(TileDefaults.GroupShape),
        verticalArrangement = Arrangement.spacedBy(TileDefaults.Gap),
    ) {
        lists.forEachIndexed { index, list ->
            ThreadRow(
                list,
                SessionsLayout.Section.Working,
                now,
                ctx,
                background = TileDefaults.color,
                shape = TileDefaults.TileShape,
                glow = RowGlow(glow, index),
            )
        }
    }
}

/** The glow on a running card: the shared loop and the card's place in its group. */
private class RowGlow(val phase: State<Float>?, val index: Int)

/**
 * One thread: its ring, the serif title with its time at the end, a preview line (what Claude
 * asks, what it does now, or nothing for a quiet thread) and tags (pull request, what it
 * delivered, muted), then its buttons (Mark as read, Resolve, open in Claude). A tap opens the
 * details page, a long press starts a selection: then a checkbox takes the ring's place, the
 * buttons step aside and a tap selects the row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadRow(
    list: TaskList,
    section: SessionsLayout.Section,
    now: Long,
    ctx: RowContext,
    background: Color = MaterialTheme.colorScheme.surface,
    shape: Shape = MaterialTheme.shapes.large,
    glow: RowGlow? = null,
) {
    val selecting = ctx.selection.active
    val selected = list.key in ctx.selection.selected
    val asks = section == SessionsLayout.Section.WaitingOnYou || section == SessionsLayout.Section.ReadyForReview
    val quiet = section == SessionsLayout.Section.Idle || section == SessionsLayout.Section.Resolved
    val container = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        section == SessionsLayout.Section.WaitingOnYou -> MaterialTheme.colorScheme.primaryContainer
        else -> background
    }
    // Text and icons take the role that belongs to the row's container, so they stay readable in
    // every theme, wallpaper colours included.
    val tinted = selected || section == SessionsLayout.Section.WaitingOnYou
    val onContainer = when {
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        section == SessionsLayout.Section.WaitingOnYou -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val titleColor = if (tinted) onContainer else MaterialTheme.colorScheme.onSurface
    val preview = previewLine(list, section, now, ctx.showProject)
    val tags = tags(list, list.key in ctx.muted)
    Row(
        verticalAlignment = if (quiet && preview == null && tags.isEmpty()) Alignment.CenterVertically else Alignment.Top,
        modifier = Modifier
            .readableWidth()
            .clip(shape)
            .background(container)
            .then(if (glow != null && !selected) Modifier.runningGlow(glow.phase, glow.index) else Modifier)
            .rowGestures(list, ctx.selection, onOpen = { ctx.onOpenThread(list.key) }, onAction = ctx.onAction)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
    ) {
        val ring = if (quiet) RingSize.Compact else RingSize.Row
        if (selecting) {
            Box(Modifier.size(ring), contentAlignment = Alignment.Center) { SelectionMark(selected) }
        } else {
            StatusRingGlyph(list, ring, Modifier.padding(top = if (quiet) 0.dp else 2.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(
            Modifier.weight(1f).padding(top = 2.dp, end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            TitleLine(list, now, titleColor, onContainer)
            preview?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = onContainer,
                    maxLines = if (asks) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) { tags.forEach { InfoTag(it) } }
            }
        }
        if (!selecting) {
            RowButtons(list, ctx.onAction, onContainer)
            OpenInClaudeButton(list, onContainer)
        }
    }
}

/** The serif title and the short time at the end ("4m", "2h", "25 Nov"). */
@Composable
private fun TitleLine(list: TaskList, now: Long, titleColor: Color, timeColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            list.title,
            style = rowTitleStyle,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.weight(0.0001f).width(8.dp))
        shortTimeLabel(list, now)?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = timeColor,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** The line under the title: what Claude asks (waiting, ready for review), the step and what it
 * does (working), why it stopped (failed), nothing for idle and resolved threads. On the Sessions
 * screen the project's name comes first. */
@Composable
private fun previewLine(list: TaskList, section: SessionsLayout.Section, now: Long, showProject: Boolean): String? {
    val about = when (section) {
        SessionsLayout.Section.WaitingOnYou, SessionsLayout.Section.ReadyForReview -> list.need ?: list.summary
        SessionsLayout.Section.Working -> listOfNotNull(
            stepLabel(list),
            list.current?.subject ?: list.summary ?: activityLine(list, now),
        ).joinToString(" · ").ifEmpty { null }
        SessionsLayout.Section.Failed -> list.summary
        else -> null
    }
    val project = list.group?.takeIf { showProject }
    return listOfNotNull(project, about).joinToString(" · ").ifEmpty { null }
}

/** A small label on a row: an icon, text and its colours. Not a button. */
internal data class Tag(@DrawableRes val icon: Int?, val text: String, val container: Color, val content: Color)

@Composable
private fun tags(list: TaskList, muted: Boolean): List<Tag> {
    val colors = MaterialTheme.colorScheme
    val delivered = ProjectLibrary.delivered(list).size
    return listOfNotNull(
        list.pr?.let { prTag(it) },
        delivered.takeIf { it > 0 }?.let {
            Tag(R.drawable.ic_output, pluralStringResource(R.plurals.outputs_count, it, it), colors.surfaceContainerHigh, colors.onSurfaceVariant)
        },
        if (muted) Tag(R.drawable.ic_notifications_off, stringResource(R.string.session_muted), colors.surfaceContainerHigh, colors.onSurfaceVariant) else null,
    )
}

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
            .clip(MaterialTheme.shapes.medium)
            .background(tag.container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        tag.icon?.let {
            Icon(painterResource(it), contentDescription = null, tint = tag.content, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(tag.text, style = MaterialTheme.typography.labelMedium, color = tag.content, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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

/** Opens the thread in the Claude app, from the end of every row. */
@Composable
internal fun OpenInClaudeButton(list: TaskList, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val context = LocalContext.current
    IconTooltip(stringResource(R.string.session_open)) {
        IconButton(onClick = { ClaudeApp.open(context, openUrl(list)) }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                painterResource(R.drawable.ic_open_in_new),
                contentDescription = stringResource(R.string.session_open),
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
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
