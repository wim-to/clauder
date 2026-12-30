package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TileLookTest {
    @Test
    fun `a tap switches Clauder and the tile is lit while it is on`() {
        assertEquals(TileLook.On, TileLook.of(connected = true, on = true))
        assertEquals(TileLook.Off, TileLook.of(connected = true, on = false))
        assertTrue(TileLook.On.active && TileLook.On.tapSwitches)
        assertTrue(!TileLook.Off.active && TileLook.Off.tapSwitches)
    }

    @Test
    fun `signed out there is nothing to switch, so a tap opens the app`() {
        for (on in listOf(true, false)) assertEquals(TileLook.SignedOut, TileLook.of(connected = false, on = on))
        assertFalse(TileLook.SignedOut.active || TileLook.SignedOut.tapSwitches)
    }
}
