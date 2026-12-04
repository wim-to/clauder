package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RingToneTest {
    @Test
    fun `a working ring has done and active segments in primary and the rest as track`() {
        val ring = StatusRing(5, 2, 2, StatusRing.Kind.Working)
        assertEquals(
            listOf(RingTone.Primary, RingTone.Primary, RingTone.Primary, RingTone.Track, RingTone.Track),
            (0 until 5).map { ring.segmentTone(it) },
        )
        assertNull(ring.glyphTone())
        assertEquals(listOf(RingTone.Track, RingTone.Primary), ring.tones())
    }

    @Test
    fun `your turn has a primary dot, also with nothing done`() {
        val ring = StatusRing(1, 0, null, StatusRing.Kind.YourTurn)
        assertEquals(RingTone.Track, ring.segmentTone(0))
        assertEquals(RingTone.Primary, ring.glyphTone())
        assertEquals(listOf(RingTone.Track, RingTone.Primary), ring.tones())
    }

    @Test
    fun `a done ring is all primary and needs no track picture`() {
        val ring = StatusRing(3, 3, null, StatusRing.Kind.Done)
        assertEquals(RingTone.Primary, ring.glyphTone())
        assertEquals(listOf(RingTone.Primary), ring.tones())
    }

    @Test
    fun `an error ring has its done segments and its dot in the error tone`() {
        val ring = StatusRing(4, 1, null, StatusRing.Kind.Error)
        assertEquals(RingTone.Error, ring.segmentTone(0))
        assertEquals(RingTone.Track, ring.segmentTone(1))
        assertEquals(RingTone.Error, ring.glyphTone())
        assertEquals(listOf(RingTone.Track, RingTone.Error), ring.tones())
    }

    @Test
    fun `an idle ring has its done segments in the idle tone and no mark`() {
        val ring = StatusRing(4, 2, null, StatusRing.Kind.Idle)
        assertEquals(RingTone.Idle, ring.segmentTone(1))
        assertNull(ring.glyphTone())
        assertEquals(listOf(RingTone.Track, RingTone.Idle), ring.tones())
    }

    @Test
    fun `tones come in a fixed order, track first`() {
        // Not a ring the app makes today, but the order must hold for any ring.
        val ring = StatusRing(3, 1, 1, StatusRing.Kind.Error)
        assertEquals(listOf(RingTone.Track, RingTone.Primary, RingTone.Error), ring.tones())
    }
}
