package to.wim.clauder.ui.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.notes.Note
import to.wim.clauder.notes.NoteProject
import to.wim.clauder.notes.Notes
import to.wim.clauder.notes.NotesSync
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.ui.tasks.ProjectBadge
import to.wim.clauder.ui.tasks.rememberNow
import to.wim.clauder.ui.tasks.rowTitleStyle
import to.wim.clauder.ui.tasks.shortTimeLabel
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.RoundIconButton
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.readableWidth

/**
 * Notes for later, in the style of the Projects tab: one section per project (its icon, name, how
 * many notes and whether Claude's copy is up to date), each note's text with when it last changed.
 * Old notes without a project come last, under "Pick a project". A tap opens the note; the FAB
 * starts a new one. [onOpenNote] takes a note's id, or null for a new note.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    app: ClauderApp,
    onOpenNote: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
) {
    val notes by app.store.notes.collectAsState(initial = null)
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val overview = remember(remote) { ProjectOverview.projects(remote) }
    val projects = remember(overview) { overview.map { NoteProject(it.id, it.name) } }
    val looks = remember(overview) { overview.associate { it.id to it.look } }
    val all = notes.orEmpty()
    val sections = remember(all, projects) { Notes.sections(all, projects) }
    val status = rememberNoteStatus(app, all, sections)
    val now = rememberNow()

    SheetScaffold(
        title = { Text(stringResource(R.string.nav_notes)) },
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        actions = { RoundIconButton(R.drawable.ic_settings_outlined, stringResource(R.string.settings_title), onOpenSettings) },
        floatingActionButton = { NewNoteFab { onOpenNote(null) } },
    ) { padding ->
        when {
            notes == null -> Unit
            all.isEmpty() -> EmptyState(
                icon = R.drawable.ic_notes_outlined,
                title = stringResource(R.string.notes_empty_title),
                body = stringResource(R.string.notes_empty_body),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                // Room for the FAB below the last note.
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp + padding.calculateBottomPadding()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                sections.forEach { section ->
                    val id = section.project?.id
                    item(key = "header:" + (id ?: "none"), contentType = "header") {
                        SectionHeader(section, id?.let { looks[it] }, id?.let { status(it) })
                    }
                    noteItems(section.notes, now, onOpenNote)
                }
            }
        }
    }
}

/** The extended FAB that starts a new note, on Projects, Notes and a project's page. */
@Composable
internal fun NewNoteFab(onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        text = { Text(stringResource(R.string.notes_new)) },
        icon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
        onClick = onClick,
    )
}

/** Rows for [notes], newest first as given. */
internal fun LazyListScope.noteItems(notes: List<Note>, now: Long, onOpenNote: (String?) -> Unit) {
    items(notes, key = { it.id }, contentType = { "note" }) { note -> NoteRow(note, now) { onOpenNote(note.id) } }
}

/**
 * The line under a project's notes on whether Claude's copy (its clauder-notes.md) is up to date,
 * by project id; null while nothing is known.
 */
@Composable
internal fun rememberNoteStatus(app: ClauderApp, notes: List<Note>, sections: List<Notes.Section>): @Composable (String) -> String? {
    val states by app.store.notesSync.collectAsState(initial = emptyMap())
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val names = remember(sections) { sections.mapNotNull { it.project }.associate { it.id to it.name } }
    val statuses = remember(notes, names, states) { NotesSync.statuses(notes, names, states) }
    return { id ->
        val s = statuses[id]
        when {
            !connected -> stringResource(R.string.notes_claude_signed_out)
            s is NotesSync.Status.Failed -> stringResource(R.string.notes_claude_failed, s.problem)
            s == NotesSync.Status.Pending -> stringResource(R.string.notes_claude_pending)
            else -> stringResource(R.string.notes_claude_reads)
        }
    }
}

/** A project's icon, its name with how many notes it has, and how Claude's copy stands. */
@Composable
private fun SectionHeader(section: Notes.Section, look: ProjectLook?, status: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.readableWidth().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
    ) {
        if (section.project != null) {
            ProjectBadge(look ?: ProjectLook.of(null, null), size = 28.dp)
        } else {
            Icon(
                painterResource(R.drawable.ic_folder_outlined),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp).padding(2.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { heading() }) {
                Text(
                    section.project?.name?.ifBlank { null } ?: stringResource(R.string.notes_loose),
                    style = rowTitleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    " · ${section.notes.size}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                status ?: stringResource(R.string.note_loose_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A note: up to three lines of its text, with when it last changed at the end. */
@Composable
internal fun NoteRow(note: Note, now: Long, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .readableWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            note.text.trim(),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (note.updatedMillis > 0) {
            Text(
                shortTimeLabel(note.updatedMillis, now),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
