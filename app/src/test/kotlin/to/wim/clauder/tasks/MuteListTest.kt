package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class MuteListTest {
    @Test
    fun `mute and unmute a session`() {
        val muted = MuteList.mute(emptySet(), "a")
        assertEquals(setOf("a"), muted)
        assertEquals(emptySet<String>(), MuteList.unmute(muted, "a"))
    }
}
