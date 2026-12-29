package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.Review
import to.wim.clauder.tasks.TaskList

/** A GitHub pull request by repository and number, such as wimvdon/clauder#63. */
data class PrRef(val owner: String, val repo: String, val number: Int) {
    val key: String get() = "$owner/$repo#$number"
    val url: String get() = "https://github.com/$owner/$repo/pull/$number"

    companion object {
        private val KEY = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)#(\\d+)$")

        fun fromKey(key: String): PrRef? = KEY.find(key)?.destructured?.let { (o, r, n) -> n.toIntOrNull()?.let { PrRef(o, r, it) } }
    }
}

/**
 * Finds the pull requests a thread works on, and reads how they are doing, from claude.ai: its
 * GitHub lookup of one pull request (`v1/code/github/pull-request`, what the Claude app shows on PR
 * cards) and a project's pull request list (`v1/code/channels/{id}/pull_requests`). Both answers
 * are undocumented; the parsers take the usual GitHub field names and leave out what they can't read.
 */
object PullRequests {
    const val SUBSCRIBE_TOOL = "mcp__claude-code-remote__subscribe_pr_activity"
    private val URL = Regex("https://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/pull/(\\d+)")

    /** The pull request a subscribe_pr_activity call watches (owner, repo, pullNumber). */
    fun fromSubscribe(input: JSONObject): PrRef? {
        val owner = input.optString("owner").takeIf { it.isNotBlank() } ?: return null
        val repo = input.optString("repo").takeIf { it.isNotBlank() } ?: return null
        val number = input.optInt("pullNumber", input.optInt("pull_number", 0)).takeIf { it > 0 } ?: return null
        return PrRef(owner, repo, number)
    }

    /** Every pull request link in [text], in order. */
    fun inText(text: String): List<PrRef> = URL.findAll(text).mapNotNull { m ->
        val (owner, repo, number) = m.destructured
        number.toIntOrNull()?.let { PrRef(owner, repo, it) }
    }.toList()

    /** Every pull request named anywhere in a JSON value (links in its strings), a few levels deep. */
    fun inJson(value: Any?, depth: Int = 0): List<PrRef> {
        if (depth > 6) return emptyList()
        return when (value) {
            is JSONObject -> value.keys().asSequence().toList().flatMap { inJson(value.opt(it), depth + 1) }
            is JSONArray -> (0 until value.length()).flatMap { inJson(value.opt(it), depth + 1) }
            is String -> inText(value)
            else -> emptyList()
        }.distinct()
    }

    /** The pull request in a lookup answer, unwrapped from a `pull_request` or `data` object. */
    fun status(body: String, ref: PrRef): PullRequest? = try {
        val root = JSONObject(body)
        val o = root.optJSONObject("pull_request") ?: root.optJSONObject("pullRequest") ?: root.optJSONObject("data") ?: root
        status(o, ref)
    } catch (e: JSONException) {
        null
    }

    /**
     * What one pull request object says: open, merged or closed, how its checks are doing and the
     * review decision. Null when it names no state at all.
     */
    fun status(o: JSONObject, ref: PrRef): PullRequest? {
        val raw = o.text("state")?.lowercase()
        val merged = o.optBoolean("merged", false) || o.text("merged_at") != null || o.text("mergedAt") != null || raw == "merged"
        val state = when {
            merged -> PrState.Merged
            raw == "closed" -> PrState.Closed
            raw == "open" -> PrState.Open
            else -> return null
        }
        return PullRequest(ref.number, ref.url, state, ci(o), review(o), autoMerge(o), queued(o))
    }

    private val CI_KEYS = listOf(
        "ci_status", "ciStatus", "checks_status", "checksStatus", "check_status", "checkStatus", "checks_state",
        "status_check_rollup", "statusCheckRollup", "combined_status", "combinedStatus", "ci_rollup_state", "ci",
    )
    private val RUN_LISTS = listOf("checks", "check_runs", "checkRuns", "statuses", "status_checks")

    /** The checks' overall state: a summary field, else the list of check runs. */
    fun ci(o: JSONObject): CiState? {
        CI_KEYS.forEach { key ->
            when (val v = o.opt(key)) {
                is String -> ciWord(v)?.let { return it }
                is JSONObject -> (v.text("state") ?: v.text("status") ?: v.text("conclusion"))?.let { ciWord(it) }?.let { return it }
                    ?: ciOfRuns(v.optJSONArray("contexts") ?: v.optJSONArray("check_runs") ?: v.optJSONArray("nodes"))?.let { return it }
                is JSONArray -> ciOfRuns(v)?.let { return it }
            }
        }
        return RUN_LISTS.firstNotNullOfOrNull { ciOfRuns(o.optJSONArray(it)) }
    }

    /** Failed when any run failed, running while any isn't done, passed when all passed. */
    private fun ciOfRuns(runs: JSONArray?): CiState? {
        if (runs == null || runs.length() == 0) return null
        val states = (0 until runs.length()).mapNotNull { runs.optJSONObject(it) }.map { run ->
            val conclusion = run.text("conclusion")
            val status = run.text("status") ?: run.text("state")
            conclusion?.let { ciWord(it) } ?: status?.let { ciWord(it) } ?: CiState.Running
        }
        return when {
            states.isEmpty() -> null
            CiState.Failed in states -> CiState.Failed
            CiState.Running in states -> CiState.Running
            else -> CiState.Passed
        }
    }

    private fun ciWord(word: String): CiState? = when (word.lowercase()) {
        "success", "passed", "pass", "successful", "neutral", "skipped" -> CiState.Passed
        "failure", "failed", "fail", "error", "errored", "cancelled", "canceled", "timed_out", "action_required", "startup_failure" -> CiState.Failed
        "pending", "queued", "in_progress", "running", "expected", "waiting", "requested" -> CiState.Running
        else -> null
    }

    /** Whether auto-merge is on: GitHub names an object that is null while it is off. */
    private fun autoMerge(o: JSONObject): Boolean =
        listOf("auto_merge", "autoMerge", "auto_merge_request", "autoMergeRequest", "auto_merge_enabled", "autoMergeEnabled").any { set(o, it) }

    /** Whether the pull request waits in GitHub's merge queue. */
    private fun queued(o: JSONObject): Boolean =
        listOf("merge_queue_entry", "mergeQueueEntry", "is_in_merge_queue", "isInMergeQueue", "in_merge_queue").any { set(o, it) }

    private fun set(o: JSONObject, key: String): Boolean = o.opt(key).let { it is JSONObject || it == true }

    private fun review(o: JSONObject): Review? = when ((o.text("review_decision") ?: o.text("reviewDecision"))?.lowercase()) {
        "approved" -> Review.Approved
        "changes_requested" -> Review.ChangesRequested
        else -> null
    }

    /**
     * One entry of a project's pull request list: the ids of the threads and sessions it names
     * (cmsg_…, cse_…, session_…) and the pull request with what the entry says about it.
     */
    data class Listed(val ids: Set<String>, val ref: PrRef, val pr: PullRequest?)

    /** A project's pull request list, whether it comes as `data`, `pull_requests` or a bare array. */
    fun listed(body: String): List<Listed> = try {
        val trimmed = body.trimStart()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val o = JSONObject(body)
            o.optJSONArray("data") ?: o.optJSONArray("pull_requests") ?: o.optJSONArray("items") ?: JSONArray()
        }
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { item ->
            val ref = refOf(item) ?: return@mapNotNull null
            val inner = item.optJSONObject("pull_request") ?: item
            Listed(idsIn(item), ref, status(inner, ref) ?: status(item, ref))
        }
    } catch (e: JSONException) {
        emptyList()
    }

    /** The pull request an entry is about: its link, else its repository and number fields. */
    private fun refOf(item: JSONObject): PrRef? {
        inJson(item).firstOrNull()?.let { return it }
        val inner = item.optJSONObject("pull_request") ?: item
        val number = listOf("number", "pr_number", "pull_number", "pullNumber").firstNotNullOfOrNull { k -> inner.optInt(k, 0).takeIf { it > 0 } }
            ?: return null
        val full = inner.text("repo")?.takeIf { '/' in it } ?: inner.text("repository")?.takeIf { '/' in it }
            ?: inner.text("full_name")
        if (full != null && '/' in full) return PrRef(full.substringBefore('/'), full.substringAfter('/'), number)
        val owner = inner.text("owner") ?: return null
        val repo = inner.text("repo") ?: return null
        return PrRef(owner, repo, number)
    }

    private val ID_PREFIXES = listOf("cmsg_", "cse_", "session_")

    private fun idsIn(value: Any?, depth: Int = 0): Set<String> = when {
        depth > 4 -> emptySet()
        value is JSONObject -> value.keys().asSequence().toList().flatMap { idsIn(value.opt(it), depth + 1) }.toSet()
        value is JSONArray -> (0 until value.length()).flatMap { idsIn(value.opt(it), depth + 1) }.toSet()
        value is String && ID_PREFIXES.any { value.startsWith(it) } -> setOf(value)
        else -> emptySet()
    }

    /** Pull requests whose CI just failed or that were just merged, for an alert. */
    data class Alert(val pr: PullRequest, val kind: Kind) {
        enum class Kind { CiFailed, Merged }
    }

    /**
     * What changed between two reads of the same pull requests worth an alert: CI that failed since
     * the last read, or a merge. A pull request read for the first time never alerts.
     */
    fun alerts(before: Map<String, PullRequest>, after: Map<String, PullRequest>): List<Alert> = after.mapNotNull { (key, now) ->
        val was = before[key] ?: return@mapNotNull null
        when {
            now.state == PrState.Merged && was.state != PrState.Merged -> Alert(now, Alert.Kind.Merged)
            now.state == PrState.Open && now.ci == CiState.Failed && was.ci != CiState.Failed -> Alert(now, Alert.Kind.CiFailed)
            else -> null
        }
    }

    /** The links of pull requests whose CI failed at the last read and no longer does (a fix
     * runs or passed): their alert is out of date. */
    fun recovered(before: Map<String, PullRequest>, after: Map<String, PullRequest>): List<String> =
        after.filter { (key, now) -> before[key]?.ci == CiState.Failed && now.ci != CiState.Failed }.map { it.value.url }

    /** The row of the thread that works on [alert]'s pull request, idle ones included. */
    fun threadFor(alert: Alert, rows: List<TaskList>): TaskList? = rows.firstOrNull { it.pr?.url == alert.pr.url }

    /** Where a tap on [alert] goes: the thread that works on it, else the pull request on GitHub. */
    fun openUrl(alert: Alert, thread: TaskList?): String =
        thread?.url?.takeIf { it.startsWith("https://claude.ai/") } ?: alert.pr.url

    fun toJson(pr: PullRequest): JSONObject = JSONObject()
        .put("number", pr.number)
        .put("url", pr.url)
        .put("state", pr.state.name)
        .put("ci", pr.ci?.name ?: JSONObject.NULL)
        .put("review", pr.review?.name ?: JSONObject.NULL)
        .put("autoMerge", pr.autoMerge)
        .put("queued", pr.queued)

    fun fromJson(o: JSONObject): PullRequest? {
        val url = o.text("url")?.takeIf { it.startsWith("https://github.com/") } ?: return null
        val state = PrState.entries.firstOrNull { it.name == o.optString("state") } ?: return null
        return PullRequest(
            o.optInt("number"), url, state,
            CiState.entries.firstOrNull { it.name == o.optString("ci") },
            Review.entries.firstOrNull { it.name == o.optString("review") },
            autoMerge = o.optBoolean("autoMerge"),
            queued = o.optBoolean("queued"),
        )
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
