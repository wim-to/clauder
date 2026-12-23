package to.wim.clauder.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import to.wim.clauder.ClauderApp
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiRefresh
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.RemoteThreads
import to.wim.clauder.settings.Settings
import to.wim.clauder.settings.StartTab
import to.wim.clauder.shortcuts.AppLaunch
import to.wim.clauder.tasks.Summary
import to.wim.clauder.ui.claudeai.ClaudeAiLoginScreen
import to.wim.clauder.ui.projects.ProjectScreen
import to.wim.clauder.ui.projects.ProjectsScreen
import to.wim.clauder.ui.settings.SettingsScreen
import to.wim.clauder.ui.tasks.TasksScreen
import to.wim.clauder.ui.tasks.ThreadScreen
import to.wim.clauder.ui.theme.rememberReducedMotion

/** The two top-level destinations in the navigation bar; the app opens on the one picked in Settings. */
internal enum class Tab(@StringRes val label: Int, @DrawableRes val selected: Int, @DrawableRes val unselected: Int) {
    Projects(R.string.nav_projects, R.drawable.ic_folder, R.drawable.ic_folder_outlined),
    Sessions(R.string.nav_sessions, R.drawable.ic_sessions, R.drawable.ic_sessions_outlined),
    ;

    companion object {
        fun of(start: StartTab): Tab = when (start) {
            StartTab.Projects -> Projects
            StartTab.Sessions -> Sessions
        }
    }
}

/**
 * Projects and Sessions in a navigation bar at the bottom; the app opens on the tab picked
 * in Settings, and Back on another tab goes there. Settings (from any top app bar), a thread's
 * details, a project's page and the claude.ai sign-in page are child pages without the bar; a
 * thread opened from a project's page goes back to it. Pages change
 * with Material's shared-axis X transition. [launch] is a screen a shortcut or widget button asked
 * for; [onLaunchHandled] clears it once it is open.
 */
@Composable
fun ClauderRoot(app: ClauderApp, settings: Settings, resumes: Int, launch: AppLaunch? = null, onLaunchHandled: () -> Unit = {}) {
    val startTab = Tab.of(settings.startTab)
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showClaudeAiLogin by rememberSaveable { mutableStateOf(false) }
    var openProject by rememberSaveable { mutableStateOf<String?>(null) }
    var openThread by rememberSaveable { mutableStateOf<String?>(null) }
    // A thread the details page asked to resolve: Sessions shows its Undo, then clears this.
    var resolveRequest by rememberSaveable { mutableStateOf<String?>(null) }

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
        openThread = null
        when (asked) {
            AppLaunch.Sessions -> {
                openProject = null
                tab = Tab.Sessions
            }
            is AppLaunch.Project -> {
                tab = Tab.Projects
                openProject = asked.projectId
            }
        }
        onLaunchHandled()
    }
    // How deep the shown page is, so the transition knows whether it goes forward or back. A thread
    // opened from a project's page sits on top of it.
    val depth = when {
        showClaudeAiLogin -> 2
        openThread != null && openProject != null -> 2
        showSettings || openProject != null || openThread != null -> 1
        else -> 0
    }
    BackHandler(enabled = depth >= 1 && !showClaudeAiLogin) {
        if (openThread != null) {
            openThread = null
        } else {
            showSettings = false
            openProject = null
        }
    }
    BackHandler(enabled = depth == 0 && tab != startTab) { tab = startTab }

    val page = when {
        showClaudeAiLogin -> "login"
        showSettings -> "settings"
        openThread != null -> "thread"
        openProject != null -> "project"
        else -> "tab"
    }
    // The page that slides out on Back still draws for a moment: it keeps the thread or project it showed.
    val leaving = remember { LeavingPage() }
    openThread?.let { leaving.thread = it }
    openProject?.let { leaving.project = it }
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
            "project" -> ProjectScreen(
                app,
                openProject ?: leaving.project,
                onBack = { openProject = null },
                onOpenThread = { openThread = it },
                onSignIn = { showClaudeAiLogin = true },
                firstReadDone = firstReadDone,
                resolveRequest = resolveRequest,
                onResolveHandled = { resolveRequest = null },
            )
            "thread" -> ThreadScreen(
                app,
                openThread ?: leaving.thread,
                firstReadDone = firstReadDone,
                onBack = { openThread = null },
                // Resolve goes back to the page the thread was opened from, which offers Undo.
                onResolve = {
                    resolveRequest = it
                    openThread = null
                    if (openProject == null) tab = Tab.Sessions
                },
            )
            else -> Tabs(
                tab = tab,
                onTab = { tab = it },
                app = app,
                firstReadDone = firstReadDone,
                onOpenSettings = { showSettings = true },
                onOpenProject = { openProject = it },
                onOpenThread = { openThread = it },
                onSignIn = { showClaudeAiLogin = true },
                resolveRequest = resolveRequest,
                onResolveHandled = { resolveRequest = null },
            )
        }
    }
}

@Composable
private fun Tabs(
    tab: Tab,
    onTab: (Tab) -> Unit,
    app: ClauderApp,
    firstReadDone: Boolean,
    onOpenSettings: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenThread: (String) -> Unit,
    onSignIn: () -> Unit,
    resolveRequest: String?,
    onResolveHandled: () -> Unit,
) {
    // Threads waiting on you, as a badge on Sessions (muted ones left out, as in the notification).
    val remote by ClaudeAiSync.snapshot.collectAsState()
    val muted by app.store.muted.collectAsState(emptySet())
    val waiting = remember(remote, muted) { Summary.waitingBadge(RemoteThreads.rows(remote), muted) }
    // The navigation bar handles the bottom inset, so the screens above it leave it out.
    val insets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.Sessions -> TasksScreen(
                    app,
                    firstReadDone,
                    onOpenSettings = onOpenSettings,
                    onOpenThread = onOpenThread,
                    onSignIn = onSignIn,
                    resolveRequest = resolveRequest,
                    onResolveHandled = onResolveHandled,
                    contentWindowInsets = insets,
                )
                Tab.Projects -> ProjectsScreen(
                    app,
                    firstReadDone,
                    onOpenProject = onOpenProject,
                    onOpenSettings = onOpenSettings,
                    onSignIn = onSignIn,
                    contentWindowInsets = insets,
                )
            }
        }
        TabBar(tab, waiting, onTab)
    }
}

/** The navigation bar; Sessions carries a badge with the threads waiting on you ([waiting], 0 hides it). */
@Composable
internal fun TabBar(tab: Tab, waiting: Int, onTab: (Tab) -> Unit) {
    NavigationBar {
        Tab.entries.forEach { item ->
            val selected = item == tab
            NavigationBarItem(
                selected = selected,
                onClick = { onTab(item) },
                icon = {
                    val badge = if (item == Tab.Sessions) waiting else 0
                    BadgedBox(
                        badge = {
                            if (badge > 0) {
                                val label = pluralStringResource(R.plurals.chip_waiting, badge, badge)
                                Badge(Modifier.semantics { contentDescription = label }) { Text(Summary.badgeText(badge)) }
                            }
                        },
                    ) {
                        Icon(painterResource(if (selected) item.selected else item.unselected), contentDescription = null)
                    }
                },
                label = { Text(stringResource(item.label)) },
            )
        }
    }
}

/** What the page that is sliding out showed, once the state that opened it is already cleared. */
private class LeavingPage {
    var thread = ""
    var project = ""
}
