package to.wim.clauder.ui.theme

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import to.wim.clauder.ui.tasks.GlowMotion

/** True when the user turned animations off (Remove animations, or an animator scale of 0). */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        !GlowMotion.animates(Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f))
    }
}

/** How far an expand arrow has turned: it swings round with the theme's spring, or jumps with animations off. */
@Composable
fun arrowRotation(open: Boolean): Float {
    val spec = if (rememberReducedMotion()) snap() else MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val rotation by animateFloatAsState(if (open) 180f else 0f, spec, label = "arrow")
    return rotation
}

/** Content that opens under a row: it grows and fades in, or is just there with animations off. */
@Composable
fun Unfolding(open: Boolean, content: @Composable AnimatedVisibilityScope.() -> Unit) {
    val motion = MaterialTheme.motionScheme
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = open,
        enter = if (reduced) EnterTransition.None else expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(motion.defaultEffectsSpec()),
        exit = if (reduced) ExitTransition.None else shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top) + fadeOut(motion.fastEffectsSpec()),
        content = content,
    )
}

/** Material 3 Expressive's morphing loading shape, for a short wait; it stands still with animations off. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingShape(modifier: Modifier = Modifier) {
    if (rememberReducedMotion()) LoadingIndicator(progress = { 1f }, modifier = modifier) else LoadingIndicator(modifier)
}
