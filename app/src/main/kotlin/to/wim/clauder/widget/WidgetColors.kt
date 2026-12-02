package to.wim.clauder.widget

import androidx.compose.runtime.Composable
import androidx.glance.GlanceTheme
import androidx.glance.color.ColorProvider
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import to.wim.clauder.ui.theme.DarkColors
import to.wim.clauder.ui.theme.LightColors

/** Clauder's own colours, or the wallpaper's when the user turned on Dynamic color. */
fun widgetColors(dynamic: Boolean): ColorProviders? =
    if (dynamic) null else ColorProviders(light = LightColors, dark = DarkColors)

/** The widget's page and card colours. With Clauder's own colours they are the Sessions screen's
 * (surface, and surfaceContainerLow for cards, on which primary text meets WCAG AA); with Dynamic
 * color, the system widget background and surfaceVariant. */
class WidgetSurfaces(val page: ColorProvider, val card: ColorProvider)

@Composable
fun widgetSurfaces(dynamic: Boolean): WidgetSurfaces = if (dynamic) {
    WidgetSurfaces(GlanceTheme.colors.widgetBackground, GlanceTheme.colors.surfaceVariant)
} else {
    WidgetSurfaces(
        page = ColorProvider(day = LightColors.surface, night = DarkColors.surface),
        card = ColorProvider(day = LightColors.surfaceContainerLow, night = DarkColors.surfaceContainerLow),
    )
}
