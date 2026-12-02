package to.wim.clauder.ui.tasks

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** The shared loop for the glow behind running cards, 0..1. It stands still when the user turned
 * animations off (Settings, Accessibility, Remove animations). */
@Composable
fun rememberGlowPhase(): State<Float>? {
    val context = LocalContext.current
    val animates = remember(context) {
        GlowMotion.animates(Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f))
    }
    if (!animates) return null
    return rememberInfiniteTransition(label = "runningGlow").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(GlowMotion.PERIOD_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "runningGlowPhase",
    )
}

/** A soft primary-coloured glow that drifts slowly behind a running card. Only the drawing reads
 * [phase], so the card itself doesn't recompose on every frame. Without [phase] the glow stays still. */
@Composable
fun Modifier.runningGlow(phase: State<Float>?, index: Int): Modifier {
    val color = MaterialTheme.colorScheme.primary
    return drawBehind {
        val p = if (phase == null) GlowMotion.STILL_PHASE else GlowMotion.cardPhase(phase.value, index)
        val alpha = GlowMotion.alpha(p)
        val center = Offset(size.width * GlowMotion.centerX(p), size.height * 0.35f)
        drawRect(
            Brush.radialGradient(
                colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                center = center,
                radius = size.width * 0.6f,
            ),
        )
    }
}
