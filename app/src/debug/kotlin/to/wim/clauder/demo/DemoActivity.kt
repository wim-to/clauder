package to.wim.clauder.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.Decision
import to.wim.clauder.tasks.DecisionOption
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.OutputLink
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.TaskStatus
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.ui.tasks.ListActions
import to.wim.clauder.ui.tasks.ListStatus
import to.wim.clauder.ui.tasks.TaskListContent
import to.wim.clauder.ui.theme.AppTheme
import java.time.Instant

/**
 * The real list with made-up threads, so the emulator tests can check off, unfold and filter
 * without a claude.ai account. Nothing here reaches claude.ai. Debug builds only.
 */
class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A new start is a new list; turning the phone keeps what was checked off.
        if (savedInstanceState == null) {
            lists = Demo.threads(System.currentTimeMillis())
            muted = emptySet()
        }
        setContent {
            AppTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
                var filter by rememberSaveable { mutableStateOf<String?>(null) }
                var view by rememberSaveable { mutableStateOf(OpenList.View.Threads) }
                BackHandler(enabled = filter != null) { filter = null }
                BackHandler(enabled = view != OpenList.View.Threads) { view = OpenList.View.Threads }
                TaskListContent(
                    lists = lists,
                    projects = Demo.projects,
                    muted = muted,
                    status = ListStatus(),
                    newIssueButton = true,
                    filter = filter,
                    onFilter = { filter = it },
                    view = view,
                    onView = { view = it },
                    actions = ListActions(
                        outlives = scope,
                        resolve = { set(it, ThreadStatus.Resolved) },
                        reopen = { set(it, ThreadStatus.Idle) },
                        markRead = {},
                        mute = { key, mute -> muted = if (mute) muted + key else muted - key },
                        refresh = {},
                        openSettings = {},
                        signIn = {},
                    ),
                )
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        var lists by mutableStateOf(emptyList<TaskList>())
        var muted by mutableStateOf(emptySet<String>())

        fun set(key: String, status: ThreadStatus): Boolean {
            lists = lists.map { if (it.key == key) it.copy(state = status.state, status = status) else it }
            return true
        }
    }
}

private object Demo {
    private const val APP = "chan_app"
    private const val GARDEN = "chan_garden"
    private const val HOME = "chan_home"

    val projects = listOf(
        project(APP, "Weather app", "2026-12-28T12:00:00Z", "code", "orange"),
        project(GARDEN, "Garden", "2026-12-28T11:00:00Z", "sun", "green"),
        project(HOME, "House", "2026-12-28T10:00:00Z", "home", "blue"),
    )

    private fun project(id: String, name: String, at: String, icon: String, color: String) =
        ProjectOverview.Project(id, name, waiting = 0, working = 0, open = 0, unread = false, lastActivityAt = at, look = ProjectLook.of(icon, color))

    fun threads(now: Long): List<TaskList> {
        fun thread(title: String, project: String, status: ThreadStatus, minutes: Long) = TaskList(
            key = "claudeai:$title", title = title, url = null, state = status.state, seq = 0,
            updatedAt = Instant.ofEpochMilli(now - minutes * 60_000).toString(), tasks = emptyList(), status = status,
            project = projects.first { it.id == project }.name, projectId = project,
        )
        fun steps(done: Int, vararg names: String) = names.mapIndexed { i, name ->
            TaskItem("$i", name, if (i < done) TaskStatus.Completed else if (i == done) TaskStatus.InProgress else TaskStatus.Pending)
        }
        return listOf(
            thread("Pick a map provider", APP, ThreadStatus.NeedsYou, 3).copy(
                need = "Which map should the forecast screen use?",
                decision = Decision(
                    "Which map should the forecast screen use?",
                    listOf(
                        DecisionOption("The open map", "Free, and it needs no account."),
                        DecisionOption("The paid map", "Looks sharper, and asks for a card."),
                    ),
                    recommended = 0,
                ),
            ),
            thread("Order the seeds", GARDEN, ThreadStatus.NeedsYou, 12).copy(need = "Can I send the order for twelve kinds of vegetables, or do you want to see the list first?"),
            thread("Tablet layout", APP, ThreadStatus.ReadyForReview, 40).copy(
                summary = "The new layout is ready in a pull request.",
                pr = PullRequest(12, "https://github.com/example/weather/pull/12", PrState.Open, CiState.Passed),
                outputs = listOf(OutputLink("https://claude.ai/artifact/demo", "Screenshots")),
            ),
            thread("Weekly menu", HOME, ThreadStatus.Failed, 70).copy(summary = "Stopped by a limit."),
            thread("Proofread the texts", APP, ThreadStatus.Idle, 1500).copy(summary = "The French and German texts are proofread."),
            thread("Watering schedule", GARDEN, ThreadStatus.Idle, 3000).copy(summary = "Three double entries are merged."),
            thread("Faster start", APP, ThreadStatus.Working, 1).copy(steps = steps(2, "Measure", "Find the slow part", "Write tests", "Fix", "Check")),
            thread("Compost guide", GARDEN, ThreadStatus.Resolved, 5000),
        )
    }
}
