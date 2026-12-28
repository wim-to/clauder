package to.wim.clauder.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.clauder.R
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.OutputLink
import to.wim.clauder.tasks.ProjectLibrary
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.TileDefaults
import to.wim.clauder.ui.theme.readableWidth
import to.wim.clauder.ui.theme.tilePosition
import to.wim.clauder.ui.theme.tintColors

/* A thread's project, pull request, pages and files: as small labels to tap on its row, and as rows of
 * their own in the Pull requests and Library parts of the list. */

/** A repository has no look of its own on claude.ai. */
private val repositoryLook = ProjectLook(ProjectLook.Glyph.Code, ProjectLook.Tint.Gray)

/** The icon of [group] on its colour. */
@Composable
internal fun GroupBadge(group: OpenList.Group, size: Dp) = ProjectBadge(group.look ?: repositoryLook, size)

/** The project of a row in its own colour, with its icon. A tap shows only that project. */
@Composable
internal fun ProjectLabel(group: OpenList.Group, enabled: Boolean, onClick: () -> Unit) {
    val look = group.look ?: repositoryLook
    val colors = tintColors(look.tint)
    RowLabel(glyphIcon(look.glyph), group.name, colors.container, colors.content, enabled, stringResource(R.string.filter_on), onClick = onClick)
}

/** What [list] delivered: its pull request with its checks, and its page or file, or how many there
 * are, which unfolds the row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowScope.DeliveredLabels(list: TaskList, enabled: Boolean, onUnfold: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    list.pr?.let { pr ->
        val tag = prTag(pr)
        // Its words say whether the checks passed, so they wrap with large text instead of being cut off.
        RowLabel(R.drawable.ic_pull_request, tag.text, tag.container, tag.content, enabled, null, maxLines = 2) { ClaudeApp.openAny(context, pr.url) }
    }
    val outputs = ProjectLibrary.delivered(list)
    val single = outputs.singleOrNull()
    if (single != null) {
        RowLabel(R.drawable.ic_output, outputLabel(single), colors.surface, colors.onSurface, enabled, null) { ClaudeApp.openAny(context, single.url) }
    } else if (outputs.isNotEmpty()) {
        val text = pluralStringResource(R.plurals.delivered_count, outputs.size, outputs.size)
        RowLabel(R.drawable.ic_output, text, colors.surface, colors.onSurface, enabled, stringResource(R.string.details_of, list.title), onClick = onUnfold)
    }
}

/** The title of a page or file. One outside claude.ai says first where it leads. */
@Composable
private fun outputLabel(link: OutputLink): String {
    val title = link.title ?: stringResource(R.string.action_open_link)
    return link.externalHost?.let { stringResource(R.string.summary_line, it, title) } ?: title
}

/** A small label that is a button: 32dp to see and 48dp to tap. [clickLabel] tells screen readers what
 * a tap does when the text alone doesn't. */
@Composable
private fun RowLabel(icon: Int, text: String, container: Color, content: Color, enabled: Boolean, clickLabel: String?, maxLines: Int = 1, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content,
        modifier = Modifier.semantics {
            role = Role.Button
            if (clickLabel != null) onClick(clickLabel, null)
        },
    ) {
        Row(
            Modifier.heightIn(min = 32.dp).widthIn(max = if (maxLines == 1) 220.dp else Dp.Unspecified).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A pull request: the thread it came from, how its checks and review are, and its project. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrRow(row: OpenList.Row.Pr, ctx: RowContext) {
    val pr = row.item.pr
    DeliveredRow(R.drawable.ic_pull_request, row.item.thread, pr.url, row.index, row.count, ctx, title = {
        Text(row.item.thread.title, style = rowTitleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }) {
        // The row already starts with the pull request icon.
        InfoTag(prTag(pr).copy(icon = null))
        pr.review?.let {
            Text(reviewLabel(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A page or file: its title, the site it leads to outside claude.ai, its thread and its project. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OutputRow(row: OpenList.Row.Output, ctx: RowContext) {
    val (link, thread) = row.item
    DeliveredRow(R.drawable.ic_output, thread, link.url, row.index, row.count, ctx, title = {
        Text(
            link.title ?: stringResource(R.string.action_open_link),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            link.externalHost?.let { stringResource(R.string.summary_line, it, thread.title) } ?: thread.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    })
}

/** Something [thread] delivered, on its tile: a tap opens [url], the button at the end the thread in
 * the Claude app. While rows are selected it only shows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeliveredRow(
    icon: Int,
    thread: TaskList,
    url: String,
    index: Int,
    count: Int,
    ctx: RowContext,
    title: @Composable () -> Unit,
    labels: (@Composable FlowRowScope.() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val enabled = !ctx.selection.active
    val group = ctx.groupOf(thread)
    Row(
        Modifier
            .readableWidth()
            .clip(TileDefaults.shape(tilePosition(index, count)))
            .background(TileDefaults.color)
            .clickable(enabled = enabled, role = Role.Button) { ClaudeApp.openAny(context, url) }
            .padding(start = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 6.dp).size(48.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
        }
        Column(
            Modifier.weight(1f).heightIn(min = 60.dp).padding(start = 6.dp, end = 4.dp, top = 12.dp, bottom = if (group == null) 12.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            title()
            if (group != null || labels != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (group != null) ProjectLabel(group, enabled) { ctx.onFilter(group) }
                    labels?.invoke(this)
                }
            }
        }
        if (enabled) {
            IconTooltip(stringResource(R.string.session_open), Modifier.padding(top = 6.dp)) {
                IconButton(onClick = { ClaudeApp.open(context, openUrl(thread)) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        painterResource(R.drawable.ic_project_chat),
                        contentDescription = stringResource(R.string.session_open),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
