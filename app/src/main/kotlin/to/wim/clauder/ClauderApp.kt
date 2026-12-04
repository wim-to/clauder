package to.wim.clauder

import android.app.Application
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.clauder.claudeai.ClaudeAiClient
import to.wim.clauder.claudeai.ClaudeAiJob
import to.wim.clauder.claudeai.ClaudeAiLogin
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.LiveFollow
import to.wim.clauder.claudeai.LiveSyncService
import to.wim.clauder.claudeai.NotesUpload
import to.wim.clauder.claudeai.ProjectChat
import to.wim.clauder.claudeai.PullRequests
import to.wim.clauder.claudeai.RemoteSnapshot
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.notes.NotesSync
import to.wim.clauder.settings.SettingsStore
import to.wim.clauder.shortcuts.AppShortcuts
import to.wim.clauder.tasks.AlertLedger
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tile.ClauderTileService
import to.wim.clauder.widget.Widgets

class ClauderApp : Application() {
    val store: SettingsStore by lazy { SettingsStore(this) }
    val claudeAiLogin: ClaudeAiLogin by lazy { ClaudeAiLogin(this) }

    /** For work that outlives a screen, such as reading claude.ai in the background. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        TaskNotifier.createChannels(this)
        LiveSyncService.createChannel(this)
        // Clauder no longer has a Worker: forget its address, token and the sessions it sent.
        scope.launch { store.forgetWorker() }
        scope.launch {
            ClaudeAiSync.restore(claudeAiLogin.snapshot.first())
            if (claudeAiLogin.isConnected.first() && !claudeAiLogin.needsSignIn.first()) ClaudeAiJob.schedule(this@ClauderApp)
        }
        // Redraw the widgets when something they show changes in the app.
        scope.launch {
            combine(store.settings.map { it.dynamicColor }, store.muted) { a, b -> a to b }
                .distinctUntilChanged()
                .drop(1)
                .collect { Widgets.updateTasks(this@ClauderApp) }
        }
        scope.launch { updateShortcuts() }
        // Claude reads each project's notes from a file in its project files: keep it up to date,
        // a moment after the typing stops (and once at start, to catch up on a failed upload).
        scope.launch {
            @OptIn(FlowPreview::class)
            store.notes.debounce(NOTES_UPLOAD_DELAY_MS).collect { uploadNotes() }
        }
        // Switching to or from the summary, or turning the waiting alerts on or off, redraws them all.
        scope.launch {
            store.settings.map { it.notify }
                .distinctUntilChanged()
                .drop(1)
                .collect { prefs ->
                    TaskNotifier.applyAll(this@ClauderApp, board(), store.muted.first(), prefs)
                }
        }
    }

    /** Every session the phone knows: claude.ai's last read. */
    suspend fun board(): List<to.wim.clauder.tasks.TaskList> =
        RemoteThreads.rows(ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first())

    /**
     * Mark resolved: resolves the thread behind [key] on claude.ai (as the Claude app's own Resolve
     * does). True when it worked; the row then shows Done right away.
     */
    suspend fun resolveThread(key: String): Boolean {
        val sessionKey = claudeAiLogin.sessionKey() ?: return false
        ClaudeAiSync.restore(claudeAiLogin.snapshot.first())
        val snapshot = ClaudeAiSync.resolve(ClaudeAiClient(sessionKey), claudeAiLogin.organization(), key) ?: return false
        claudeAiLogin.saveSnapshot(snapshot)
        TaskNotifier.cancel(this, key)
        Widgets.updateTasks(this)
        ClauderTileService.refresh(this)
        return true
    }

    /**
     * Mark as read: marks the thread or session behind [key] read on claude.ai, as opening it in the
     * Claude app does. True when it worked; the unread dot then goes right away.
     */
    suspend fun markRead(key: String): Boolean {
        val sessionKey = claudeAiLogin.sessionKey() ?: return false
        ClaudeAiSync.restore(claudeAiLogin.snapshot.first())
        val snapshot = ClaudeAiSync.markRead(ClaudeAiClient(sessionKey), claudeAiLogin.organization(), key) ?: return false
        claudeAiLogin.saveSnapshot(snapshot)
        Widgets.updateTasks(this)
        return true
    }

    private val notesUploading = Mutex()

    /**
     * Uploads the notes file of every project whose notes changed since its last upload, when
     * signed in to claude.ai. A failure is kept per project and shown on the Notes tab; the next
     * change or app start tries again.
     */
    suspend fun uploadNotes() = notesUploading.withLock {
        val sessionKey = claudeAiLogin.sessionKey() ?: return@withLock
        val snapshot = ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first()
        val names = snapshot?.projects.orEmpty().associate { it.id to it.name }
        val uploads = NotesSync.plan(store.notes.first(), names, store.notesSync.first())
        if (uploads.isEmpty()) return@withLock
        val calls = ClaudeAiClient(sessionKey).apply { organization = claudeAiLogin.organization() ?: snapshot?.organization }
        uploads.forEach { upload ->
            val outcome = NotesUpload.upload(calls, upload.projectId, upload.text)
            store.updateNotesSync { NotesSync.after(it, upload, outcome.ok, outcome.problem, System.currentTimeMillis()) }
        }
    }

    /**
     * Signs out of claude.ai and removes what was read with it: the stored sign-in and thread list,
     * the notifications that show thread titles and Claude's questions, the widget and tile
     * counts, and the project names on the app icon's shortcuts. It waits for a read that is still
     * running, so that read cannot save its result after the wipe.
     */
    suspend fun signOutClaudeAi() {
        claudeAiSyncing.withLock { claudeAiLogin.clear() }
        stopService(Intent(this, LiveSyncService::class.java))
        NotificationManagerCompat.from(this).cancelAll()
        AppShortcuts.update(this, null)
        Widgets.updateTasks(this)
        ClauderTileService.refresh(this)
    }

    /** Reads claude.ai in the background, when signed in there (see [syncClaudeAi]). */
    fun refreshClaudeAi() {
        scope.launch { syncClaudeAi() }
    }

    private val claudeAiSyncing = Mutex()

    /**
     * Reads claude.ai's thread lists ([ClaudeAiSync]) and project chats ([ProjectChat]), when signed
     * in there, and passes what changed on to the notifications, the widget and the tile. While a
     * project chat waits for Claude's reply, it reads again in about a minute ([ClaudeAiJob]).
     *
     * Once claude.ai no longer accepts the sign-in ([ClaudeAiLogin.needsSignIn]) nothing is read
     * until the person signs in again, except a read they asked for themselves ([asked]: Refresh),
     * which also puts things right when claude.ai accepts the sign-in after all.
     */
    suspend fun syncClaudeAi(minGapMillis: Long = ClaudeAiSync.MIN_GAP_MS, followLive: Boolean = true, asked: Boolean = false) {
        if (claudeAiSyncing.isLocked) return
        if (!asked && claudeAiLogin.needsSignIn.first()) return
        readClaudeAi(minGapMillis)
        // While a session works or waits, follow claude.ai live (LiveSyncService stops by itself).
        if (followLive) LiveSyncService.ensure(this, liveRows(System.currentTimeMillis()).isNotEmpty())
    }

    /**
     * The sessions to follow live at [nowMillis] ([LiveFollow]): none when signed out, when
     * claude.ai no longer accepts the sign-in, or when it couldn't be read for a while.
     */
    suspend fun liveRows(nowMillis: Long): List<to.wim.clauder.tasks.TaskList> {
        if (claudeAiLogin.sessionKey() == null || claudeAiLogin.needsSignIn.first()) return emptyList()
        val snapshot = ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first()
        if (!LiveFollow.trusted(snapshot?.fetchedAtMillis, ClaudeAiSync.failedReads, nowMillis)) return emptyList()
        return LiveFollow.followed(RemoteThreads.rows(snapshot), nowMillis)
    }

    /**
     * claude.ai no longer accepts the sign-in, or this phone can no longer read it: remember it
     * (the screens then show "Sign in again") and stop reading in the background. What was read
     * before stays on screen until the person signs in again or signs out.
     */
    private suspend fun signInRefused() {
        if (!claudeAiLogin.markRefused()) return
        ClaudeAiJob.cancel(this)
        stopService(Intent(this, LiveSyncService::class.java))
    }

    private suspend fun readClaudeAi(minGapMillis: Long) {
        claudeAiSyncing.withLock {
            val key = claudeAiLogin.sessionKey()
            if (key == null) {
                // A stored sign-in that can't be opened any more (the phone's key is gone). Signed out: nothing to mark.
                signInRefused()
                return
            }
            val now = System.currentTimeMillis()
            val watches = claudeAiLogin.chatWatches()
            val before = ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first()
            ClaudeAiSync.restore(before)
            val calls = ClaudeAiClient(key)
            val snapshot = ClaudeAiSync.refresh(
                calls, claudeAiLogin.organization(), now, { claudeAiLogin.saveOrganization(it) }, minGapMillis,
                // Only for the sign-in this read used: a newer one may already have taken its place.
                onSignInRefused = { if (claudeAiLogin.sessionKey() == key) signInRefused() },
            )
            // claude.ai answered a read the person asked for: the sign-in works after all.
            if (snapshot != null && claudeAiLogin.markAccepted()) ClaudeAiJob.schedule(this)
            if (snapshot == null) {
                // Skipped (a read ran less than a minute ago) or claude.ai didn't answer: keep following.
                if (ProjectChat.anyWaiting(watches.values, now)) ClaudeAiJob.scheduleSoon(this)
                return
            }
            claudeAiLogin.saveSnapshot(snapshot)
            showRemoteChanges(before, snapshot)
            // Launchers limit how often shortcuts change, so only when the latest projects did.
            if (AppShortcuts.changed(before, snapshot)) AppShortcuts.update(this, snapshot)
            val round = ProjectChat.round(calls, snapshot.projects, watches, now)
            claudeAiLogin.saveChatWatches(round.watches)
            round.replies.forEach { TaskNotifier.showChatReply(this, it) }
            round.cancel.forEach { TaskNotifier.cancelChatReply(this, it) }
            if (ProjectChat.anyWaiting(round.watches.values, now)) ClaudeAiJob.scheduleSoon(this)
        }
    }

    /** Updates the notifications of sessions whose shown state the new read changed. The first read
     * after signing in shows what is there without a sound. */
    private suspend fun showRemoteChanges(before: RemoteSnapshot?, after: RemoteSnapshot) {
        val board = RemoteThreads.rows(after)
        val earlier = RemoteThreads.rows(before)
        // CI that failed or a merge since the last read, with the title of the row that links to it.
        if (before != null) {
            PullRequests.alerts(before.pullRequests, after.pullRequests).forEach { alert ->
                val row = PullRequests.threadFor(alert, RemoteThreads.rows(after, includeInactive = true) + RemoteThreads.rows(before, includeInactive = true))
                if (row == null || row.key !in store.muted.first()) TaskNotifier.showPrAlert(this, alert, row)
            }
        }
        val changes = RemoteThreads.changes(earlier, board)
        if (changes.shown.isEmpty() && changes.gone.isEmpty()) return
        val muted = store.muted.first()
        val prefs = store.current().notify
        val now = System.currentTimeMillis()
        // Which threads made a sound when, so one that keeps going back and forth makes one.
        val marks = claudeAiLogin.alertMarks().toMutableMap()
        changes.gone.forEach {
            TaskNotifier.cancel(this, it)
            marks[it]?.let { m -> marks[it] = m.copy(workingSince = null) }
        }
        changes.shown.forEach { (previous, list) ->
            val (sound, mark) = AlertLedger.decide(previous, list, marks[list.key], now)
            marks[list.key] = mark
            // A new reply to a result shows up again on the quiet "Updates" channel.
            val reply = prefs.waitingAlerts && AlertLedger.newReply(previous, list)
            TaskNotifier.apply(this, list, board, muted, prefs, alert = before != null && (sound || reply))
        }
        claudeAiLogin.saveAlertMarks(AlertLedger.prune(marks, now))
        Widgets.updateTasks(this)
        ClauderTileService.refresh(this)
    }

    /** The app icon's long-press shortcuts follow the latest projects. Shortcuts pinned by an
     * earlier version are greyed out with a note, since only the launcher can remove them. */
    private suspend fun updateShortcuts() {
        store.forgetPinned()
        AppShortcuts.update(this, ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first())
    }

    private companion object {
        const val NOTES_UPLOAD_DELAY_MS = 3_000L
    }
}
