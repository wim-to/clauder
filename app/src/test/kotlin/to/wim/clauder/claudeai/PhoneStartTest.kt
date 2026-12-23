package to.wim.clauder.claudeai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneStartTest {
    @Test
    fun `a restart and an update start the reads again`() {
        assertTrue(PhoneStart.starts("android.intent.action.BOOT_COMPLETED"))
        assertTrue(PhoneStart.starts("android.intent.action.MY_PACKAGE_REPLACED"))
    }

    @Test
    fun `anything else is ignored`() {
        assertFalse(PhoneStart.starts(null))
        assertFalse(PhoneStart.starts(""))
        assertFalse(PhoneStart.starts("android.intent.action.PACKAGE_REPLACED"))
        assertFalse(PhoneStart.starts("to.wim.clauder.BOOT_COMPLETED"))
    }
}
