package to.wim.clauder.claudeai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import to.wim.clauder.tasks.AlertLedger
import to.wim.clauder.tasks.AlertMark

/** Never backed up (only backed_up_settings is, see res/xml/data_extraction_rules.xml). */
private val Context.claudeAiLogin: DataStore<Preferences> by preferencesDataStore(
    name = "claude_ai_login",
    // A damaged file would otherwise crash the app at every start: begin again, signed out.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * One claude.ai sign-in, as stored. [id] is its encrypted copy, which differs for every sign-in
 * (even of the same account), so what a call brings back is only kept while this one is still stored.
 */
class SignIn(val sessionKey: String, val organization: String?, val id: String)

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

    /** A number that differs for every sign-in, null while signed out: screens read again when it changes. */
    val signInNumber: Flow<Int?> = store.data.map { it[sealedKey]?.hashCode() }

    /**
     * True while a sign-in is stored that claude.ai no longer accepts, or that this phone can no
     * longer read: the screens then ask to sign in again, and the background reads stop.
     */
    val needsSignIn: Flow<Boolean> = store.data.map { it[sealedKey] != null && it[refusedKey] == true }

    /** Notes that the stored sign-in no longer works: [signIn], or with null whichever is stored.
     * True when that is new. */
    suspend fun markRefused(signIn: SignIn?): Boolean {
        var marked = false
        store.edit {
            val stored = it[sealedKey]
            if (stored != null && (signIn == null || signIn.id == stored) && it[refusedKey] != true) {
                it[refusedKey] = true
                marked = true
            }
        }
        return marked
    }

    /** claude.ai answered with [signIn] after all: it works. True when it was marked refused. */
    suspend fun markAccepted(signIn: SignIn): Boolean {
        var cleared = false
        editFor(signIn) {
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
     * threads can never show up under, or be compared with, this one. Called by
     * [to.wim.clauder.ClauderApp.signInClaudeAi], which also clears the notifications and the rest.
     */
    suspend fun save(sessionKey: String, organization: String?) {
        val sealed = SealedText.seal(newKeystoreKey(), sessionKey)
        store.edit {
            it[sealedKey] = sealed
            if (organization != null) it[organizationKey] = organization else it.remove(organizationKey)
            it.remove(refusedKey)
            it.remove(snapshotKey)
            it.remove(chatsKey)
            it.remove(alertsKey)
        }
        ClaudeAiJob.cancel(appContext)
        // After the stored copy is gone, so nothing can load it back into memory.
        ClaudeAiSync.clear()
        ClaudeAiJob.schedule(appContext)
    }

    /** The last read of claude.ai's thread lists (see [ClaudeAiSync]). */
    val snapshot: Flow<RemoteSnapshot?> = store.data.map { prefs -> prefs[snapshotKey]?.let { RemoteThreads.snapshotFromJson(it) } }

    /** Stores what [ClaudeAiSync] shows now, so of two writes the last one always has the newest.
     * False when [signIn] is no longer the stored one. */
    suspend fun saveSnapshot(signIn: SignIn): Boolean = editFor(signIn) { prefs ->
        ClaudeAiSync.snapshot.value?.let { prefs[snapshotKey] = RemoteThreads.snapshotToJson(it) }
    }

    /** What the phone remembers of each project chat (see [ProjectChat]). */
    suspend fun chatWatches(): Map<String, ChatWatch> = ProjectChat.watchesFromJson(store.data.first()[chatsKey])

    /** False when [signIn] is no longer the stored one. */
    suspend fun saveChatWatches(signIn: SignIn, watches: Map<String, ChatWatch>): Boolean =
        editFor(signIn) { it[chatsKey] = ProjectChat.watchesToJson(watches) }

    /** Which threads last made a sound, and when (see [AlertLedger]). Device-only, like the rest. */
    suspend fun alertMarks(): Map<String, AlertMark> = AlertLedger.fromJson(store.data.first()[alertsKey])

    suspend fun saveAlertMarks(signIn: SignIn, marks: Map<String, AlertMark>) {
        editFor(signIn) { it[alertsKey] = AlertLedger.toJson(marks) }
    }

    /** Keeps the organization that answered, so the next read asks it first. */
    suspend fun saveOrganization(signIn: SignIn, organization: String) {
        editFor(signIn) { it[organizationKey] = organization }
    }

    /**
     * Writes what was read from claude.ai only while [signIn], the one it was read with, is still
     * stored: a call that was on its way when the person signed out, or signed in as someone else,
     * cannot put the earlier account's data back. True when it was written.
     */
    private suspend fun editFor(signIn: SignIn, change: (MutablePreferences) -> Unit): Boolean {
        var current = false
        try {
            store.edit {
                current = it[sealedKey] == signIn.id
                if (current) change(it)
            }
        } catch (e: IOException) {
            // No room to store it: what was read or done still counts and shows, until the app stops.
        }
        return current
    }

    /** The stored sign-in, or null when there is none or it can no longer be read. */
    suspend fun signIn(): SignIn? {
        val prefs = store.data.first()
        val sealed = prefs[sealedKey] ?: return null
        val sessionKey = open(sealed) ?: run {
            // The Keystore is a separate process that can fail for a moment: ask it once more.
            delay(KEYSTORE_RETRY_MS)
            open(sealed)
        }
        return sessionKey?.let { SignIn(it, prefs[organizationKey], sealed) }
    }

    private fun open(sealed: String): String? = try {
        storedKeystoreKey()?.let { SealedText.open(it, sealed) }
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: ProviderException) {
        null
    }

    /** Forgets the sign-in here and in the sign-in page's WebView. */
    suspend fun clear() {
        store.edit {
            it.remove(sealedKey)
            it.remove(organizationKey)
            it.remove(refusedKey)
            it.remove(snapshotKey)
            it.remove(chatsKey)
            it.remove(alertsKey)
        }
        ClaudeAiJob.cancel(appContext)
        // After the stored copy is gone, so nothing can load it back into memory.
        ClaudeAiSync.clear()
        forgetWebLogin()
    }

    private fun storedKeystoreKey(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(KEY_ALIAS, null) as? SecretKey

    /** A fresh key for every sign-in: it replaces the earlier one, which then opens nothing any more. */
    private fun newKeystoreKey(): SecretKey {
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
        private const val KEYSTORE_RETRY_MS = 300L

        /** Removes the cookies and site data the sign-in page left, so only the encrypted copy remains. */
        fun forgetWebLogin() {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}
