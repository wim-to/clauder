package to.wim.clauder.ui.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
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
import to.wim.clauder.ui.theme.readableWidth

/**
 * One note: its project (or Loose), a serif title and its text, saved as you type. A child page:
 * back arrow, no navigation bar. Delete asks first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteScreen(app: ClauderApp, noteId: String, newInProject: String?, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val projects = remember(remote) { ProjectOverview.projects(remote).map { NoteProject(it.id, it.name) } }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var projectId by rememberSaveable { mutableStateOf(newInProject) }
    var projectName by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(noteId) {
        if (loaded) return@LaunchedEffect
        app.store.notes.first().firstOrNull { it.id == noteId }?.let {
            title = it.title
            body = it.body
            projectId = it.projectId
            projectName = it.projectName
        }
        loaded = true
    }

    fun save() {
        if (!loaded) return
        val name = projects.firstOrNull { it.id == projectId }?.name ?: projectName
        val note = Note(noteId, title, body, projectId, name.takeIf { projectId != null }, System.currentTimeMillis())
        // The app's scope: a save started just before leaving the page still finishes.
        app.scope.launch { app.store.updateNotes { Notes.save(it, note) } }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(painterResource(R.drawable.ic_delete_outlined), contentDescription = stringResource(R.string.action_delete))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .readableWidth()
                .padding(horizontal = 16.dp),
        ) {
            ProjectPicker(
                projectId = projectId,
                name = projects.firstOrNull { it.id == projectId }?.name ?: projectName,
                projects = projects,
                onPick = { picked ->
                    projectId = picked?.id
                    projectName = picked?.name
                    save()
                },
            )
            Text(
                stringResource(if (projectId == null) R.string.note_loose_hint else R.string.note_project_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            val plain = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            )
            TextField(
                value = title,
                onValueChange = { title = it; save() },
                placeholder = { Text(stringResource(R.string.note_title_hint)) },
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = plain,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = body,
                onValueChange = { body = it; save() },
                placeholder = { Text(stringResource(R.string.note_body_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = plain,
                modifier = Modifier.fillMaxWidth(),
            )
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

/** A chip with the note's project (or Loose) that opens a menu to move it. */
@Composable
private fun ProjectPicker(projectId: String?, name: String?, projects: List<NoteProject>, onPick: (NoteProject?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val loose = stringResource(R.string.notes_loose)
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(if (projectId == null) loose else name.orEmpty().ifBlank { loose }) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_folder_outlined), contentDescription = stringResource(R.string.note_project)) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(loose) }, onClick = { open = false; onPick(null) })
            projects.forEach { p ->
                DropdownMenuItem(text = { Text(p.name) }, onClick = { open = false; onPick(p) })
            }
        }
    }
}
