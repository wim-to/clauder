package to.wim.clauder.ui.tasks

import kotlin.math.PI
import kotlin.math.cos

/** Where the soft glow behind a running card sits and how strong it is at a point in its loop.
 * Plain Kotlin so it runs in unit tests; `RunningGlow` draws it. */
object GlowMotion {
    /** One slow loop: the glow drifts across the card and back. */
    const val PERIOD_MILLIS = 7_000

    private const val MIN_X = 0.2f
    private const val MAX_X = 0.8f
    private const val MIN_ALPHA = 0.08f
    private const val MAX_ALPHA = 0.16f

    /** Cards start at different points of the loop so they don't glow in step. */
    private const val STAGGER = 0.37f

    /** Android sets the animator duration scale to 0 when "Remove animations" is on. */
    fun animates(animatorScale: Float): Boolean = animatorScale > 0f

    /** The card's own phase, 0..1, given the shared loop's [phase] and the card's place in the bar. */
    fun cardPhase(phase: Float, index: Int): Float = ((phase + index * STAGGER) % 1f + 1f) % 1f

    /** 0 at the start and end of the loop, 1 halfway, eased like a slow breath. */
    private fun wave(phase: Float): Float = (1f - cos(2 * PI * phase).toFloat()) / 2f

    /** Horizontal centre of the glow as a fraction of the card's width. */
    fun centerX(phase: Float): Float = MIN_X + (MAX_X - MIN_X) * wave(phase)

    /** Opacity of the glow's centre. */
    fun alpha(phase: Float): Float = MIN_ALPHA + (MAX_ALPHA - MIN_ALPHA) * wave(phase)

    /** The point in the loop shown when animations are off: centred, at middle strength. */
    const val STILL_PHASE = 0.25f
}
