package to.wim.clauder.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import to.wim.clauder.tasks.ChildLimit
import to.wim.clauder.tasks.RingTone
import to.wim.clauder.tasks.StatusRing
import to.wim.clauder.tasks.tones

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

        /** The widget theme's colours, as the app's own ring uses them. */
        @Composable
        fun themed() = RingTints(
            primary = GlanceTheme.colors.primary,
            idle = GlanceTheme.colors.outline,
            error = GlanceTheme.colors.error,
            track = GlanceTheme.colors.onSurfaceVariant,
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
