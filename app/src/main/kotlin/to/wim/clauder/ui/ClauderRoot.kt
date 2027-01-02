package to.wim.clauder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import to.wim.clauder.ClauderApp
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ReadReason
import to.wim.clauder.settings.Settings
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.ui.claudeai.ClaudeAiLoginScreen
import to.wim.clauder.ui.settings.SettingsScreen
import to.wim.clauder.ui.tasks.TaskListScreen
import to.wim.clauder.ui.theme.rememberReducedMotion

/** Differs every time Android starts the app. */
private val PROCESS = System.currentTimeMillis()

/**
 * The app is one screen: the list of everything still open ([TaskListScreen]), with a filter per
 * project. Settings and the claude.ai sign-in page are child pages; Back on a
 * filtered list shows everything again. Pages change with Material's shared-axis X transition.
 * [launch] is what a shortcut or widget button asked for; [onLaunchHandled] clears it once it is open.
 */
@Composable
fun ClauderRoot(app: ClauderApp, settings: Settings, resumes: Int, launch: AppLaunch? = null, onLaunchHandled: () -> Unit = {}) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showClaudeAiLogin by rememberSaveable { mutableStateOf(false) }

    // claude.ai is always read in full when the app opens or comes back, whichever page shows, and again after
    // signing in, also over a sign-in that expired. Until that read has finished, pages without rows
    // show placeholders, not an error.
    // Kept over a rotation, not over a restart of the app: then the saved list still has to load.
    var readIn by rememberSaveable { mutableStateOf(0L) }
    val firstReadDone = readIn == PROCESS
    var readFor by rememberSaveable { mutableStateOf<Int?>(null) }
    // How many of those reads run: one that is replaced may end after the next one started.
    var opening by remember { mutableIntStateOf(0) }
    // That read failed: the list says so once.
    var openingFailed by remember { mutableStateOf(false) }
    LaunchedEffect(resumes) {
        app.claudeAiLogin.signInNumber.distinctUntilChanged().collectLatest { signIn ->
            if (signIn != readFor) readIn = 0L
            readFor = signIn
            if (signIn == null) return@collectLatest
            opening++
            try {
                openingFailed = !ClaudeAiRefresh.run(app, ReadReason.Opened)
            } finally {
                opening--
            }
            readIn = PROCESS
        }
    }

    LaunchedEffect(launch) {
        val asked = launch ?: return@LaunchedEffect
        showSettings = false
        filter = when (asked) {
            AppLaunch.Sessions -> null
            is AppLaunch.Project -> asked.projectId
        }
        onLaunchHandled()
    }
    // How deep the shown page is, so the transition knows whether it goes forward or back.
    val depth = when {
        showClaudeAiLogin -> 2
        showSettings -> 1
        else -> 0
    }
    BackHandler(enabled = depth == 1) { showSettings = false }
    val page = when {
        showClaudeAiLogin -> "login"
        showSettings -> "settings"
        else -> "list"
    }
    val pages = rememberSaveableStateHolder()
    val reduced = rememberReducedMotion()
    val shift = with(LocalDensity.current) { 30.dp.roundToPx() }
    AnimatedContent(
        targetState = page to depth,
        transitionSpec = {
            if (reduced) {
                ContentTransform(fadeIn(tween(0)), fadeOut(tween(0)))
            } else {
                val forward = targetState.second >= initialState.second
                val sign = if (forward) 1 else -1
                (slideInHorizontally(tween(300)) { sign * shift } + fadeIn(tween(210, delayMillis = 90)))
                    .togetherWith(slideOutHorizontally(tween(300)) { -sign * shift } + fadeOut(tween(90)))
            }
        },
        label = "page",
    ) { (shown, _) ->
        when (shown) {
            "login" -> ClaudeAiLoginScreen(app, onDone = { showClaudeAiLogin = false })
            "settings" -> SettingsScreen(
                app,
                settings,
                resumes,
                onBack = { showSettings = false },
                onConnectClaudeAi = { showClaudeAiLogin = true },
            )
            // Keeps its place and what is unfolded while a child page shows.
            else -> pages.SaveableStateProvider("list") {
                // Before the list's own Back, which ends a selection first.
                BackHandler(enabled = depth == 0 && filter != null) { filter = null }
                TaskListScreen(
                    app,
                    firstReadDone = firstReadDone,
                    opening = opening > 0,
                    openingFailed = openingFailed,
                    onOpeningFailureTold = { openingFailed = false },
                    newIssueButton = settings.newIssueButton,
                    filter = filter,
                    onFilter = { filter = it },
                    onOpenSettings = { showSettings = true },
                    onSignIn = { showClaudeAiLogin = true },
                )
            }
        }
    }
}
