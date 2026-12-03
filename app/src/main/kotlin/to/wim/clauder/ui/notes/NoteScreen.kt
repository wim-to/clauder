package to.wim.clauder.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.notes.Note
import to.wim.clauder.notes.NoteProject
import to.wim.clauder.notes.Notes
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.ui.tasks.ProjectBadge
import to.wim.clauder.ui.theme.RoundIconButton
import to.wim.clauder.ui.theme.SheetScaffold
import to.wim.clauder.ui.theme.readableWidth

/**
 * One note: a row of project chips to pick (or move it to) a project, then its text, saved as you
 * type. No title. A new note starts in [newInProject], else the project of the newest note, and
 * opens with the keyboard up. A child page: back arrow, no navigation bar. Delete asks first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteScreen(app: ClauderApp, noteId: String, newInProject: String?, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val overview = remember(remote) { ProjectOverview.projects(remote) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var isNew by rememberSaveable { mutableStateOf(true) }
    var text by rememberSaveable { mutableStateOf("") }
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var projectName by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(noteId) {
        if (loaded) return@LaunchedEffect
        val notes = app.store.notes.first()
        val existing = notes.firstOrNull { it.id == noteId }
        if (existing != null) {
            isNew = false
            text = existing.text
            projectId = existing.projectId
            projectName = existing.projectName
        } else {
            val projects = ProjectOverview.projects(ClaudeAiSync.snapshot.value).map { NoteProject(it.id, it.name) }
            projectId = Notes.startProject(notes, projects, newInProject)
            projectName = projects.firstOrNull { it.id == projectId }?.name
        }
        loaded = true
        if (isNew) focus.requestFocus()
    }

    // The projects to pick from; a note in a project claude.ai no longer lists keeps it, at the front.
    val choices = remember(overview, projectId, projectName) {
        val listed = overview.map { NoteProject(it.id, it.name) }
        val current = projectId
        if (current != null && listed.none { it.id == current }) listOf(NoteProject(current, projectName.orEmpty())) + listed else listed
    }
    val looks = remember(overview) { overview.associate { it.id to it.look } }

    fun save() {
        if (!loaded) return
        val name = choices.firstOrNull { it.id == projectId }?.name ?: projectName
        val note = Note(noteId, text, projectId, name.takeIf { projectId != null }, System.currentTimeMillis())
        // The app's scope: a save started just before leaving the page still finishes.
        app.scope.launch { app.store.updateNotes { Notes.save(it, note) } }
    }

    SheetScaffold(
        title = { Text(stringResource(if (isNew) R.string.notes_new else R.string.note_title)) },
        modifier = modifier,
        small = true,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
        },
        actions = { RoundIconButton(R.drawable.ic_delete_outlined, stringResource(R.string.action_delete), { confirmDelete = true }) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding(),
        ) {
            ProjectChips(
                choices = choices,
                selected = projectId,
                looks = looks,
                onPick = { picked ->
                    projectId = picked.id
                    projectName = picked.name
                    save()
                },
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .readableWidth()
                    .padding(horizontal = 8.dp),
            ) {
                val plain = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                )
                TextField(
                    value = text,
                    onValueChange = { text = it; save() },
                    placeholder = { Text(stringResource(R.string.note_body_hint)) },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = plain,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Text(
                    stringResource(
                        when {
                            choices.isEmpty() && projectId == null -> R.string.note_no_projects
                            projectId == null -> R.string.note_loose_hint
                            else -> R.string.note_project_hint
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.note_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    app.scope.launch { app.store.updateNotes { Notes.delete(it, noteId) } }
                    onBack()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** One chip per project, with its icon; the note's project is selected. One tap moves the note. */
@Composable
private fun ProjectChips(choices: List<NoteProject>, selected: String?, looks: Map<String, ProjectLook>, onPick: (NoteProject) -> Unit) {
    if (choices.isEmpty()) return
    Text(
        stringResource(R.string.note_project),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        items(choices, key = { it.id }) { p ->
            FilterChip(
                selected = p.id == selected,
                onClick = { onPick(p) },
                label = { Text(p.name, maxLines = 1) },
                leadingIcon = {
                    if (p.id == selected) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.padding(2.dp))
                    } else {
                        ProjectBadge(looks[p.id] ?: ProjectLook.of(null, null), size = 20.dp)
                    }
                },
            )
        }
    }
}
