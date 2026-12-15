package to.wim.clauder.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.PlainTooltip
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import to.wim.clauder.R

// Design kit for this app. It needs R.drawable.ic_arrow_back.

/**
 * A large top app bar with a bold title that shrinks into the bar on scroll. Once content
 * scrolls under it, the bar takes a tone between the page and the tiles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoldLargeTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    val type = MaterialTheme.typography
    // The bar reads its title styles from the theme: headlineMedium when open, titleLarge when closed.
    MaterialTheme(
        typography =
            type.copy(
                headlineMedium = type.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
                titleLarge = type.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            ),
    ) {
        LargeTopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            scrollBehavior = scrollBehavior,
        )
    }
}

/** The Back button of a page: an arrow in a round container, so it stands apart from the title. */
@Composable
fun BackButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconTooltip(label) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            modifier = modifier,
            colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
        ) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = label)
        }
    }
}

/** Shows [label] in a plain tooltip when the icon button in [content] is long-pressed or hovered. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconTooltip(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // TooltipBox wraps the anchor in its own Box, so a parent-scope modifier such as align() goes on an outer Box.
    Box(modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
            content = content,
        )
    }
}

