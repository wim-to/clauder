package to.wim.clauder.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import to.wim.clauder.tasks.RingTone
import to.wim.clauder.tasks.StatusRing
import to.wim.clauder.tasks.glyphTone
import to.wim.clauder.tasks.segmentTone
import to.wim.clauder.ui.theme.DarkColors
import to.wim.clauder.ui.theme.LightColors

/** The colours a ring is drawn in, as ARGB ints. */
data class RingColors(val primary: Int, val idle: Int, val track: Int, val error: Int) {
    companion object {
        /** Clauder's own colours, light or dark as the phone is now (for notifications). */
        fun app(context: Context): RingColors {
            val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val scheme = if (dark) DarkColors else LightColors
            return RingColors(scheme.primary.toArgb(), scheme.outline.toArgb(), scheme.outlineVariant.toArgb(), scheme.error.toArgb())
        }
    }
}

/**
 * The status ring as a bitmap, for the widget and notifications, which can't draw it themselves.
 * It matches the app's `StatusRingGlyph`, without the pulse: the step Claude is on is drawn full.
 */
object RingBitmap {
    private const val STROKE_FRACTION = 0.13f
    private const val GAP_DEGREES = 14f

    /** A ring is a small glyph; this keeps a wrong size from making a bitmap a widget can't carry. */
    private const val MAX_SIZE_PX = 512

    /** How strong the track is in a [layer]: the launcher colours it with a text colour. */
    private const val TRACK_LAYER_ALPHA = 0x47

    private const val WHITE = 0xFFFFFFFF.toInt()

    private data class LayerKey(val ring: StatusRing, val sizePx: Int, val tone: RingTone)

    // Rows often show the same ring. One bitmap per shape is shared by all of them, which keeps a
    // widget with many rows far below the size the system allows for its pictures.
    private val layers = LruCache<LayerKey, Bitmap>(48)

    /** The whole ring in [colors], for a notification's large icon. */
    fun draw(ring: StatusRing, sizePx: Int, colors: RingColors): Bitmap = paint(ring, sizePx) { tone ->
        when (tone) {
            RingTone.Track -> colors.track
            RingTone.Primary -> colors.primary
            RingTone.Idle -> colors.idle
            RingTone.Error -> colors.error
        }
    }

    /**
     * Only the parts of the ring that have [tone], in white, for a widget: it stacks one picture
     * per tone ([tones]) and tints each, so the colours follow light and dark by themselves. The
     * bitmap is shared, so it must not be changed.
     */
    fun layer(ring: StatusRing, sizePx: Int, tone: RingTone): Bitmap {
        val key = LayerKey(ring, sizePx.coerceIn(1, MAX_SIZE_PX), tone)
        layers.get(key)?.let { return it }
        val ink = if (tone == RingTone.Track) (TRACK_LAYER_ALPHA shl 24) or (WHITE and 0x00FFFFFF) else WHITE
        return paint(ring, key.sizePx) { if (it == tone) ink else null }.also { layers.put(key, it) }
    }

    /** Draws the parts of [ring] for which [colorOf] gives a colour. */
    private fun paint(ring: StatusRing, sizePx: Int, colorOf: (RingTone) -> Int?): Bitmap {
        val side = sizePx.coerceIn(1, MAX_SIZE_PX)
        val bitmap = createBitmap(side, side)
        val canvas = Canvas(bitmap)
        val size = side.toFloat()
        val stroke = size * STROKE_FRACTION
        val segments = ring.segments.coerceAtLeast(1)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = if (segments == 1) Paint.Cap.BUTT else Paint.Cap.ROUND
        }
        val oval = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
        val gap = if (segments == 1) 0f else GAP_DEGREES
        val sweep = 360f / segments
        for (i in 0 until segments) {
            paint.color = colorOf(ring.segmentTone(i)) ?: continue
            canvas.drawArc(oval, -90f + i * sweep + gap / 2, sweep - gap, false, paint)
        }
        val glyph = ring.glyphTone()?.let(colorOf) ?: return bitmap
        val c = size / 2
        val r = size / 2
        paint.color = glyph
        if (ring.kind == StatusRing.Kind.Done) {
            paint.strokeWidth = stroke * 0.9f
            paint.strokeCap = Paint.Cap.ROUND
            val path = Path().apply {
                moveTo(c - r * 0.32f, c + r * 0.02f)
                lineTo(c - r * 0.08f, c + r * 0.26f)
                lineTo(c + r * 0.34f, c - r * 0.22f)
            }
            canvas.drawPath(path, paint)
        } else {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(c, c, r * 0.28f, paint)
        }
        return bitmap
    }
}
