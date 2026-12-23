package to.wim.clauder.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test
    fun `waiting alerts start on and travel with the summary setting`() {
        assertEquals(to.wim.clauder.tasks.NotifyPrefs(summary = false, waitingAlerts = true), Settings().notify)
        assertEquals(
            to.wim.clauder.tasks.NotifyPrefs(summary = true, waitingAlerts = false),
            Settings(summaryNotification = true, waitingAlerts = false).notify,
        )
    }

    @Test
    fun `the app opens on Projects until another tab is picked`() {
        assertEquals(StartTab.Projects, Settings().startTab)
        assertEquals(StartTab.Projects, StartTab.parse(null))
        assertEquals(StartTab.Projects, StartTab.parse("Notes"))
        assertEquals(StartTab.Sessions, StartTab.parse("Sessions"))
        assertEquals(StartTab.Projects, StartTab.parse("Issues"))
    }

    @Test
    fun `projects show the New issue button until it is turned off`() {
        assertEquals(true, Settings().newIssueButton)
    }

    @Test
    fun `starting with the phone is off until it is turned on`() {
        assertEquals(false, Settings().startWithPhone)
    }
}
