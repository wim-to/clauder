package to.wim.clauder.ui.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlowMotionTest {
    @Test
    fun `no animation when animations are removed`() {
        assertFalse(GlowMotion.animates(0f))
        assertTrue(GlowMotion.animates(1f))
        assertTrue(GlowMotion.animates(0.5f))
    }

    @Test
    fun `glow drifts across the card and back`() {
        assertEquals(0.2f, GlowMotion.centerX(0f), 0.001f)
        assertEquals(0.8f, GlowMotion.centerX(0.5f), 0.001f)
        assertEquals(0.2f, GlowMotion.centerX(1f), 0.001f)
    }

    @Test
    fun `glow stays subtle`() {
        for (i in 0..100) {
            val a = GlowMotion.alpha(i / 100f)
            assertTrue(a in 0.08f..0.16f)
        }
    }

    @Test
    fun `cards are out of step and phase stays in range`() {
        assertNotEquals(GlowMotion.cardPhase(0f, 0), GlowMotion.cardPhase(0f, 1))
        for (index in 0..10) {
            val p = GlowMotion.cardPhase(0.9f, index)
            assertTrue(p >= 0f && p < 1f)
        }
    }

    @Test
    fun `still glow sits in the middle`() {
        assertEquals(0.5f, GlowMotion.centerX(GlowMotion.STILL_PHASE), 0.001f)
        assertEquals(0.12f, GlowMotion.alpha(GlowMotion.STILL_PHASE), 0.001f)
    }
}
