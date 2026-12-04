package to.wim.clauder.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceTheme
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import to.wim.clauder.R
import to.wim.clauder.ui.theme.DarkColors
import to.wim.clauder.ui.theme.LightColors

/**
 * The widgets' colours. They come from the wallpaper (the system's palette), like the owner's
 * other widgets, whatever the app's own Dynamic color setting says: a tinted page, tiles one step
 * stronger, near-black or near-white text, a softer colour for the lines under it and an accent
 * for a section that needs you.
 *
 * Fills are colour resources (`res/values/colors.xml` and `values-night`) and the text colours are
 * the widget theme's, which are the same system colours, so the launcher resolves them: light,
 * dark and a new wallpaper show without a redraw. Only [accent] is read when the widget is drawn
 * (the library offers no other way to name a system colour for text); it has both its light and
 * its dark value, and follows a new wallpaper at the next redraw.
 */
object WidgetPalette {
    /** The widget's background: system_accent2_50, dark system_accent2_800. */
    val page = R.color.widget_page

    /** A tile: system_accent2_100, dark system_accent2_700. */
    val tile = R.color.widget_tile

    /** The tile of what waits on you (system_accent1_100, dark system_accent1_700) and the round
     * New note button (system_accent2_200, dark system_accent2_600); [text] goes on both. */
    val urgent = R.color.widget_urgent
    val button = R.color.widget_button

    /** Text: system_neutral1_900, dark system_neutral1_100. */
    val text: ColorProvider
        @Composable get() = GlanceTheme.colors.onSurface

    /** Secondary text: system_neutral2_700, dark system_neutral2_200. */
    val secondaryText: ColorProvider
        @Composable get() = GlanceTheme.colors.onSurfaceVariant

    /** The accent, for a label that needs you and the rings: system_accent1_600, dark system_accent1_100. */
    fun accent(context: Context): ColorProvider = ColorProvider(
        day = Color(context.getColor(android.R.color.system_accent1_600)),
        night = Color(context.getColor(android.R.color.system_accent1_100)),
    )

    /** A failed thread's ring keeps Clauder's own red: the wallpaper has no colour for an error. */
    val error: ColorProvider = ColorProvider(day = LightColors.error, night = DarkColors.error)
}
