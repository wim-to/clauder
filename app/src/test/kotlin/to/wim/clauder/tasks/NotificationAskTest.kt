package to.wim.clauder.tasks

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAskTest {
    @Test
    fun asksOnAFreshStartWhenNotAllowed() {
        assertTrue(NotificationAsk.onStart(sdkInt = 33, granted = false, freshStart = true))
        assertTrue(NotificationAsk.onStart(sdkInt = 36, granted = false, freshStart = true))
    }

    @Test
    fun doesNotAskWhenAlreadyAllowed() {
        assertFalse(NotificationAsk.onStart(sdkInt = 36, granted = true, freshStart = true))
    }

    @Test
    fun doesNotAskAgainAfterTurningThePhone() {
        assertFalse(NotificationAsk.onStart(sdkInt = 36, granted = false, freshStart = false))
    }

    @Test
    fun doesNotAskBeforeAndroid13() {
        assertFalse(NotificationAsk.onStart(sdkInt = 32, granted = false, freshStart = true))
    }
}
