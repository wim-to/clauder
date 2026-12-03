package to.wim.clauder.shortcuts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLaunchTest {
    @Test
    fun `each shortcut action opens its screen`() {
        assertEquals(AppLaunch.NewNote(null), AppLaunch.parse(AppLaunch.ACTION_NEW_NOTE, null))
        assertEquals(AppLaunch.NewNote("chan_c"), AppLaunch.parse(AppLaunch.ACTION_NEW_NOTE, "chan_c"))
        assertEquals(AppLaunch.Sessions, AppLaunch.parse(AppLaunch.ACTION_SESSIONS, null))
        assertEquals(AppLaunch.Project("chan_c"), AppLaunch.parse(AppLaunch.ACTION_PROJECT, "chan_c"))
    }

    @Test
    fun `a plain start or a project shortcut without a project opens nothing special`() {
        assertNull(AppLaunch.parse("android.intent.action.MAIN", null))
        assertNull(AppLaunch.parse(null, null))
        assertNull(AppLaunch.parse(AppLaunch.ACTION_PROJECT, " "))
    }

    @Test
    fun `the two projects that changed last get a shortcut, newest first`() {
        val picked = ShortcutPlan.projects(
            listOf(
                ShortcutPlan.Candidate("a", "Old", 1),
                ShortcutPlan.Candidate("b", "Newest", 30),
                ShortcutPlan.Candidate("c", "Unknown time", null),
                ShortcutPlan.Candidate("d", "Second", 20),
                ShortcutPlan.Candidate("e", "", 40),
            ),
        )
        assertEquals(listOf("b", "d"), picked.map { it.projectId })
        assertEquals("v2.project.b", picked[0].id)
        assertEquals("Newest", picked[0].name)
    }

    @Test
    fun `each launch names the shortcut it came from`() {
        assertEquals(ShortcutPlan.NEW_NOTE, ShortcutPlan.idOf(AppLaunch.NewNote("chan_c")))
        assertEquals(ShortcutPlan.SESSIONS, ShortcutPlan.idOf(AppLaunch.Sessions))
        assertEquals("v2.project.chan_c", ShortcutPlan.idOf(AppLaunch.Project("chan_c")))
    }

    @Test
    fun `only shortcuts pinned by older versions are retired`() {
        assertEquals(listOf("project_x", "chan_1"), ShortcutPlan.retired(listOf("project_x", ShortcutPlan.NEW_NOTE, "chan_1", "v2.project.b")))
    }
}
