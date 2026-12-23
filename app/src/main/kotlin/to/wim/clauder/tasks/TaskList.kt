package to.wim.clauder.tasks


enum class TaskStatus { Pending, InProgress, Completed }

/** Running: Claude is working (or a step is still in progress). Idle: nothing is in progress. Waiting: Claude
 * asked you something (a decision or a permission). Done: every task is completed. Ended: the
 * session closed. */
enum class SessionState { Running, Idle, Waiting, Done, Ended }

data class TaskItem(val id: String, val subject: String, val status: TaskStatus)

enum class PrState { Open, Merged, Closed }

enum class CiState { Running, Passed, Failed }

enum class Review { Approved, ChangesRequested }

/** The pull request a session works on, how its CI is doing (null: not known yet) and the latest
 * review that approved it or asked for changes (from GitHub webhooks; null: none). */
data class PullRequest(val number: Int, val url: String, val state: PrState, val ci: CiState?, val review: Review? = null)

/** A page or file link a thread delivered (claude.ai's thread outputs) that the phone can open. */
data class OutputLink(val url: String, val title: String?) {
    /** See [externalHost]. */
    val externalHost: String? get() = externalHost(url)
}

/**
 * The site behind [url] when it is not claude.ai itself, to show beside a link's title: the title
 * is text Claude or someone in the project wrote, so it can name one site and lead to another.
 * Null only for claude.ai's own pages and for what is not a web address.
 */
fun externalHost(url: String?): String? {
    val text = url?.trim() ?: return null
    val parsed = try {
        java.net.URI(text).host
    } catch (e: java.net.URISyntaxException) {
        null
    }
    // An address Java can't take apart (an underscore, a look-alike letter, a backslash) still
    // opens in a browser, so it shows what stands where the site's name belongs, never nothing.
    val host = parsed ?: Regex("^https?://([^/?#]*)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.let {
        try {
            java.net.IDN.toASCII(it)
        } catch (e: IllegalArgumentException) {
            it
        }
    }
    return host?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() && it != "claude.ai" }
}

/** A decision card Claude posted: its [question], its [options] and the one Claude recommends
 * ([recommended], an index into [options]). */
data class Decision(val question: String, val options: List<DecisionOption>, val recommended: Int? = null)

/** One answer on a decision card, and what happens if the person picks it. */
data class DecisionOption(val label: String, val consequence: String?)

/** A workflow run the session started itself, such as a release, and how it is doing (from
 * GitHub webhooks). */
data class WorkflowRun(val name: String, val url: String, val state: CiState)

/** One Claude session, as read from claude.ai. A project thread has steps (its progress
 * checklist, the plan the user follows); Claude Code also keeps tasks (its own work list). */
data class TaskList(
    val key: String,
    val title: String,
    val url: String?,
    val state: SessionState,
    val seq: Long,
    val updatedAt: String,
    val tasks: List<TaskItem>,
    val steps: List<TaskItem> = emptyList(),
    /** The claude.ai project of a project thread, and the repository folder Claude works in. */
    val project: String? = null,
    val projectId: String? = null,
    val repo: String? = null,
    /** While waiting: what Claude asks, such as a decision's question or the permission it needs. */
    val need: String? = null,
    /** A one-line summary of Claude's last turn, until the next prompt. */
    val summary: String? = null,
    val pr: PullRequest? = null,
    val run: WorkflowRun? = null,
    /** A page Claude's last reply attached that the phone can open, such as a mockup. */
    val link: String? = null,
    val linkTitle: String? = null,
    /** Every other page the thread delivered so far (claude.ai's thread outputs), newest first. */
    val outputs: List<OutputLink> = emptyList(),
    /** When a reminder Claude set brings it back (ISO time), if that is still ahead. */
    val wakeAt: String? = null,
    /** Background helpers (subagents, shells) still running when Claude's turn ended. */
    val helpers: Int = 0,
    /** Tokens used so far, and what they would cost on the Claude API in US dollars. */
    val tokens: Long = 0,
    val cost: Double = 0.0,
    /** The tool Claude runs now, until its turn ends. */
    val doing: Doing? = null,
    /** What Claude changed since the person last wrote, until the person writes again. */
    val work: WorkReceipt? = null,
    /** While waiting: the API error that stopped the turn, such as "rate_limit", or "usage_limit"
     * when Claude Code stopped waiting for a usage limit. */
    val error: String? = null,
    /** The model the session runs, such as "claude-opus-5-5", and the effort level and
     * permission mode the hooks last reported. */
    val model: String? = null,
    val effort: String? = null,
    val mode: String? = null,
    /** claude.ai's `has_unread`: something in this thread the person hasn't seen yet. */
    val unread: Boolean = false,
    /** claude.ai's own status for it (see [ThreadStatus]); null when only [state] is known. */
    val status: ThreadStatus? = null,
    /** The open decision card Claude asks the person to answer, with its options. */
    val decision: Decision? = null,
    /** The project's icon and colour as claude.ai names them (see [ProjectLook]). */
    val projectIcon: String? = null,
    val projectColor: String? = null,
) {
    /** The status every label, section and notification shows: claude.ai's own, else the one
     * [state] stands for. A status that no longer fits [state] (after a copy that changed only the
     * state) gives way to it. */
    val apiStatus: ThreadStatus get() = status?.takeIf { it.state == state } ?: ThreadStatus.of(state)

    /** The turn stopped on an error, and nothing goes on until the person writes. */
    val stoppedByError: Boolean get() = state == SessionState.Waiting && error != null

    /** What sessions are grouped by: the project's name, else the repository's. */
    val group: String? get() = project ?: repo

    val hasSteps: Boolean get() = steps.isNotEmpty()

    /** A thread only claude.ai's own thread list knows (no hooks): it has no steps or tasks. */
    val fromClaudeAi: Boolean get() = key.startsWith(CLAUDE_AI_KEY_PREFIX)

    /** What progress is counted on: the steps when there are any, else the tasks. */
    val items: List<TaskItem> get() = if (hasSteps) steps else tasks

    val doneCount: Int get() = items.count { it.status == TaskStatus.Completed }
    val current: TaskItem? get() = items.firstOrNull { it.status == TaskStatus.InProgress }
    val next: TaskItem?
        get() {
            val currentIndex = items.indexOfFirst { it.status == TaskStatus.InProgress }
            return items.withIndex().firstOrNull { (i, t) -> i > currentIndex && t.status == TaskStatus.Pending }?.value
        }
    val isFinished: Boolean get() = state == SessionState.Done || state == SessionState.Ended

    /** The session closed before its last step or task was done. */
    val endedEarly: Boolean get() = state == SessionState.Ended && doneCount < items.size

    /** When the session last did something, if [updatedAt] can be read. */
    fun updatedMillis(): Long? = parseMillis(updatedAt)

    /** When the reminder fires, if it is still ahead at [nowMillis]. */
    fun wakeAtMillis(nowMillis: Long): Long? = wakeAt?.let(::parseMillis)?.takeIf { it > nowMillis }

    companion object {
        /** Keys of threads that only claude.ai knows, so they can't clash with session keys. */
        const val CLAUDE_AI_KEY_PREFIX = "claudeai:"

        private fun parseMillis(text: String): Long? = try {
            java.time.Instant.parse(text).toEpochMilli()
        } catch (e: java.time.format.DateTimeParseException) {
            null
        }
    }
}
