package to.wim.clauder.ui.settings

import android.Manifest
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.clauder.BuildConfig
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.settings.Settings
import to.wim.clauder.settings.ThemeMode
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.ui.theme.readableWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    app: ClauderApp,
    settings: Settings,
    resumes: Int,
    onBack: () -> Unit,
    onConnectClaudeAi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.readableWidth().padding(bottom = 24.dp)) {
                ClaudeAiSection(app, resumes, onConnect = onConnectClaudeAi)
                NotificationSection(app, settings, resumes)
                AppearanceSection(app, settings)
                Text(
                    stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun NotificationSection(app: ClauderApp, settings: Settings, resumes: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checks by remember { mutableIntStateOf(0) }
    val granted = remember(resumes, checks) { TaskNotifier.canNotify(context) }
    val promoted = remember(resumes, checks) { canPromote(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        checks++
        if (!ok) context.startActivity(appNotificationSettings(context))
    }

    SettingsSection(stringResource(R.string.section_notifications)) {
        SettingsBlock {
            if (!granted) {
                Text(stringResource(R.string.notifications_off), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.notifications_off_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(appNotificationSettings(context))
                    }
                }) {
                    Text(stringResource(R.string.action_allow))
                }
            } else if (!promoted) {
                Text(stringResource(R.string.live_updates_off), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.live_updates_off_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { context.startActivity(promotionSettings(context)) }) {
                    Text(stringResource(R.string.action_open_settings))
                }
            } else {
                Text(stringResource(R.string.notifications_on), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (granted) {
            SwitchSetting(
                title = stringResource(R.string.summary_setting),
                summary = stringResource(R.string.summary_setting_summary).takeIf { settings.waitingAlerts },
                checked = settings.summaryNotification,
                onChange = { on -> scope.launch { app.store.setSummaryNotification(on) } },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingsBlock {
                    Text(stringResource(R.string.tile_setting), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.tile_setting_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { requestTile(context) }) { Text(stringResource(R.string.action_add_tile)) }
                }
            }
            SwitchSetting(
                title = stringResource(R.string.waiting_alert),
                summary = stringResource(R.string.waiting_alert_setting_summary),
                checked = settings.waitingAlerts,
                onChange = { on -> scope.launch { app.store.setWaitingAlerts(on) } },
            )
            if (settings.waitingAlerts) SettingsBlock {
                Text(
                    stringResource(R.string.waiting_alert_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { context.startActivity(TaskNotifier.waitingChannelSettings(context)) }) {
                    Text(stringResource(R.string.action_change_alert))
                }
            }
        }
    }
}

/** Asks the system to add the Clauder tile to Quick Settings (Android 13 and later). */
private fun requestTile(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    context.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
        android.content.ComponentName(context, to.wim.clauder.tile.ClauderTileService::class.java),
        context.getString(R.string.app_name),
        android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_stat_clauder),
        context.mainExecutor,
    ) { }
}

private fun canPromote(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA ||
        context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()

private fun appNotificationSettings(context: Context): Intent =
    Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)

private fun promotionSettings(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        Intent(AndroidSettings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        appNotificationSettings(context)
    }

/** Monospace text with a Copy button, for things to paste into the Claude app. */
@Composable
internal fun CopyBlock(text: String, maxLines: Int = 8) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                softWrap = false,
                maxLines = maxLines,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
            TextButton(
                onClick = { copy(context, text) },
                modifier = Modifier.align(Alignment.End).padding(end = 4.dp),
            ) {
                Icon(painterResource(R.drawable.ic_copy), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.action_copy))
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
}

@Composable
private fun AppearanceSection(app: ClauderApp, settings: Settings) {
    val scope = rememberCoroutineScope()
    SettingsSection(stringResource(R.string.section_appearance)) {
        SettingsBlock {
            Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
            val options = listOf(ThemeMode.System to R.string.theme_system, ThemeMode.Light to R.string.theme_light, ThemeMode.Dark to R.string.theme_dark)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { scope.launch { app.store.setTheme(mode) } },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    ) { Text(stringResource(label)) }
                }
            }
        }
        SwitchSetting(
            title = stringResource(R.string.dynamic_color),
            summary = stringResource(R.string.dynamic_color_summary),
            checked = settings.dynamicColor,
            onChange = { on -> scope.launch { app.store.setDynamicColor(on) } },
        )
    }
}
