package to.wim.clauder.claudeai

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp

/**
 * Android drops the background reads when the phone restarts. With "Start with the phone" on,
 * Android wakes Clauder here after a restart or an update: starting the app plans the 15-minute
 * reads again ([ClauderApp.onCreate]), and this asks for a first read in about a minute. Turned
 * off in the manifest; the setting turns it on ([apply]).
 */
class PhoneStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!PhoneStart.starts(intent.action)) return
        val app = context.applicationContext as ClauderApp
        val pending = goAsync()
        app.scope.launch {
            try {
                // Its notifications are back before Android may stop the app again.
                app.started.join()
                if (app.claudeAiLogin.isConnected.first() && !app.claudeAiLogin.needsSignIn.first()) ClaudeAiJob.scheduleSoon(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Lets Android wake Clauder at a restart, or not, as the setting says. */
        fun apply(context: Context, on: Boolean) {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context, PhoneStartReceiver::class.java),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
