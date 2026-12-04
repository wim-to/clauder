package to.wim.clauder.notes

import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private val loose = Note("a", "Ask about store APIs", updatedMillis = 3)
    private val clauder = Note("b", "Widget: show the first line", "chan_c", "Clauder", 5)
    private val clauderOld = Note("c", "Dark ring", "chan_c", "Clauder", 1)
    private val gone = Note("d", "Old idea", "chan_gone", "Archived project", 2)

    @Test
    fun `notes survive a round trip through JSON`() {
        val notes = listOf(loose, clauder, gone)
        assertEquals(notes, Notes.fromJson(Notes.toJson(notes)))
    }

    @Test
    fun `unreadable JSON gives no notes instead of a crash`() {
        assertEquals(emptyList<Note>(), Notes.fromJson("not json"))
        assertEquals(emptyList<Note>(), Notes.fromJson(null))
        assertEquals(listOf(loose), Notes.fromJson("""[{"text":"no id"},${Notes.toJson(listOf(loose)).trim('[', ']')}]"""))
    }

    @Test
    fun `a note saved with a title and a body becomes one text`() {
        val old = """[{"id":"x","title":"Grocery app","body":"Ask about store APIs","project_id":"chan_c","project_name":"Clauder","updated":4},
            {"id":"y","title":"","body":"Only a body","project_id":null,"project_name":null,"updated":1}]"""
        val notes = Notes.fromJson(old)
        assertEquals("Grocery app\n\nAsk about store APIs", notes[0].text)
        assertEquals("Only a body", notes[1].text)
    }

    @Test
    fun `saving replaces a note in place and adds a new one at the front`() {
        val edited = clauder.copy(text = "Widget asks")
        assertEquals(listOf(loose, edited), Notes.save(listOf(loose, clauder), edited))
        assertEquals(listOf(clauder, loose), Notes.save(listOf(loose), clauder))
    }

    @Test
    fun `a note emptied out is removed`() {
        assertEquals(listOf(loose), Notes.save(listOf(loose, clauder), clauder.copy(text = " ")))
        assertEquals(listOf(loose), Notes.delete(listOf(loose, clauder), "b"))
    }

    @Test
    fun `sections follow the Projects tab's order, newest first, with notes that need a project last`() {
        val projects = listOf(NoteProject("chan_x", "Other"), NoteProject("chan_c", "Clauder"))
        val sections = Notes.sections(listOf(clauderOld, gone, loose, clauder), projects)
        assertEquals(listOf("chan_c", "chan_gone", null), sections.map { it.project?.id })
        assertEquals(listOf("b", "c"), sections[0].notes.map { it.id })
        // A project no longer listed keeps the name it had when the note was saved.
        assertEquals("Archived project", sections[1].project?.name)
    }

    @Test
    fun `counts are per project and leave out notes without one`() {
        assertEquals(mapOf("chan_c" to 2, "chan_gone" to 1), Notes.counts(listOf(loose, clauder, clauderOld, gone)))
    }

    @Test
    fun `a new note starts in the given project, else the newest note's, else the first project`() {
        val projects = listOf(NoteProject("chan_x", "Other"), NoteProject("chan_c", "Clauder"))
        assertEquals("chan_gone", Notes.startProject(listOf(clauder), projects, preferred = "chan_gone"))
        assertEquals("chan_c", Notes.startProject(listOf(loose, clauderOld, gone, clauder), projects))
        assertEquals("chan_x", Notes.startProject(listOf(loose), projects))
        assertEquals(null, Notes.startProject(emptyList(), emptyList()))
    }

    @Test
    fun `a new note never starts in a project this account doesn't list`() {
        // Notes kept from another account: their projects are not in this one's list.
        val projects = listOf(NoteProject("chan_x", "Other"), NoteProject("chan_c", "Clauder"))
        val newestElsewhere = gone.copy(updatedMillis = 9)
        assertEquals("chan_c", Notes.startProject(listOf(newestElsewhere, clauder), projects))
        assertEquals("chan_x", Notes.startProject(listOf(newestElsewhere), projects))
        // Signed out or not read yet: no list to check against, so the newest note's project stays.
        assertEquals("chan_gone", Notes.startProject(listOf(newestElsewhere, clauder), emptyList()))
    }

    @Test
    fun `the file lists a project's notes newest first and says edits there are lost`() {
        val text = NotesFile.markdown("Clauder", listOf(clauderOld, clauder), ZoneOffset.UTC)
        assertTrue(text.startsWith("# Notes for later: Clauder"))
        assertTrue(text.contains("edits made here are lost"))
        assertTrue(text.indexOf("Widget: show the first line") < text.indexOf("Dark ring"))
        assertTrue(text.contains("## " + NotesFile.heading(clauder, ZoneOffset.UTC) + "\n\n"))
    }

    @Test
    fun `each note's heading has its time and the start of its id`() {
        val note = Note("3f9a2c-77e1-4b", "x", "chan_c", "Clauder", 1_764_770_520_000) // 2025-12-03 14:02 UTC
        assertEquals("2025-12-03 14:02 · 3f9a2c", NotesFile.heading(note, ZoneOffset.UTC))
        assertEquals("2025-12-03 15:02 · 3f9a2c", NotesFile.heading(note, ZoneId.of("Europe/Brussels")))
        assertEquals("3f9a2c", NotesFile.heading(note.copy(updatedMillis = 0), ZoneOffset.UTC))
    }

    @Test
    fun `the file is NOTES md`() {
        assertEquals("NOTES.md", NotesFile.PATH)
    }

    @Test
    fun `the picker lists projects with the newest notes first, then the rest in order`() {
        val a = NoteProject("chan_a", "A")
        val b = NoteProject("chan_b", "B")
        val c = NoteProject("chan_c", "Clauder")
        val notes = listOf(Note("1", "x", "chan_b", "B", 10), Note("2", "y", "chan_c", "Clauder", 20), Note("3", "z", "chan_b", "B", 5))
        assertEquals(listOf(c, b, a), Notes.byLastUsed(notes, listOf(a, b, c)))
        assertEquals(listOf(a, b, c), Notes.byLastUsed(emptyList(), listOf(a, b, c)))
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
