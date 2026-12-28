package to.wim.clauder.ui.tasks

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import to.wim.clauder.R
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.ui.theme.IconTooltip
import to.wim.clauder.ui.theme.readableWidth

/** What the toolbar covers at the bottom of the list: its height and the space under it. */
internal val ViewToolbarSpace = 80.dp

/**
 * The floating toolbar at the bottom: Threads, PRs and Library, for all projects or the chosen one.
 * With large text only the one that shows has its name beside its icon, so the bar fits the screen.
 * Material's floating toolbar in look, but not its component: that one can fold, and tells screen
 * readers so.
 */
@Composable
internal fun ViewToolbar(view: OpenList.View, onView: (OpenList.View) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val roomy = LocalWindowInfo.current.containerDpSize.width / LocalDensity.current.fontScale >= 340.dp
    Surface(
        shape = CircleShape,
        // A step darker than the tiles that scroll under it.
        color = colors.surfaceContainerHighest,
        contentColor = colors.onSurface,
        shadowElevation = 4.dp,
    ) {
        Row(
            Modifier.padding(8.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OpenList.View.entries.forEach { ViewButton(it, selected = it == view, named = roomy || it == view) { onView(it) } }
        }
    }
}

@DrawableRes
private fun viewIcon(view: OpenList.View): Int = when (view) {
    OpenList.View.Threads -> R.drawable.ic_sessions
    OpenList.View.PullRequests -> R.drawable.ic_pull_request
    OpenList.View.Library -> R.drawable.ic_output
}

/** One of the toolbar's choices; the chosen one looks like the chosen filter. */
@Composable
private fun ViewButton(view: OpenList.View, selected: Boolean, named: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(
        when (view) {
            OpenList.View.Threads -> R.string.view_threads
            OpenList.View.PullRequests -> R.string.view_prs
            OpenList.View.Library -> R.string.view_library
        },
    )
    val button: @Composable () -> Unit = {
        Surface(
            selected = selected,
            onClick = onClick,
            shape = CircleShape,
            color = if (selected) colors.onPrimaryContainer else Color.Transparent,
            contentColor = if (selected) colors.primaryContainer else colors.onSurface,
            modifier = Modifier.semantics {
                role = Role.Tab
                contentDescription = name
            },
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(viewIcon(view)), contentDescription = null, modifier = Modifier.size(20.dp))
                if (named) {
                    val label = if (view == OpenList.View.PullRequests) stringResource(R.string.view_prs_short) else name
                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                }
            }
        }
    }
    if (named) button() else IconTooltip(name, content = button)
}

/** In place of rows, while no thread has a pull request, or none delivered a page or file. */
@Composable
internal fun NothingDelivered(view: OpenList.View) {
    val prs = view == OpenList.View.PullRequests
    Column(
        Modifier.readableWidth().fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(viewIcon(view)), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
        Text(
            stringResource(if (prs) R.string.prs_empty else R.string.library_empty),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (!prs) {
            Text(
                stringResource(R.string.library_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
