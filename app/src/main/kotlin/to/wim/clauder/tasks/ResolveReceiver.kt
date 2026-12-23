package to.wim.clauder.tasks

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.clauder.ClauderApp

/** The "Resolved" button on a session that waits for you: resolves the thread on claude.ai (when
 * signed in there), so it counts as done until the person writes in it again. */
class ResolveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val app = context.applicationContext as ClauderApp
        TaskNotifier.cancel(app, key)
        val pending = goAsync()
        app.scope.launch {
            // Android wants an answer within about ten seconds, and claude.ai can take longer: the
            // work goes on in the app's scope when it does.
            val work = launch {
                // Unreachable: bring the notification back, so the button can be tried again.
                if (!app.resolveThread(key)) app.restoreNotification(key)
            }
            try {
                withTimeoutOrNull(RECEIVER_LIMIT_MS) { work.join() }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_KEY = "key"
        private const val RECEIVER_LIMIT_MS = 8_000L
    }
}
