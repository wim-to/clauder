package to.wim.clauder.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import to.wim.clauder.tasks.MuteList

/** Backed up by Android (see res/xml/data_extraction_rules.xml): theme, starting with the phone and the New issue button. */
private val Context.backedUp: DataStore<Preferences> by preferencesDataStore(
    name = "backed_up_settings",
    // A damaged file would otherwise crash the app at every start: go back to the defaults.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Never backed up: which sessions are muted, and at which start notifications were last put back. */
private val Context.deviceOnly: DataStore<Preferences> by preferencesDataStore(
    name = "device_state",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SettingsStore(context: Context) {
    private val backedUp = context.applicationContext.backedUp
    private val deviceOnly = context.applicationContext.deviceOnly

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val newIssueButton = booleanPreferencesKey("new_issue_button")
        val startWithPhone = booleanPreferencesKey("start_with_phone")
        // Earlier versions kept these; they are only removed now.
        val summaryNotification = booleanPreferencesKey("summary_notification")
        val waitingAlerts = booleanPreferencesKey("waiting_alerts")
        val startTab = stringPreferencesKey("start_tab")
        val pinned = stringPreferencesKey("pinned_shortcuts")
        val workerUrl = stringPreferencesKey("worker_url")
        val token = stringPreferencesKey("token")
        val registeredFcmToken = stringPreferencesKey("registered_fcm_token")
        val sessions = stringPreferencesKey("sessions_cache")
        val muted = stringSetPreferencesKey("muted_sessions")
        val notificationStamp = stringPreferencesKey("notification_stamp")
        val notes = stringPreferencesKey("notes")
        val notesSync = stringPreferencesKey("notes_sync")
    }

    val settings: Flow<Settings> = backedUp.data.map { b ->
        Settings(
            themeMode = b[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.System,
            dynamicColor = b[Keys.dynamicColor] ?: false,
            newIssueButton = b[Keys.newIssueButton] ?: true,
            startWithPhone = b[Keys.startWithPhone] ?: false,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setTheme(mode: ThemeMode) = backedUp.edit { it[Keys.theme] = mode.name }
    suspend fun setDynamicColor(on: Boolean) = backedUp.edit { it[Keys.dynamicColor] = on }
    suspend fun setNewIssueButton(on: Boolean) = backedUp.edit { it[Keys.newIssueButton] = on }
    suspend fun setStartWithPhone(on: Boolean) = backedUp.edit { it[Keys.startWithPhone] = on }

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

    /** Removes the tab earlier versions opened on; there is one screen now. */
    suspend fun forgetStartTab() = backedUp.edit { it.remove(Keys.startTab) }

    /** Removes "One notification for all sessions" and "Alert when Claude waits": the notification
     * channels do that now. */
    suspend fun forgetNotificationSettings() = backedUp.edit {
        it.remove(Keys.summaryNotification)
        it.remove(Keys.waitingAlerts)
    }

    /** Removes the list of pinned shortcuts that earlier versions kept. */
    suspend fun forgetPinned() = deviceOnly.edit { it.remove(Keys.pinned) }

    val muted: Flow<Set<String>> = deviceOnly.data.map { it[Keys.muted].orEmpty() }

    /** Mutes or unmutes one session and returns all that are muted now. One edit, so two buttons
     * pressed at the same time can't undo each other. */
    suspend fun setMuted(key: String, muted: Boolean): Set<String> = deviceOnly.edit {
        val before = it[Keys.muted].orEmpty()
        it[Keys.muted] = if (muted) MuteList.mute(before, key) else MuteList.unmute(before, key)
    }[Keys.muted].orEmpty()

    suspend fun clearMuted() = deviceOnly.edit { it.remove(Keys.muted) }

    /** True when [stamp] is another than at the last start: the phone restarted or the app was updated. */
    suspend fun notificationsCleared(stamp: String): Boolean {
        var changed = false
        deviceOnly.edit {
            changed = it[Keys.notificationStamp] != stamp
            it[Keys.notificationStamp] = stamp
        }
        return changed
    }

    /** Removes the notes that earlier versions kept, and which project got them last. */
    suspend fun forgetNotes() {
        backedUp.edit { it.remove(Keys.notes) }
        deviceOnly.edit { it.remove(Keys.notesSync) }
    }
}
