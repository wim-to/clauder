package to.wim.clauder.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.ui.theme.tintColors

/* A thread's project and pull request, as small labels to tap on its row. */

/** A repository has no look of its own on claude.ai. */
private val repositoryLook = ProjectLook(ProjectLook.Glyph.Code, ProjectLook.Tint.Gray)

/** The icon of [group] on its colour. */
@Composable
internal fun GroupBadge(group: OpenList.Group, size: Dp) = ProjectBadge(group.look ?: repositoryLook, size)

/** The project of a row in its own colour, with its icon. A tap shows only that project. */
@Composable
internal fun ProjectLabel(group: OpenList.Group, enabled: Boolean, outlined: Boolean, onClick: () -> Unit) {
    val look = group.look ?: repositoryLook
    val colors = tintColors(look.tint)
    RowLabel(glyphIcon(look.glyph), group.name, colors.container, colors.content, enabled, outlined, stringResource(R.string.filter_on), onClick = onClick)
}

/** The pull request of a thread, with its checks and review. A tap opens it. */
@Composable
internal fun PrLabel(pr: PullRequest, enabled: Boolean, outlined: Boolean) {
    val context = LocalContext.current
    val tag = prTag(pr)
    // Its words say whether the checks passed, so they wrap with large text instead of being cut off.
    RowLabel(R.drawable.ic_pull_request, tag.text, tag.container, tag.content, enabled, outlined, null, maxLines = 2) { ClaudeApp.openAny(context, pr.url) }
}

/** A small label that is a button: 32dp to see and 48dp to tap. On a coloured row it is [outlined], as
 * its own colour can be close to the row's. [clickLabel] tells screen readers what
 * a tap does when the text alone doesn't. */
@Composable
private fun RowLabel(icon: Int, text: String, container: Color, content: Color, enabled: Boolean, outlined: Boolean, clickLabel: String?, maxLines: Int = 1, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content,
        border = if (outlined) BorderStroke(1.dp, content.copy(alpha = 0.5f)) else null,
        modifier = Modifier.roomWhenWrapped().semantics {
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

/** A one-line label has 8dp around it from its 48dp to tap; one that wrapped fills those, so it gets them here. */
private fun Modifier.roomWhenWrapped() = layout { measurable, constraints ->
    val label = measurable.measure(constraints)
    val room = if (label.height > 48.dp.roundToPx()) 8.dp.roundToPx() else 0
    layout(label.width, label.height + 2 * room) { label.place(0, room) }
}
