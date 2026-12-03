package to.wim.clauder.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private val loose = Note("a", "Grocery app", "Ask about store APIs", updatedMillis = 3)
    private val clauder = Note("b", "Widget question", "Show the first line", "chan_c", "Clauder", 5)
    private val clauderOld = Note("c", "Dark ring", "", "chan_c", "Clauder", 1)
    private val gone = Note("d", "Old idea", "", "chan_gone", "Archived project", 2)

    @Test
    fun `notes survive a round trip through JSON`() {
        val notes = listOf(loose, clauder, gone)
        assertEquals(notes, Notes.fromJson(Notes.toJson(notes)))
    }

    @Test
    fun `unreadable JSON gives no notes instead of a crash`() {
        assertEquals(emptyList<Note>(), Notes.fromJson("not json"))
        assertEquals(emptyList<Note>(), Notes.fromJson(null))
        assertEquals(listOf(loose), Notes.fromJson("""[{"title":"no id"},${Notes.toJson(listOf(loose)).trim('[', ']')}]"""))
    }

    @Test
    fun `saving replaces a note in place and adds a new one at the front`() {
        val edited = clauder.copy(title = "Widget asks")
        assertEquals(listOf(loose, edited), Notes.save(listOf(loose, clauder), edited))
        assertEquals(listOf(clauder, loose), Notes.save(listOf(loose), clauder))
    }

    @Test
    fun `a note emptied out is removed`() {
        assertEquals(listOf(loose), Notes.save(listOf(loose, clauder), clauder.copy(title = " ", body = "")))
        assertEquals(listOf(loose), Notes.delete(listOf(loose, clauder), "b"))
    }

    @Test
    fun `sections put loose notes first, then projects in the Projects tab's order, newest first`() {
        val projects = listOf(NoteProject("chan_x", "Other"), NoteProject("chan_c", "Clauder"))
        val sections = Notes.sections(listOf(clauderOld, gone, loose, clauder), projects)
        assertEquals(listOf(null, "chan_c", "chan_gone"), sections.map { it.project?.id })
        assertEquals(listOf("b", "c"), sections[1].notes.map { it.id })
        // A project no longer listed keeps the name it had when the note was saved.
        assertEquals("Archived project", sections[2].project?.name)
    }

    @Test
    fun `the file lists a project's notes newest first and says edits there are lost`() {
        val text = NotesFile.markdown("Clauder", listOf(clauderOld, clauder))
        assertTrue(text.startsWith("# Notes for later: Clauder"))
        assertTrue(text.contains("edits made here are lost"))
        assertTrue(text.indexOf("## Widget question") < text.indexOf("## Dark ring"))
        assertTrue(text.contains("Show the first line"))
    }

    @Test
    fun `a project without notes gets a file saying so`() {
        assertTrue(NotesFile.markdown("Clauder", emptyList()).contains("No open notes."))
    }

    @Test
    fun `the fingerprint follows the text`() {
        assertEquals(NotesFile.fingerprint("a"), NotesFile.fingerprint("a"))
        assertNotEquals(NotesFile.fingerprint("a"), NotesFile.fingerprint("b"))
        assertFalse(NotesFile.fingerprint("a").isBlank())
    }
}
