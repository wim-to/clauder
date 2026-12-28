package to.wim.clauder.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test
    fun `projects show the New issue button until it is turned off`() {
        assertEquals(true, Settings().newIssueButton)
    }

    @Test
    fun `starting with the phone is off until it is turned on`() {
        assertEquals(false, Settings().startWithPhone)
    }
}
