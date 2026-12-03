package to.wim.clauder.ui.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import to.wim.clauder.ui.tasks.rowTitleStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
 * One note: a project field above the sheet (tap it to pick or move the note to another project in
 * a bottom sheet), then its text, saved as you type, with a line at the bottom on where Claude reads
 * it. No title. A new note starts in [newInProject], else the project of the newest note, and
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
    var picking by rememberSaveable { mutableStateOf(false) }
    val notes by app.store.notes.collectAsState(initial = emptyList())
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

    // The projects to pick from, last used first; a note in a project claude.ai no longer lists keeps it, at the front.
    val choices = remember(overview, notes, projectId, projectName) {
        val listed = Notes.byLastUsed(notes, overview.map { NoteProject(it.id, it.name) })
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
        header = {
            if (choices.isNotEmpty()) {
                val current = choices.firstOrNull { it.id == projectId }
                ProjectField(current, current?.let { looks[it.id] }, onClick = { picking = true })
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding(),
        ) {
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
            }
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
                modifier = Modifier.readableWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }

    if (picking) {
        ProjectPicker(
            choices = choices,
            selected = projectId,
            looks = looks,
            onPick = { picked ->
                picking = false
                projectId = picked.id
                projectName = picked.name
                save()
            },
            onDismiss = { picking = false },
        )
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

/** The note's project as a field with a chevron, above the sheet; a tap opens the picker. */
@Composable
private fun ProjectField(project: NoteProject?, look: ProjectLook?, onClick: () -> Unit) {
    val name = project?.name?.ifBlank { null } ?: stringResource(R.string.notes_loose)
    val label = stringResource(R.string.note_project)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
            .semantics { contentDescription = "$label: $name" },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 48.dp).padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            ProjectBadge(look ?: ProjectLook.of(null, null), size = 32.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A bottom sheet with every project, last used first: icon, serif name and a radio. One tap moves the note. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectPicker(
    choices: List<NoteProject>,
    selected: String?,
    looks: Map<String, ProjectLook>,
    onPick: (NoteProject) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(stringResource(R.string.note_pick_project), style = rowTitleStyle.copy(fontSize = 22.sp), modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.note_pick_project_order),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            modifier = Modifier.selectableGroup(),
        ) {
            items(choices, key = { it.id }) { p ->
                val chosen = p.id == selected
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { onPick(p) })
                        .padding(horizontal = 12.dp),
                ) {
                    ProjectBadge(looks[p.id] ?: ProjectLook.of(null, null), size = 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        p.name.ifBlank { stringResource(R.string.notes_loose) },
                        style = rowTitleStyle,
                        color = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    RadioButton(selected = chosen, onClick = null)
                }
            }
        }
    }
}
