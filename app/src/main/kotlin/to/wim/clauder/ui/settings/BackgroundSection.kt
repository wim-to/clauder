package to.wim.clauder.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.LiveFollow
import to.wim.clauder.ui.theme.SettingItem
import to.wim.clauder.ui.theme.SettingsHelp
import to.wim.clauder.ui.theme.SettingsSection
import to.wim.clauder.ui.theme.SwitchSetting

/** What Clauder does while it isn't open. Only while signed in: before that there is nothing to do. */
@Composable
fun BackgroundSection(app: ClauderApp, resumes: Int) {
    val connected by app.claudeAiLogin.isConnected.collectAsState(initial = false)
    val needsSignIn by app.claudeAiLogin.needsSignIn.collectAsState(initial = false)
    // Null until it has been read, so the switch doesn't slide by itself.
    val on by app.store.on.collectAsState<Boolean, Boolean?>(initial = null)
    val startWithPhone by remember { app.store.settings.map<_, Boolean?> { it.startWithPhone } }.collectAsState(initial = null)
    if (!LiveFollow.allowed(on = true, connected, needsSignIn)) return
    BackgroundSettings(
        on = on ?: return,
        // In the app's scope: turning on goes on reading when Settings closes.
        onChange = { app.scope.launch { app.setOn(it) } },
        startWithPhone = startWithPhone ?: return,
        onStartWithPhone = rememberCoroutineScope().let { scope -> { scope.launch { app.store.setStartWithPhone(it) } } },
        resumes = resumes,
    )
}

@Composable
internal fun BackgroundSettings(on: Boolean, onChange: (Boolean) -> Unit, startWithPhone: Boolean, onStartWithPhone: (Boolean) -> Unit, resumes: Int) {
    SettingsSection(stringResource(R.string.section_background)) {
        // The same switch as in the title bar and the Quick Settings tile.
        SwitchSetting(title = stringResource(R.string.main_switch), summary = null, checked = on, onCheckedChange = onChange)
        BatteryRow(resumes)
        SwitchSetting(
            title = stringResource(R.string.start_with_phone),
            summary = stringResource(R.string.start_with_phone_summary),
            checked = startWithPhone,
            onCheckedChange = onStartWithPhone,
        )
    }
    SettingsHelp(stringResource(R.string.claude_ai_sync_note) + "\n\n" + stringResource(R.string.off_note))
}

/**
 * Android lets Clauder start following live from the background only when battery optimisation is
 * off for it; otherwise only while the app is open. Shown until it is off, read again on [resumes].
 */
@Composable
private fun BatteryRow(resumes: Int) {
    val context = LocalContext.current
    val unrestricted = remember(resumes) {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }
    if (unrestricted) return
    SettingItem(
        title = stringResource(R.string.battery_title),
        summary = stringResource(R.string.battery_row_summary),
        trailing = { OpensElsewhereIcon() },
        onClick = {
            // Android's own "Let app always run in background?" popup.
            val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))
            try {
                context.startActivity(ask)
            } catch (_: ActivityNotFoundException) {
                // Some phones leave the popup out; their app page has the same Battery choice.
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
    )
}
