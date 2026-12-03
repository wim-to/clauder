package to.wim.clauder.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import to.wim.clauder.notes.Note
import to.wim.clauder.notes.Notes
import to.wim.clauder.notes.NotesSync

/** Backed up by Android (see res/xml/data_extraction_rules.xml): theme, notification style and notes. */
private val Context.backedUp: DataStore<Preferences> by preferencesDataStore(name = "backed_up_settings")

/** Never backed up: which sessions are muted. */
private val Context.deviceOnly: DataStore<Preferences> by preferencesDataStore(name = "device_state")

class SettingsStore(context: Context) {
    private val backedUp = context.applicationContext.backedUp
    private val deviceOnly = context.applicationContext.deviceOnly

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val summaryNotification = booleanPreferencesKey("summary_notification")
        val waitingAlerts = booleanPreferencesKey("waiting_alerts")
        // Earlier versions kept these; they are only removed now.
        val pinned = stringPreferencesKey("pinned_shortcuts")
        val workerUrl = stringPreferencesKey("worker_url")
        val token = stringPreferencesKey("token")
        val registeredFcmToken = stringPreferencesKey("registered_fcm_token")
        val sessions = stringPreferencesKey("sessions_cache")
        val muted = stringSetPreferencesKey("muted_sessions")
        val notes = stringPreferencesKey("notes")
        val notesSync = stringPreferencesKey("notes_sync")
    }

    val settings: Flow<Settings> = backedUp.data.map { b ->
        Settings(
            themeMode = b[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.System,
            dynamicColor = b[Keys.dynamicColor] ?: false,
            summaryNotification = b[Keys.summaryNotification] ?: false,
            waitingAlerts = b[Keys.waitingAlerts] ?: true,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setTheme(mode: ThemeMode) = backedUp.edit { it[Keys.theme] = mode.name }
    suspend fun setDynamicColor(on: Boolean) = backedUp.edit { it[Keys.dynamicColor] = on }
    suspend fun setSummaryNotification(on: Boolean) = backedUp.edit { it[Keys.summaryNotification] = on }
    suspend fun setWaitingAlerts(on: Boolean) = backedUp.edit { it[Keys.waitingAlerts] = on }

    /** Removes what the Clauder Worker needed (its address, token, this phone's push token) and
     * the sessions it sent, which earlier versions kept. */
    suspend fun forgetWorker() {
        backedUp.edit { it.remove(Keys.workerUrl) }
        deviceOnly.edit {
            it.remove(Keys.token)
            it.remove(Keys.registeredFcmToken)
            it.remove(Keys.sessions)
        }
    }

    /** Removes the list of pinned shortcuts that earlier versions kept. */
    suspend fun forgetPinned() = deviceOnly.edit { it.remove(Keys.pinned) }

    val muted: Flow<Set<String>> = deviceOnly.data.map { it[Keys.muted].orEmpty() }

    suspend fun setMuted(keys: Set<String>) = deviceOnly.edit { it[Keys.muted] = keys }

    /** Notes for later. Backed up: they are the user's own writing. */
    val notes: Flow<List<Note>> = backedUp.data.map { Notes.fromJson(it[Keys.notes]) }

    /** Changes the notes in one step, so two quick saves can't undo each other. */
    suspend fun updateNotes(change: (List<Note>) -> List<Note>) =
        backedUp.edit { it[Keys.notes] = Notes.toJson(change(Notes.fromJson(it[Keys.notes]))) }

    /** Which notes file each project last got. This phone only: a new phone uploads them again. */
    val notesSync: Flow<Map<String, NotesSync.State>> = deviceOnly.data.map { NotesSync.fromJson(it[Keys.notesSync]) }

    suspend fun updateNotesSync(change: (Map<String, NotesSync.State>) -> Map<String, NotesSync.State>) =
        deviceOnly.edit { it[Keys.notesSync] = NotesSync.toJson(change(NotesSync.fromJson(it[Keys.notesSync]))) }
}
