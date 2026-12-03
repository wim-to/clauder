package to.wim.clauder.ui.tasks

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.clauder.tasks.StatusRing
import to.wim.clauder.tasks.TaskList

/**
 * The app icon's segmented ring for one thread (see [StatusRing]). Done segments are filled in
 * primary (outline once the thread went quiet early), the one Claude is on pulses, and the middle
 * holds a dot when the thread waits for you or a check when it is done. It is decorative: the row
 * next to it always says the state in words.
 */
@Composable
fun StatusRingGlyph(list: TaskList, size: Dp, modifier: Modifier = Modifier) {
    StatusRingGlyph(remember(list) { StatusRing.of(list) }, size, modifier)
}

@Composable
fun StatusRingGlyph(ring: StatusRing, size: Dp, modifier: Modifier = Modifier) {
    val pulse = if (ring.active != null) rememberPulse() else null
    val colors = MaterialTheme.colorScheme
    val done = when (ring.kind) {
        StatusRing.Kind.Error -> colors.error
        StatusRing.Kind.Idle -> colors.outline
        else -> colors.primary
    }
    val track = colors.outlineVariant
    val centre = when (ring.kind) {
        StatusRing.Kind.YourTurn -> colors.primary
        StatusRing.Kind.Error -> colors.error
        StatusRing.Kind.Done -> colors.primary
        else -> null
    }
    Canvas(modifier.size(size)) {
        val stroke = this.size.minDimension * STROKE_FRACTION
        val inset = stroke / 2
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        val topLeft = Offset(inset, inset)
        // A whole ring has no gap; otherwise each segment leaves a small one.
        val gap = if (ring.segments == 1) 0f else GAP_DEGREES
        val sweep = 360f / ring.segments
        for (i in 0 until ring.segments) {
            val color = when {
                i < ring.done -> done
                i == ring.active -> colors.primary.copy(alpha = pulse?.value ?: 1f)
                else -> track
            }
            drawArc(
                color = color,
                startAngle = -90f + i * sweep + gap / 2,
                sweepAngle = sweep - gap,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = if (ring.segments == 1) StrokeCap.Butt else StrokeCap.Round),
            )
        }
        val c = center
        val r = this.size.minDimension / 2
        when {
            centre == null -> Unit
            ring.kind == StatusRing.Kind.Done -> {
                // A check mark across the middle.
                val path = Path().apply {
                    moveTo(c.x - r * 0.32f, c.y + r * 0.02f)
                    lineTo(c.x - r * 0.08f, c.y + r * 0.26f)
                    lineTo(c.x + r * 0.34f, c.y - r * 0.22f)
                }
                drawPath(path, centre, style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round))
            }
            else -> drawCircle(centre, radius = r * 0.28f, center = c)
        }
    }
}

/** Breathes between faint and full for the step Claude is on; full and still with animations off. */
@Composable
private fun rememberPulse(): State<Float>? {
    val context = LocalContext.current
    val animates = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    if (!animates) return null
    return rememberInfiniteTransition(label = "ringPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
        label = "ringPulseAlpha",
    )
}

private const val STROKE_FRACTION = 0.13f
private const val GAP_DEGREES = 14f
private const val PULSE_MILLIS = 900

/** The ring sizes rows use. */
object RingSize {
    val Hero = 56.dp
    val Large = 40.dp
    val Medium = 34.dp
    val Small = 32.dp

    /** A thread row that asks, works or failed. */
    val Row = 32.dp

    /** A quiet row: idle or resolved. */
    val Compact = 24.dp
}
