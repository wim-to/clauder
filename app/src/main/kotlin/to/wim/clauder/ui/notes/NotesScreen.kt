package to.wim.clauder.ui.notes

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import to.wim.clauder.ui.tasks.rowTitleStyle
import to.wim.clauder.ui.theme.EmptyState
import to.wim.clauder.ui.theme.readableWidth

/** What the chips above the list show: every note, the loose ones, or one project's. */
private const val ALL = "all"
private const val LOOSE = "loose"

/**
 * Notes for later: loose ones first, then one section per project. A project's section says
 * whether Claude's copy (its project's clauder-notes.md) is up to date. A tap opens the note; the
 * FAB starts a new one, in the project the chips show.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    app: ClauderApp,
    onOpenNote: (id: String?, projectId: String?) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
) {
    val notes by app.store.notes.collectAsState(initial = null)
    val states by app.store.notesSync.collectAsState(initial = emptyMap())
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = true)
    val projects = remember(remote) { ProjectOverview.projects(remote).map { NoteProject(it.id, it.name) } }
    val all = notes.orEmpty()
    val sections = remember(all, projects) { Notes.sections(all, projects) }
    val names = remember(sections) { sections.mapNotNull { it.project }.associate { it.id to it.name } }
    val statuses = remember(all, names, states) { NotesSync.statuses(all, names, states) }
    var filter by rememberSaveable { mutableStateOf(ALL) }
    if (filter != ALL && filter != LOOSE && sections.none { it.project?.id == filter }) filter = ALL
    val shown = sections.filter {
        when (filter) {
            ALL -> true
            LOOSE -> it.project == null
            else -> it.project?.id == filter
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = contentWindowInsets,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_notes)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings_outlined), contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.notes_new)) },
                icon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = { onOpenNote(null, filter.takeIf { it != ALL && it != LOOSE }) },
            )
        },
    ) { padding ->
        when {
            notes == null -> Unit
            all.isEmpty() -> EmptyState(
                icon = R.drawable.ic_notes_outlined,
                title = stringResource(R.string.notes_empty_title),
                body = stringResource(R.string.notes_empty_body),
                modifier = Modifier.padding(padding),
            )
            else -> Column(Modifier.padding(padding).fillMaxSize()) {
                if (sections.size > 1) {
                    FilterChips(sections, filter) { filter = it }
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    // Room for the FAB below the last note.
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    shown.forEach { section ->
                        item(key = "header:" + (section.project?.id ?: LOOSE)) {
                            SectionHeader(section, section.project?.let { statuses[it.id] }, connected)
                        }
                        items(section.notes, key = { it.id }) { note -> NoteRow(note) { onOpenNote(note.id, note.projectId) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChips(sections: List<Notes.Section>, filter: String, onFilter: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(selected = filter == ALL, onClick = { onFilter(ALL) }, label = { Text(stringResource(R.string.notes_filter_all)) })
        sections.forEach { section ->
            val id = section.project?.id ?: LOOSE
            val label = section.project?.name ?: stringResource(R.string.notes_loose)
            FilterChip(selected = filter == id, onClick = { onFilter(id) }, label = { Text(label, maxLines = 1) })
        }
    }
}

/** The section's name in the primary colour, and for a project how Claude's copy stands. */
@Composable
private fun SectionHeader(section: Notes.Section, status: NotesSync.Status?, connected: Boolean) {
    Column(Modifier.readableWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
        Text(
            section.project?.name?.ifBlank { null } ?: stringResource(R.string.notes_loose),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        if (section.project != null) {
            val line = when {
                !connected -> stringResource(R.string.notes_claude_signed_out)
                status is NotesSync.Status.Failed -> stringResource(R.string.notes_claude_failed, status.problem)
                status == NotesSync.Status.Pending -> stringResource(R.string.notes_claude_pending)
                else -> stringResource(R.string.notes_claude_reads)
            }
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = if (status is NotesSync.Status.Failed && connected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A note: serif title, two lines of its text, and when it last changed. */
@Composable
private fun NoteRow(note: Note, onClick: () -> Unit) {
    val title = note.title.ifBlank { stringResource(R.string.note_untitled) }
    ListItem(
        headlineContent = { Text(title, style = rowTitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                if (note.body.isNotBlank()) Text(note.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (note.updatedMillis > 0) {
                    Text(
                        DateUtils.getRelativeTimeSpanString(note.updatedMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .readableWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick),
    )
}
