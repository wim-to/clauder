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

/** Backed up by Android (see res/xml/data_extraction_rules.xml): theme, notification style, the start screen and the New issue button. */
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
        val startTab = stringPreferencesKey("start_tab")
        val newIssueButton = booleanPreferencesKey("new_issue_button")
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
            startTab = StartTab.parse(b[Keys.startTab]),
            newIssueButton = b[Keys.newIssueButton] ?: true,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setTheme(mode: ThemeMode) = backedUp.edit { it[Keys.theme] = mode.name }
    suspend fun setDynamicColor(on: Boolean) = backedUp.edit { it[Keys.dynamicColor] = on }
    suspend fun setSummaryNotification(on: Boolean) = backedUp.edit { it[Keys.summaryNotification] = on }
    suspend fun setWaitingAlerts(on: Boolean) = backedUp.edit { it[Keys.waitingAlerts] = on }
    suspend fun setStartTab(tab: StartTab) = backedUp.edit { it[Keys.startTab] = tab.name }
    suspend fun setNewIssueButton(on: Boolean) = backedUp.edit { it[Keys.newIssueButton] = on }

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

    /** Removes the notes that earlier versions kept, and which project got them last. */
    suspend fun forgetNotes() {
        backedUp.edit { it.remove(Keys.notes) }
        deviceOnly.edit { it.remove(Keys.notesSync) }
    }
}
