package to.wim.clauder.claudeai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import to.wim.clauder.tasks.AlertLedger
import to.wim.clauder.tasks.AlertMark
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Never backed up (only backed_up_settings is, see res/xml/data_extraction_rules.xml). */
private val Context.claudeAiLogin: DataStore<Preferences> by preferencesDataStore(name = "claude_ai_login")

/**
 * The claude.ai sign-in (the `sessionKey` cookie), encrypted with a key that stays in this phone's
 * Android Keystore. It is never backed up and never sent anywhere but claude.ai.
 */
class ClaudeAiLogin(context: Context) {
    private val appContext = context.applicationContext
    private val store = appContext.claudeAiLogin
    private val sealedKey = stringPreferencesKey("sealed_session_key")
    private val organizationKey = stringPreferencesKey("organization_uuid")

    // What claude.ai showed at the last read, so the widget and alerts have it after a restart.
    // Never backed up, and forgotten with the sign-in.
    private val snapshotKey = stringPreferencesKey("thread_snapshot")
    private val chatsKey = stringPreferencesKey("project_chats")
    private val alertsKey = stringPreferencesKey("alert_marks")

    // Set when claude.ai answered that it no longer accepts this sign-in (see [SignInCheck]).
    private val refusedKey = booleanPreferencesKey("sign_in_refused")

    val isConnected: Flow<Boolean> = store.data.map { it[sealedKey] != null }

    /**
     * True while a sign-in is stored that claude.ai no longer accepts, or that this phone can no
     * longer read: the screens then ask to sign in again, and the background reads stop.
     */
    val needsSignIn: Flow<Boolean> = store.data.map { it[sealedKey] != null && it[refusedKey] == true }

    /** Notes that the stored sign-in no longer works. True when that is new. */
    suspend fun markRefused(): Boolean {
        var marked = false
        store.edit {
            if (it[sealedKey] != null && it[refusedKey] != true) {
                it[refusedKey] = true
                marked = true
            }
        }
        return marked
    }

    /** claude.ai answered with this sign-in after all: it works. True when it was marked refused. */
    suspend fun markAccepted(): Boolean {
        var cleared = false
        store.edit {
            if (it[refusedKey] != null) {
                it.remove(refusedKey)
                cleared = true
            }
        }
        return cleared
    }

    /**
     * [organization] is claude.ai's `lastActiveOrg` cookie, when the sign-in page set it. A new
     * sign-in may be another account: whatever an earlier one left behind is dropped first, so its
     * threads can never show up under, or be compared with, this one.
     */
    suspend fun save(sessionKey: String, organization: String?) {
        val sealed = SealedText.seal(keystoreKey(), sessionKey)
        ClaudeAiSync.clear()
        store.edit {
            it[sealedKey] = sealed
            if (organization != null) it[organizationKey] = organization else it.remove(organizationKey)
            it.remove(refusedKey)
            it.remove(snapshotKey)
            it.remove(chatsKey)
            it.remove(alertsKey)
        }
        ClaudeAiJob.schedule(appContext)
    }

    /** The last read of claude.ai's thread lists (see [ClaudeAiSync]). */
    val snapshot: Flow<RemoteSnapshot?> = store.data.map { prefs -> prefs[snapshotKey]?.let { RemoteThreads.snapshotFromJson(it) } }

    suspend fun saveSnapshot(snapshot: RemoteSnapshot) {
        editWhileSignedIn { it[snapshotKey] = RemoteThreads.snapshotToJson(snapshot) }
    }

    /** What the phone remembers of each project chat (see [ProjectChat]). */
    suspend fun chatWatches(): Map<String, ChatWatch> = ProjectChat.watchesFromJson(store.data.first()[chatsKey])

    suspend fun saveChatWatches(watches: Map<String, ChatWatch>) {
        editWhileSignedIn { it[chatsKey] = ProjectChat.watchesToJson(watches) }
    }

    /** Which threads last made a sound, and when (see [AlertLedger]). Device-only, like the rest. */
    suspend fun alertMarks(): Map<String, AlertMark> = AlertLedger.fromJson(store.data.first()[alertsKey])

    suspend fun saveAlertMarks(marks: Map<String, AlertMark>) {
        editWhileSignedIn { it[alertsKey] = AlertLedger.toJson(marks) }
    }

    suspend fun organization(): String? = store.data.first()[organizationKey]

    /** Keeps the organization that answered, so the next read asks it first. */
    suspend fun saveOrganization(organization: String) {
        editWhileSignedIn { it[organizationKey] = organization }
    }

    /**
     * Writes what was read from claude.ai only while a sign-in is stored, so a call that was still
     * on its way when the person signed out cannot put that account's data back after the wipe.
     */
    private suspend fun editWhileSignedIn(change: (MutablePreferences) -> Unit) {
        store.edit { if (it[sealedKey] != null) change(it) }
    }

    /** The session key, or null when there is none or it can no longer be read. */
    suspend fun sessionKey(): String? {
        val sealed = store.data.first()[sealedKey] ?: return null
        return SealedText.open(keystoreKey(), sealed)
    }

    /** Forgets the sign-in here and in the sign-in page's WebView. */
    suspend fun clear() {
        ClaudeAiJob.cancel(appContext)
        store.edit {
            it.remove(sealedKey)
            it.remove(organizationKey)
            it.remove(refusedKey)
            it.remove(snapshotKey)
            it.remove(chatsKey)
            it.remove(alertsKey)
        }
        // After the stored copy is gone, so nothing can load it back into memory.
        ClaudeAiSync.clear()
        forgetWebLogin()
    }

    private fun keystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "claude_ai_login"

        /** Removes the cookies and site data the sign-in page left, so only the encrypted copy remains. */
        fun forgetWebLogin() {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}
