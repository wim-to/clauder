package to.wim.clauder.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import to.wim.clauder.tasks.StatusRing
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

    fun draw(ring: StatusRing, sizePx: Int, colors: RingColors): Bitmap {
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        val size = sizePx.toFloat()
        val stroke = size * STROKE_FRACTION
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = if (ring.segments == 1) Paint.Cap.BUTT else Paint.Cap.ROUND
        }
        val oval = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
        val gap = if (ring.segments == 1) 0f else GAP_DEGREES
        val sweep = 360f / ring.segments
        val done = when (ring.kind) {
            StatusRing.Kind.Error -> colors.error
            StatusRing.Kind.Idle -> colors.idle
            else -> colors.primary
        }
        for (i in 0 until ring.segments) {
            paint.color = when {
                i < ring.done -> done
                i == ring.active -> colors.primary
                else -> colors.track
            }
            canvas.drawArc(oval, -90f + i * sweep + gap / 2, sweep - gap, false, paint)
        }
        val c = size / 2
        val r = size / 2
        when (ring.kind) {
            StatusRing.Kind.Done -> {
                paint.color = colors.primary
                paint.strokeWidth = stroke * 0.9f
                paint.strokeCap = Paint.Cap.ROUND
                val path = Path().apply {
                    moveTo(c - r * 0.32f, c + r * 0.02f)
                    lineTo(c - r * 0.08f, c + r * 0.26f)
                    lineTo(c + r * 0.34f, c - r * 0.22f)
                }
                canvas.drawPath(path, paint)
            }
            StatusRing.Kind.YourTurn, StatusRing.Kind.Error -> {
                paint.style = Paint.Style.FILL
                paint.color = if (ring.kind == StatusRing.Kind.Error) colors.error else colors.primary
                canvas.drawCircle(c, c, r * 0.28f, paint)
            }
            else -> Unit
        }
        return bitmap
    }
}
