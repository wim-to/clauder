package to.wim.clauder

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import to.wim.clauder.settings.Settings
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.shortcuts.AppShortcuts
import to.wim.clauder.tasks.NotificationAsk
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.ui.ClauderRoot
import to.wim.clauder.ui.theme.AppTheme
import to.wim.clauder.ui.theme.isDarkTheme

class MainActivity : ComponentActivity() {
    /** Bumped on every resume, so screens re-check permissions the user may have changed. */
    private val resumes = mutableIntStateOf(0)

    /** What a shortcut or widget button asked to open, until the screens have opened it. */
    private val launch = mutableStateOf<AppLaunch?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ClauderApp
        couldNotify = TaskNotifier.canNotify(this)
        if (savedInstanceState == null) launch.value = launchOf(intent)
        val askForNotifications =
            NotificationAsk.onStart(Build.VERSION.SDK_INT, TaskNotifier.canNotify(this), savedInstanceState == null)
        setContent {
            // Android's own notification popup; the answer shows up through the next resume.
            val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (askForNotifications) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val settings by app.store.settings.collectAsState(initial = null)
            val current = settings ?: Settings()
            val dark = isDarkTheme(current.themeMode)
            // Status and navigation bar icons follow the app's theme, not the system's.
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            AppTheme(darkTheme = dark, dynamicColor = current.dynamicColor) {
                if (settings != null) ClauderRoot(app, current, resumes.intValue, launch.value, onLaunchHandled = { launch.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchOf(intent)?.let { launch.value = it }
    }

    private fun launchOf(intent: Intent?): AppLaunch? =
        AppLaunch.parse(intent?.action, intent?.getStringExtra(AppLaunch.EXTRA_PROJECT))
            ?.also { AppShortcuts.reportUsed(this, it) }

    /** Whether notifications were allowed when the app was last in front. */
    private var couldNotify = false

    override fun onResume() {
        super.onResume()
        resumes.intValue++
        // Allowed in Android's settings meanwhile: what waits shows at once, not only after its next change.
        val can = TaskNotifier.canNotify(this)
        if (can && !couldNotify) (application as ClauderApp).run { scope.launch { redrawNotifications() } }
        couldNotify = can
    }
}
