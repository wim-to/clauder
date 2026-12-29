package to.wim.clauder.claudeai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.clauder.ClauderApp
import to.wim.clauder.MainActivity
import to.wim.clauder.R

/**
 * Follows claude.ai live while a session works or waits for you ([LiveFollow]): keeps its event
 * streams open and reads it as soon as a status changes ([LiveStreams]), else every few minutes
 * (every [LiveFollow.POLL_MS] while no stream is open; less often with the screen off), and stops by itself once nothing is going on,
 * or once claude.ai couldn't be read for a while or no longer accepts the sign-in ([ClauderApp.liveRows]).
 * Android only lets an app keep reading in the background from a foreground service, which shows a
 * quiet notification on its own channel while it runs. Wim chose this on 2 December 2026.
 */
class LiveSyncService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    /** The latest start, so a start that comes in while the loop ends isn't lost. */
    @Volatile
    private var latestStart = 0

    /** How many sessions the notification last said it follows. */
    @Volatile
    private var following = 0

    /** Whether the phone is in use: with the screen off, claude.ai is read less often. */
    private val screenOn = MutableStateFlow(true)
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn.value = intent.action == Intent.ACTION_SCREEN_ON
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Only Android sends these two. Registered first, so a change right after the look isn't missed.
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screenOn.value = getSystemService(PowerManager::class.java).isInteractive
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as ClauderApp
        latestStart = startId
        try {
            startForeground(NOTIFICATION_ID, notification(this, following), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: Android refused it from the background.
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop?.isActive != true) {
            loop = scope.launch {
                do follow(app) while (isActive && !stopSelfResult(latestStart))
            }
        }
        return START_NOT_STICKY
    }

    /** Reads and listens until nothing is left to follow. */
    private suspend fun follow(app: ClauderApp) = coroutineScope {
        var listener: LiveListener? = null
        while (isActive) {
            app.syncClaudeAi(minGapMillis = LiveStreams.MIN_GAP_MS - 1_000, followLive = false)
            val now = System.currentTimeMillis()
            val signIn = app.claudeAiLogin.signIn()
            val followed = app.liveRows(now)
            if (signIn == null || followed.isEmpty()) break
            following = followed.size
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(this@LiveSyncService, following))
            // Keep claude.ai's event streams open and wait for a status change; read anyway
            // after a few minutes, or sooner while no stream is open.
            val live = listener ?: LiveListener(
                ClaudeAiClient(signIn.sessionKey).apply { organization = signIn.organization },
                this,
            ).also { listener = it }
            live.follow(LiveStreams.paths(followed))
            val changed = live.awaitChange(LiveStreams.readEvery(live.connected && LiveStreams.covers(followed), screenOn.value))
            if (changed) awaitGap(now)
        }
        listener?.close()
    }

    /** Waits until the shortest time between two reads has passed since [readAt], which gets shorter
     * at once when the screen goes on. */
    private suspend fun awaitGap(readAt: Long) {
        while (true) {
            val on = screenOn.value
            val left = LiveStreams.minGap(on) - (System.currentTimeMillis() - readAt)
            if (left <= 0) return
            withTimeoutOrNull(left) { screenOn.first { it != on } }
        }
    }

    /** Android 15 limits data sync services to about 6 hours a day; after that it stops here. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "live"
        private const val NOTIFICATION_ID = 0x7c1a0100

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_live), NotificationManager.IMPORTANCE_MIN)
                    .apply { description = context.getString(R.string.channel_live_description) },
            )
        }

        /**
         * Starts following live when [shouldFollow], unless it already runs. Android refuses a start
         * from the background unless Clauder may ignore battery optimisation; then the 15-minute
         * reads go on as before, and the next time the app opens it starts.
         */
        fun ensure(context: Context, shouldFollow: Boolean) {
            if (!shouldFollow) return
            try {
                context.startForegroundService(Intent(context, LiveSyncService::class.java))
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (a subclass) or a background start refused.
            }
        }

        private fun notification(context: Context, count: Int): Notification {
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_clauder)
                .setContentTitle(context.getString(R.string.live_title))
                .setContentText(if (count > 0) context.resources.getQuantityString(R.plurals.live_sessions, count, count) else null)
                .setContentIntent(open)
                .setOngoing(true)
                .setShowWhen(false)
                .build()
        }
    }
}
