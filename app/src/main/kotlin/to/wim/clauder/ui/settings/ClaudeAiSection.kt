package to.wim.clauder.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiClient
import to.wim.clauder.claudeai.Probe
import to.wim.clauder.ui.theme.ExpandableSetting
import to.wim.clauder.ui.theme.LoadingShape
import to.wim.clauder.ui.theme.SettingItem
import to.wim.clauder.ui.theme.SettingsBlock
import to.wim.clauder.ui.theme.SettingsHelp
import to.wim.clauder.ui.theme.SettingsSection
import to.wim.clauder.ui.theme.SwitchSetting
import to.wim.clauder.ui.theme.TileItem

/** Sign in to claude.ai, let Clauder run in the background, test the connection, and sign out. */
@Composable
fun ClaudeAiSection(app: ClauderApp, resumes: Int, onConnect: () -> Unit) {
    val scope = rememberCoroutineScope()
    // Null until the saved sign-in has been read, so the Sign in button doesn't flash by.
    val connected by app.claudeAiLogin.isConnected.collectAsState<Boolean, Boolean?>(initial = null)
    val needsSignIn by app.claudeAiLogin.needsSignIn.collectAsState(initial = false)
    val startWithPhone by remember { app.store.settings.map { it.startWithPhone } }.collectAsState(initial = false)
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }

    SettingsSection(stringResource(R.string.section_claude_ai)) {
        if (connected == null) return@SettingsSection
        if (connected == true && needsSignIn) {
            // claude.ai no longer accepts the sign-in: say so, and offer to sign in again.
            SettingsBlock {
                Text(
                    stringResource(R.string.sign_in_again_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    stringResource(R.string.sign_in_again_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onConnect, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in_again)) }
            }
            SettingItem(
                title = stringResource(R.string.action_sign_out),
                summary = null,
                onClick = { confirmSignOut = true },
            )
        } else if (connected == true) {
            TileItem(
                title = stringResource(R.string.claude_ai_connected),
                summary = null,
                leading = {
                    Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
            )
            BatteryRow(resumes)
            SwitchSetting(
                title = stringResource(R.string.start_with_phone),
                summary = stringResource(R.string.start_with_phone_summary),
                checked = startWithPhone,
                onCheckedChange = { on -> scope.launch { app.store.setStartWithPhone(on) } },
            )
            DiagnosticsSetting(app)
            SettingItem(
                title = stringResource(R.string.action_sign_out),
                summary = null,
                onClick = { confirmSignOut = true },
            )
        } else {
            SettingsBlock {
                Text(
                    stringResource(R.string.claude_ai_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.claude_ai_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onConnect, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in)) }
            }
        }
    }
    if (connected == true && !needsSignIn) SettingsHelp(stringResource(R.string.claude_ai_sync_note))
    if (confirmSignOut) {
        SignOutDialog(
            onConfirm = {
                confirmSignOut = false
                app.scope.launch {
                    try {
                        app.signOutClaudeAi()
                    } catch (e: IOException) {
                        // Still signed in: that must not look like it worked.
                        withContext(Dispatchers.Main) { Toast.makeText(app, R.string.storage_full, Toast.LENGTH_LONG).show() }
                    }
                }
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

/** Signing out drops the sign-in and what was read with it, so it asks first. */
@Composable
private fun SignOutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    // The primary colour is too light for text this small on a dialog.
    val colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sign_out_title)) },
        text = { Text(stringResource(R.string.sign_out_body)) },
        confirmButton = { TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes(), colors = colors) { Text(stringResource(R.string.action_sign_out)) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes(), colors = colors) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A report of what claude.ai's private endpoints return, to paste into a Claude thread when the
 * connection breaks. Folded away: most people never need it. */
@Composable
private fun DiagnosticsSetting(app: ClauderApp) {
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var unreadable by remember { mutableStateOf(false) }
    ExpandableSetting(
        key = "diagnostics",
        title = stringResource(R.string.diagnostics_title),
    ) {
        OutlinedButton(
            onClick = {
                scope.launch {
                    testing = true
                    report = null
                    val signIn = app.claudeAiLogin.signIn()
                    unreadable = signIn == null
                    if (signIn != null) report = Probe.run(ClaudeAiClient(signIn.sessionKey), signIn.organization)
                    testing = false
                }
            },
            enabled = !testing,
            shapes = ButtonDefaults.shapes(),
            colors = onTileButtonColors(),
        ) {
            if (testing) {
                LoadingShape(Modifier.size(24.dp))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            }
            Text(stringResource(R.string.action_test_claude_ai))
        }
        if (testing) Hint(stringResource(R.string.claude_ai_testing))
        if (unreadable) Hint(stringResource(R.string.claude_ai_unreadable), isError = true)
        report?.let {
            Hint(stringResource(R.string.claude_ai_report_help))
            CopyBlock(it, maxLines = 20)
        }
    }
}

@Composable
private fun Hint(text: String, isError: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
