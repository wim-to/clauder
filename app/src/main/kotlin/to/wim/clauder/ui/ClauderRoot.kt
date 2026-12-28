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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import to.wim.clauder.ClauderApp
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.settings.Settings
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.ui.claudeai.ClaudeAiLoginScreen
import to.wim.clauder.ui.projects.ProjectResultsScreen
import to.wim.clauder.ui.settings.SettingsScreen
import to.wim.clauder.ui.tasks.TaskListScreen
import to.wim.clauder.ui.theme.rememberReducedMotion

/**
 * The app is one screen: the list of everything still open ([TaskListScreen]), with a filter per
 * project. Settings, a project's results and the claude.ai sign-in page are child pages; Back on a
 * filtered list shows everything again. Pages change with Material's shared-axis X transition.
 * [launch] is what a shortcut or widget button asked for; [onLaunchHandled] clears it once it is open.
 */
@Composable
fun ClauderRoot(app: ClauderApp, settings: Settings, resumes: Int, launch: AppLaunch? = null, onLaunchHandled: () -> Unit = {}) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var showResults by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showClaudeAiLogin by rememberSaveable { mutableStateOf(false) }

    // claude.ai is read when the app opens or comes back, whichever page shows, and again after
    // signing in, also over a sign-in that expired. Until that read has finished, pages without rows
    // show placeholders, not an error.
    var firstReadDone by rememberSaveable { mutableStateOf(false) }
    var readFor by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(resumes) {
        app.claudeAiLogin.signInNumber.distinctUntilChanged().collectLatest { signIn ->
            if (signIn != readFor) firstReadDone = false
            readFor = signIn
            if (signIn == null) return@collectLatest
            ClaudeAiRefresh.run(app, now = false)
            firstReadDone = true
        }
    }

    LaunchedEffect(launch) {
        val asked = launch ?: return@LaunchedEffect
        showSettings = false
        showResults = false
        filter = when (asked) {
            AppLaunch.Sessions -> null
            is AppLaunch.Project -> asked.projectId
        }
        onLaunchHandled()
    }
    // How deep the shown page is, so the transition knows whether it goes forward or back.
    val depth = when {
        showClaudeAiLogin -> 2
        showSettings || showResults -> 1
        else -> 0
    }
    BackHandler(enabled = depth == 1) {
        showSettings = false
        showResults = false
    }
    val page = when {
        showClaudeAiLogin -> "login"
        showSettings -> "settings"
        showResults -> "results"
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
            "results" -> ProjectResultsScreen(app, filter.orEmpty(), onBack = { showResults = false })
            // Keeps its place and what is unfolded while a child page shows.
            else -> pages.SaveableStateProvider("list") {
                // Before the list's own Back, which ends a selection first.
                BackHandler(enabled = depth == 0 && filter != null) { filter = null }
                TaskListScreen(
                    app,
                    firstReadDone = firstReadDone,
                    newIssueButton = settings.newIssueButton,
                    filter = filter,
                    onFilter = { filter = it },
                    onOpenSettings = { showSettings = true },
                    onOpenResults = { showResults = true },
                    onSignIn = { showClaudeAiLogin = true },
                )
            }
        }
    }
}
