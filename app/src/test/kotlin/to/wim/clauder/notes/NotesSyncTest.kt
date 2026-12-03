package to.wim.clauder.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesSyncTest {
    private val loose = Note("a", "Loose", "only here", updatedMillis = 1)
    private val clauder = Note("b", "Widget", "text", "chan_c", "Clauder", 2)
    private val names = mapOf("chan_c" to "Clauder")

    @Test
    fun `only project notes are uploaded, never loose ones`() {
        val plan = NotesSync.plan(listOf(loose, clauder), names, emptyMap())
        assertEquals(listOf("chan_c"), plan.map { it.projectId })
        assertTrue(plan.single().text.contains("Widget"))
        assertTrue(!plan.single().text.contains("only here"))
    }

    @Test
    fun `an unchanged file is not sent again`() {
        val upload = NotesSync.plan(listOf(clauder), names, emptyMap()).single()
        val states = NotesSync.after(emptyMap(), upload, ok = true, problem = null, nowMillis = 10)
        assertEquals(emptyList<NotesSync.Upload>(), NotesSync.plan(listOf(clauder), names, states))
        assertEquals(NotesSync.Status.Current, NotesSync.statuses(listOf(clauder), names, states)["chan_c"])
    }

    @Test
    fun `a project whose last note went away gets a file saying there are none`() {
        val upload = NotesSync.plan(listOf(clauder), names, emptyMap()).single()
        val states = NotesSync.after(emptyMap(), upload, ok = true, problem = null, nowMillis = 10)
        val plan = NotesSync.plan(listOf(clauder.copy(projectId = null)), names, states)
        assertEquals(listOf("chan_c"), plan.map { it.projectId })
        assertTrue(plan.single().text.contains("No open notes."))
    }

    @Test
    fun `a failed upload is retried and shown with its reason`() {
        val upload = NotesSync.plan(listOf(clauder), names, emptyMap()).single()
        assertEquals(NotesSync.Status.Pending, NotesSync.statuses(listOf(clauder), names, emptyMap())["chan_c"])
        val states = NotesSync.after(emptyMap(), upload, ok = false, problem = "createFile: HTTP 400", nowMillis = 10)
        assertEquals(1, NotesSync.plan(listOf(clauder), names, states).size)
        assertEquals(NotesSync.Status.Failed("createFile: HTTP 400"), NotesSync.statuses(listOf(clauder), names, states)["chan_c"])
        // Success clears the problem.
        val fixed = NotesSync.after(states, upload, ok = true, problem = null, nowMillis = 20)
        assertEquals(NotesSync.State(upload.fingerprint, 20, null), fixed["chan_c"])
    }

    @Test
    fun `the upload state survives a round trip through JSON`() {
        val states = mapOf("chan_c" to NotesSync.State("abc", 5, null), "chan_d" to NotesSync.State(null, 0, "oops"))
        assertEquals(states, NotesSync.fromJson(NotesSync.toJson(states)))
        assertEquals(emptyMap<String, NotesSync.State>(), NotesSync.fromJson("nope"))
    }
}
