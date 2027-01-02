package to.wim.clauder

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.clauder.claudeai.ClaudeAiClient
import to.wim.clauder.claudeai.ClaudeAiJob
import to.wim.clauder.claudeai.ClaudeAiLogin
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.LiveFollow
import to.wim.clauder.claudeai.LiveSyncService
import to.wim.clauder.claudeai.ProjectChat
import to.wim.clauder.claudeai.ReadReason
import to.wim.clauder.claudeai.PullRequests
import to.wim.clauder.claudeai.RemoteSnapshot
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.claudeai.SignIn
import to.wim.clauder.settings.SettingsStore
import to.wim.clauder.shortcuts.AppShortcuts
import to.wim.clauder.tasks.AlertLedger
import to.wim.clauder.tasks.NotificationPlan
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tile.ClauderTileService
import to.wim.clauder.widget.Widgets

class ClauderApp : Application() {
    val store: SettingsStore by lazy { SettingsStore(this) }
    val claudeAiLogin: ClaudeAiLogin by lazy { ClaudeAiLogin(this) }

    /** For work that outlives a screen, such as reading claude.ai in the background. */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            // A phone without room to store something (a sign-out, a flag) is no reason to stop the app.
            if (e !is IOException) Thread.currentThread().run { uncaughtExceptionHandler?.uncaughtException(this, e) }
        },
    )

    /** Done once what the last read showed, and its notifications, are back after a start. */
    lateinit var started: Job
        private set

    override fun onCreate() {
        super.onCreate()
        TaskNotifier.createChannels(this)
        LiveSyncService.createChannel(this)
        // Clauder no longer has a Worker: forget its address, token and the sessions it sent.
        scope.launch { store.forgetWorker() }
        scope.launch { store.forgetNotes() }
        scope.launch { store.forgetStartTab() }
        scope.launch { store.forgetNotificationSettings() }
        started = scope.launch {
            restoreSnapshot()
            restoreClearedNotifications()
            if (mayRunByItself()) ClaudeAiJob.schedule(this@ClauderApp)
        }
        // Redraw the widgets when something they show changes in the app.
        scope.launch {
            combine(store.settings.map { it.dynamicColor }, store.muted) { a, b -> a to b }
                .distinctUntilChanged()
                .drop(1)
                .collect { Widgets.updateTasks(this@ClauderApp) }
        }
        scope.launch { updateShortcuts() }
        // The setting is backed up, Android's switch for the receiver is not: keep them the same.
        scope.launch {
            store.settings.map { it.startWithPhone }
                .distinctUntilChanged()
                .collect { to.wim.clauder.claudeai.PhoneStartReceiver.apply(this@ClauderApp, it) }
        }
    }

    /** Whether Clauder reads in the background and shows notifications: turned on, and signed in ([LiveFollow.allowed]). */
    suspend fun mayRunByItself(): Boolean =
        LiveFollow.allowed(store.on.first(), claudeAiLogin.isConnected.first(), claudeAiLogin.needsSignIn.first())

    /** Turned on, and nothing was read since: that read shows what waits without a sound, as after signing in. */
    @Volatile
    private var catchingUp = false

    /**
     * The switch in the title bar and the Quick Settings tile. Off: the background reads and the live connection stop
     * and every notification goes. On: claude.ai is read at once, and what waits shows again without a sound.
     */
    suspend fun setOn(on: Boolean) {
        account.withLock {
            if (store.on.first() == on || store.setOn(on) != on) return
            catchingUp = on
            if (!on) {
                ClaudeAiJob.cancel(this)
                stopService(Intent(this, LiveSyncService::class.java))
                NotificationManagerCompat.from(this).cancelAll()
            } else if (mayRunByItself()) {
                ClaudeAiJob.schedule(this)
            }
            Widgets.updateTasks(this)
            ClauderTileService.refresh(this)
        }
        if (on) {
            // The read first, so the notifications don't start with what was true when it was turned off.
            syncClaudeAi()
            redrawNotifications()
        }
    }

    /** Android takes every notification away at a restart, an update and when they are turned off: puts
     * them back without a sound. */
    suspend fun restoreClearedNotifications() {
        if (store.notificationsCleared(notificationStamp())) redrawNotifications()
    }

    /** Differs after every restart of the phone, every update of the app and every change of the permission. */
    private fun notificationStamp(): String {
        val boots = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
        return "$boots/${packageManager.getPackageInfo(packageName, 0).lastUpdateTime}/${TaskNotifier.canNotify(this)}"
    }

    /** Runs [work]; false when this phone couldn't store the result (full storage), instead of stopping the app. */
    private suspend fun stored(work: suspend () -> Boolean): Boolean = try {
        work()
    } catch (e: IOException) {
        false
    }

    /** Puts back what the last read showed. A sign-out or sign-in in the meantime wins ([ClaudeAiSync.generation]). */
    private suspend fun restoreSnapshot(generation: Int = ClaudeAiSync.generation) {
        ClaudeAiSync.restore(claudeAiLogin.snapshot.first(), generation)
    }

    /** Every session the phone knows: claude.ai's last read. */
    suspend fun board(): List<to.wim.clauder.tasks.TaskList> =
        RemoteThreads.rows(ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first())

    /**
     * Mark resolved: resolves the thread behind [key] on claude.ai (as the Claude app's own Resolve
     * does). True when it worked; the row then shows Done right away.
     */
    suspend fun resolveThread(key: String): Boolean = stored {
        val (generation, current) = currentSignIn()
        val signIn = current ?: return@stored false
        restoreSnapshot(generation)
        // Before it is resolved: a plain session's row is gone after that.
        val pr = prUrlOf(key)
        ClaudeAiSync.resolve(ClaudeAiClient(signIn.sessionKey), signIn.organization, key, generation) ?: return@stored false
        account.withLock {
            if (!claudeAiLogin.saveSnapshot(signIn)) return@withLock false
            // Resolved: when it waits again, that is a new wait and alerts.
            val marks = claudeAiLogin.alertMarks()
            if (key in marks) claudeAiLogin.saveAlertMarks(signIn, marks - key)
            TaskNotifier.cancel(this, key)
            pr?.let { TaskNotifier.cancelPrAlert(this, it) }
            Widgets.updateTasks(this)
            ClauderTileService.refresh(this)
            true
        }
    }

    /** Puts the checked-off thread behind [key] back on claude.ai. True when it worked. */
    suspend fun reopenThread(key: String): Boolean = stored {
        val (generation, current) = currentSignIn()
        val signIn = current ?: return@stored false
        restoreSnapshot(generation)
        ClaudeAiSync.reopen(ClaudeAiClient(signIn.sessionKey), signIn.organization, key, generation) ?: return@stored false
        account.withLock {
            if (!claudeAiLogin.saveSnapshot(signIn)) return@withLock false
            Widgets.updateTasks(this)
            ClauderTileService.refresh(this)
            true
        }
    }

    /**
     * Marks the thread or session behind [key] read on claude.ai, as opening it in the Claude app
     * does. True when it worked.
     */
    suspend fun markRead(key: String): Boolean = stored {
        val (generation, current) = currentSignIn()
        val signIn = current ?: return@stored false
        restoreSnapshot(generation)
        ClaudeAiSync.markRead(ClaudeAiClient(signIn.sessionKey), signIn.organization, key, generation) ?: return@stored false
        if (!claudeAiLogin.saveSnapshot(signIn)) return@stored false
        Widgets.updateTasks(this)
        true
    }

    /** Mutes or unmutes the session behind [key] and redraws its notification. */
    suspend fun setMuted(key: String, muted: Boolean) = account.withLock {
        val all = store.setMuted(key, muted)
        val list = board().firstOrNull { it.key == key }
        if (muted || list == null) {
            TaskNotifier.cancel(this, key)
            if (muted) prUrlOf(key)?.let { TaskNotifier.cancelPrAlert(this, it) }
        } else if (store.on.first()) {
            // Also when it was a plain alert, which the mute took away.
            TaskNotifier.apply(this, list, all, alert = false, restore = true)
        }
        ClauderTileService.refresh(this)
    }

    /** The link of the pull request of the thread behind [key]. */
    private fun prUrlOf(key: String): String? =
        RemoteThreads.rows(ClaudeAiSync.snapshot.value, includeInactive = true).firstOrNull { it.key == key }?.pr?.url

    /** Puts the notification of the session behind [key] back without a sound, after the app took it away itself. */
    suspend fun restoreNotification(key: String) = account.withLock {
        if (!store.on.first()) return@withLock
        val list = board().firstOrNull { it.key == key } ?: return@withLock
        TaskNotifier.apply(this, list, store.muted.first(), alert = false, restore = true)
    }

    /** Posts every notification again as it should be now, without a sound, once notifications
     * are allowed. */
    suspend fun redrawNotifications() = account.withLock {
        if (!store.on.first()) return@withLock
        // Once claude.ai ended the sign-in nothing updates "Working" any more, and the notice about it belongs there.
        val ended = claudeAiLogin.needsSignIn.first()
        TaskNotifier.applyAll(this, board().filter { !ended || it.state != SessionState.Running }, store.muted.first())
        if (ended) TaskNotifier.showSignedOut(this)
    }

    /**
     * Held while signing in or out, and while a read passes on what it found (stores it, updates
     * notifications, shortcuts, widget and tile), so nothing of one account can appear after the
     * switch to another. Never held during a call to claude.ai, so signing out doesn't wait for one.
     */
    private val account = Mutex()

    /** The stored sign-in with the [ClaudeAiSync.generation] it belongs to, never one of each side of a switch. */
    private suspend fun currentSignIn(): Pair<Int, SignIn?> =
        account.withLock { ClaudeAiSync.generation to claudeAiLogin.signIn() }

    /** One read of claude.ai at a time. */
    private val claudeAiSyncing = Mutex()

    /** The read that is running, so signing in or out can stop it. */
    @Volatile
    private var reading: Job? = null

    /**
     * Signs in to claude.ai with the key its sign-in page gave. There may still be an earlier
     * sign-in, of another account: what the phone shows of that one goes first.
     */
    suspend fun signInClaudeAi(sessionKey: String, organization: String?) {
        account.withLock {
            reading?.cancel()
            claudeAiLogin.save(sessionKey, organization)
            clearAccountSurfaces()
        }
    }

    /**
     * Signs out of claude.ai and removes what was read with it: the stored sign-in and thread list,
     * the notifications that show thread titles and Claude's questions, the widget and tile
     * counts, the list of muted sessions, and the project names on the app icon's shortcuts. A read
     * that is still running is stopped and can no longer save or show its result.
     */
    suspend fun signOutClaudeAi() {
        account.withLock {
            reading?.cancel()
            claudeAiLogin.clear()
            store.clearMuted()
            clearAccountSurfaces()
        }
    }

    private suspend fun clearAccountSurfaces() {
        // The live connection holds the earlier sign-in; the next read starts a new one when needed.
        stopService(Intent(this, LiveSyncService::class.java))
        NotificationManagerCompat.from(this).cancelAll()
        AppShortcuts.update(this, null)
        Widgets.updateTasks(this)
        ClauderTileService.refresh(this)
    }

    /**
     * Reads claude.ai's thread lists ([ClaudeAiSync]) and project chats ([ProjectChat]), when signed
     * in there, and passes what changed on to the notifications, the widget and the tile. While a
     * project chat waits for Claude's reply, it reads again in about a minute ([ClaudeAiJob]).
     * While another read runs, it waits for that one first; its result then usually makes this one
     * unnecessary ([ReadReason.minGapMillis]).
     *
     * Once claude.ai no longer accepts the sign-in ([ClaudeAiLogin.needsSignIn]) nothing is read
     * until the person signs in again, except a read they asked for themselves ([ReadReason.Asked]),
     * which also puts things right when claude.ai accepts the sign-in after all.
     */
    suspend fun syncClaudeAi(reason: ReadReason = ReadReason.Background, followLive: Boolean = true) {
        if (!reason.despiteRefusal && claudeAiLogin.needsSignIn.first()) return
        // In the app's own scope, so signing in or out stops the read but not the caller.
        scope.launch {
            claudeAiSyncing.withLock {
                reading = currentCoroutineContext().job
                try {
                    readClaudeAi(reason)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Storage that is full, a launcher or widget host that refuses: this read is
                    // lost, the next one starts from what it showed. Uncaught it would stop the app, every 15 minutes.
                } finally {
                    reading = null
                }
            }
        }.join()
        // While a session works or waits, follow claude.ai live (LiveSyncService stops by itself).
        if (followLive) LiveSyncService.ensure(this, liveRows(System.currentTimeMillis()).isNotEmpty())
    }

    /**
     * The sessions to follow live at [nowMillis] ([LiveFollow]): none when turned off or signed out, when
     * claude.ai no longer accepts the sign-in, or when it couldn't be read for a while.
     */
    suspend fun liveRows(nowMillis: Long): List<to.wim.clauder.tasks.TaskList> {
        if (!mayRunByItself() || claudeAiLogin.signIn() == null) return emptyList()
        val snapshot = ClaudeAiSync.snapshot.value ?: claudeAiLogin.snapshot.first()
        if (!LiveFollow.trusted(snapshot?.fetchedAtMillis, ClaudeAiSync.failedReads, nowMillis)) return emptyList()
        return LiveFollow.followed(RemoteThreads.rows(snapshot), nowMillis)
    }

    /**
     * claude.ai no longer accepts [signIn], or this phone can no longer read the stored one (null): remember it
     * (the screens then show "Sign in again") and stop reading in the background. What was read
     * before stays on screen until the person signs in again or signs out. A notification says so, as no
     * thread can alert any more, and "Working" goes, which nothing would update.
     */
    private suspend fun signInRefused(signIn: SignIn?) = account.withLock {
        if (!claudeAiLogin.markRefused(signIn)) return@withLock
        ClaudeAiJob.cancel(this)
        stopService(Intent(this, LiveSyncService::class.java))
        board().filter { it.state == SessionState.Running }.forEach { TaskNotifier.cancel(this, it.key) }
        if (store.on.first()) TaskNotifier.showSignedOut(this)
    }

    private suspend fun readClaudeAi(reason: ReadReason) {
        val (generation, signIn) = currentSignIn()
        if (signIn == null) {
            // A stored sign-in that can't be opened any more (the phone's key is gone). Signed out: nothing to mark.
            signInRefused(null)
            return
        }
        val now = System.currentTimeMillis()
        val watches = claudeAiLogin.chatWatches()
        restoreSnapshot(generation)
        val before = ClaudeAiSync.snapshot.value
        val calls = ClaudeAiClient(signIn.sessionKey)
        val snapshot = ClaudeAiSync.refresh(
            calls, signIn.organization, now, { claudeAiLogin.saveOrganization(signIn, it) }, reason.minGapMillis,
            // Only for the sign-in this read used: a newer one may already have taken its place.
            onSignInRefused = { signInRefused(signIn) },
            generation = generation,
            everything = reason.everything,
        )
        if (snapshot == null) {
            // Skipped (a read ran less than a minute ago) or claude.ai didn't answer: keep following.
            if (ProjectChat.anyWaiting(watches.values, now) && mayRunByItself()) ClaudeAiJob.scheduleSoon(this)
            return
        }
        var accepted = false
        val current = account.withLock {
            if (!claudeAiLogin.saveSnapshot(signIn)) return@withLock false
            // claude.ai answered a read the person asked for: the sign-in works after all.
            accepted = claudeAiLogin.markAccepted(signIn)
            if (accepted) {
                if (store.on.first()) ClaudeAiJob.schedule(this)
                TaskNotifier.cancelSignedOut(this)
            }
            // As it is now: a thread checked off since this read ended stays checked off.
            showRemoteChanges(signIn, before, ClaudeAiSync.snapshot.value ?: snapshot)
            // Launchers limit how often shortcuts change, so only when the latest projects did.
            if (AppShortcuts.changed(before, snapshot)) AppShortcuts.update(this, snapshot)
            true
        }
        if (!current) return
        // "Working" went when the sign-in seemed to have ended.
        if (accepted) redrawNotifications()
        val round = ProjectChat.round(calls, snapshot.projects, watches, now)
        account.withLock {
            if (!claudeAiLogin.saveChatWatches(signIn, round.watches)) return@withLock
            val on = store.on.first()
            if (on) round.replies.forEach { TaskNotifier.showChatReply(this, it) }
            round.cancel.forEach { TaskNotifier.cancelChatReply(this, it) }
            if (on && ProjectChat.anyWaiting(round.watches.values, now)) ClaudeAiJob.scheduleSoon(this)
        }
    }

    /** Updates the notifications of sessions whose shown state the new read changed. The first read
     * after signing in or turning Clauder on shows what is there without a sound. While Clauder is off none show, but
     * what a thread last told is still kept up to date. */
    private suspend fun showRemoteChanges(signIn: SignIn, before: RemoteSnapshot?, after: RemoteSnapshot) {
        val on = store.on.first()
        val first = before == null || catchingUp
        if (on) catchingUp = false
        val board = RemoteThreads.rows(after)
        val earlier = RemoteThreads.rows(before)
        // CI that failed or a merge since the last read, with the title of the row that links to it.
        val alerted = mutableSetOf<String>()
        if (before != null) {
            // First, as a merge since the last read shows in the same place.
            PullRequests.recovered(before.pullRequests, after.pullRequests).forEach { TaskNotifier.cancelPrAlert(this, it) }
            PullRequests.alerts(before.pullRequests, after.pullRequests).forEach { alert ->
                val known = RemoteThreads.rows(before, includeInactive = true)
                val row = PullRequests.threadFor(alert, RemoteThreads.rows(after, includeInactive = true) + known)
                // One that was already checked off stays quiet, as a muted one does.
                val checkedOff = row != null && known.any { it.key == row.key && it.isFinished }
                if (on && !first && !checkedOff && (row == null || row.key !in store.muted.first())) {
                    alerted += alert.pr.url
                    TaskNotifier.showPrAlert(this, alert, row)
                }
            }
        }
        val changes = RemoteThreads.changes(earlier, board)
        val all = RemoteThreads.rows(after, includeInactive = true).associateBy { it.key }
        val allBefore = RemoteThreads.rows(before, includeInactive = true).associateBy { it.key }
        // Resolved in the Claude app, also from idle: the alert about its pull request goes too.
        val finished = all.values.filter { it.isFinished && allBefore[it.key]?.isFinished == false }
        finished.forEach { row -> row.pr?.let { TaskNotifier.cancelPrAlert(this, it.url) } }
        // Archived there: it left the list, and so did "CI failed". "Merged" stays until it is read.
        (allBefore - all.keys).values.mapNotNull { it.pr }.filter { it.state == PrState.Open && it.url !in alerted }.forEach { TaskNotifier.cancelPrAlert(this, it.url) }
        if (changes.shown.isEmpty() && changes.gone.isEmpty() && finished.isEmpty()) {
            // The widget counts the minutes a session waits, so it is drawn again now and then.
            val now = System.currentTimeMillis()
            if (board.isNotEmpty() && now - widgetDrawnMillis !in 0 until WIDGET_AGE_MS) {
                widgetDrawnMillis = now
                Widgets.updateTasks(this)
            }
            return
        }
        val muted = store.muted.first()
        val now = System.currentTimeMillis()
        // Which threads made a sound when, so one that keeps going back and forth makes one.
        val marks = claudeAiLogin.alertMarks().toMutableMap()
        (changes.gone + finished.map { it.key }).distinct().forEach {
            AlertLedger.left(marks[it], all[it]?.state, now)?.let { m -> marks[it] = AlertLedger.away(m, TaskNotifier.isShowing(this, it)) }
            TaskNotifier.cancel(this, it)
        }
        // The most urgent first, as Android drops notifications when many come at once.
        changes.shown.sortedByDescending { (_, list) -> NotificationPlan.urgency(list.apiStatus) }.forEach { (previous, list) ->
            val (sound, mark) = AlertLedger.decide(previous, list, marks[list.key], now)
            val show = AlertLedger.show(previous, list, mark, TaskNotifier.isShowing(this, list.key))
            val posted = !on || TaskNotifier.apply(
                this, list, muted,
                alert = !first && (sound || show.news),
                restore = first || show.shown || NotificationPlan.newLiveUpdate(previous, list),
            )
            marks[list.key] = if (posted) show.mark else show.mark.copy(shown = null)
        }
        claudeAiLogin.saveAlertMarks(signIn, AlertLedger.prune(marks, now, all.keys))
        widgetDrawnMillis = now
        Widgets.updateTasks(this)
        ClauderTileService.refresh(this)
    }

    /** When the sessions widget was last drawn after a read. */
    @Volatile
    private var widgetDrawnMillis = 0L

    /** The app icon's long-press shortcuts follow the latest projects. Shortcuts pinned by an
     * earlier version are greyed out with a note, since only the launcher can remove them. */
    private suspend fun updateShortcuts() {
        store.forgetPinned()
        account.withLock { AppShortcuts.update(this, claudeAiLogin.snapshot.first()) }
    }

    private companion object {
        /** How often a read that changed nothing still redraws the sessions widget. */
        const val WIDGET_AGE_MS = 60_000L
    }
}
