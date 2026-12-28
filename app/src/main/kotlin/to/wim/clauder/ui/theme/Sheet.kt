package to.wim.clauder.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** The top corners of the sheet the content sits on, below the header. */
val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * A page in the style of the Claude app: a large top app bar on `surfaceContainer` with round
 * buttons, and the content on a `surface` sheet with rounded top corners under it. The bar shrinks
 * to one line while the content scrolls. [topBar], when given, takes the bar's place (the
 * selection bar while rows are selected). [floatingToolbar] floats over
 * the sheet at the bottom, in the middle, with snackbars above it. A [small] bar stays one line, for a details page.
 * [header], when given, sits between the bar and the sheet, on the bar's colour.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetScaffold(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
    topBar: (@Composable () -> Unit)? = null,
    snackbarHost: @Composable () -> Unit = {},
    floatingToolbar: @Composable () -> Unit = {},
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
    small: Boolean = false,
    header: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val barColor = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = barColor,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingToolbar,
        floatingActionButtonPosition = FabPosition.Center,
        topBar = topBar ?: {
            val colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor)
            if (small) {
                TopAppBar(title = title, navigationIcon = navigationIcon, actions = { actions() }, scrollBehavior = scrollBehavior, colors = colors)
            } else {
                LargeTopAppBar(title = title, navigationIcon = navigationIcon, actions = { actions() }, scrollBehavior = scrollBehavior, colors = colors)
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(top = padding.calculateTopPadding())
                .fillMaxSize(),
        ) {
            header?.invoke()
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(SheetShape)
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                content(PaddingValues(bottom = padding.calculateBottomPadding()))
            }
        }
    }
}

/** A round button on the header, as in the Claude app: an icon on `surfaceContainerLowest`. */
@Composable
fun RoundIconButton(icon: Int, contentDescription: String?, onClick: () -> Unit, enabled: Boolean = true) {
    val button: @Composable () -> Unit = {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Icon(painterResource(icon), contentDescription = contentDescription)
        }
    }
    if (contentDescription != null) IconTooltip(contentDescription, content = button) else button()
}
