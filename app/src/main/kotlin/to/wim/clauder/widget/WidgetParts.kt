package to.wim.clauder.widget

import android.content.Context
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import to.wim.clauder.tasks.ChildLimit
import to.wim.clauder.tasks.RingTone
import to.wim.clauder.tasks.StatusRing
import to.wim.clauder.tasks.tones
import to.wim.clauder.ui.theme.TileDefaults

/** The colour of each part of a ring on a widget. The track's picture is see-through, so a text
 * colour gives a quiet groove on any tile. */
class RingTints(val primary: ColorProvider, val idle: ColorProvider, val error: ColorProvider, val track: ColorProvider) {
    fun of(tone: RingTone): ColorProvider = when (tone) {
        RingTone.Track -> track
        RingTone.Primary -> primary
        RingTone.Idle -> idle
        RingTone.Error -> error
    }

    companion object {
        /** A ring in one colour, for a count on a coloured tile. */
        fun single(color: ColorProvider) = RingTints(color, color, color, color)

        /** The widget's colours: progress in the accent, the groove in the secondary text colour. */
        @Composable
        fun themed(context: Context) = RingTints(
            primary = WidgetPalette.accent(context),
            idle = WidgetPalette.secondaryText,
            error = WidgetPalette.error,
            track = WidgetPalette.secondaryText,
        )
    }
}

/**
 * A status ring on a widget: one white picture per tone, each tinted by the launcher. The colours
 * are not drawn into the picture, so the ring is right after a switch between light and dark or a
 * new wallpaper, also when the app isn't running to draw it again.
 */
@Composable
fun RingImage(context: Context, ring: StatusRing, size: Dp, tints: RingTints) {
    val px = (size.value * context.resources.displayMetrics.density).toInt()
    Box(GlanceModifier.size(size)) {
        ring.tones().forEach { tone ->
            Image(
                ImageProvider(RingBitmap.layer(ring, px, tone)),
                contentDescription = null,
                colorFilter = ColorFilter.tint(tints.of(tone)),
                modifier = GlanceModifier.size(size),
            )
        }
    }
}

/**
 * A column of [items] of any length. A widget column shows only its first ten children
 * ([ChildLimit]), so a longer list becomes columns inside a column. [row] gets the item's place in
 * the whole list.
 */
@Composable
fun <T> ColumnOfAll(items: List<T>, modifier: GlanceModifier = GlanceModifier, first: Int = 0, row: @Composable (index: Int, item: T) -> Unit) {
    val groups = ChildLimit.groups(items)
    Column(modifier) {
        if (groups.size == 1) {
            items.forEachIndexed { i, item -> row(first + i, item) }
        } else {
            var start = first
            groups.forEach { group ->
                ColumnOfAll(group, GlanceModifier.fillMaxWidth(), start, row)
                start += group.size
            }
        }
    }
}

/** The grouped look on a widget, with the app's own measures (`ui/theme/Tiles.kt`). */
object WidgetTiles {
    /** Between the widget's edge and its content. With the system's widget corners (16 to 28dp)
     * a group's 20dp corners then follow the widget's own. */
    val Padding = 8.dp

    /** Between a tile's edge and what is on it. */
    val Inset = 12.dp

    val OuterCorner = TileDefaults.OuterCorner
    val InnerCorner = TileDefaults.InnerCorner
    val Gap = TileDefaults.Gap

    /** The smallest side of anything that can be tapped. */
    val Touch = 48.dp
}

/**
 * A group of tiles under each other: the group clips its outer corners to 20dp, every tile has
 * 4dp corners and a 2dp gap above it that shows the widget's background. [tile] draws one tile's
 * content; the tile itself (colour, corners, tap) is drawn here.
 */
@Composable
fun <T> TileGroup(items: List<T>, @ColorRes color: Int, onClick: (T) -> Action, tile: @Composable RowScope.(T) -> Unit) {
    ColumnOfAll(items, GlanceModifier.fillMaxWidth().cornerRadius(WidgetTiles.OuterCorner)) { index, item ->
        Box(GlanceModifier.fillMaxWidth().padding(top = if (index == 0) 0.dp else WidgetTiles.Gap)) {
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .background(color)
                    .cornerRadius(WidgetTiles.InnerCorner)
                    .clickable(onClick(item))
                    .padding(WidgetTiles.Inset),
                verticalAlignment = Alignment.CenterVertically,
            ) { tile(item) }
        }
    }
}

/** A round button with an icon, on [container]. */
@Composable
fun RoundIconButton(@DrawableRes icon: Int, description: String, @ColorRes container: Int, content: ColorProvider, onClick: Action) {
    Image(
        ImageProvider(icon),
        contentDescription = description,
        colorFilter = ColorFilter.tint(content),
        modifier = GlanceModifier
            .size(WidgetTiles.Touch)
            .background(container)
            .cornerRadius(WidgetTiles.Touch / 2)
            .clickable(onClick)
            .padding(12.dp),
    )
}
