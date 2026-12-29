package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.ModelName

/** What one call to claude.ai returned: an HTTP code and body, or the error that stopped it. */
data class CallResult(val code: Int? = null, val body: String = "", val error: String? = null) {
    val ok: Boolean get() = code in 200..299

    /**
     * Answered with a JSON object, as every claude.ai list does. A 200 can also be a public
     * network's sign-in page or an answer cut off halfway: that says nothing, so what was read
     * before stays.
     */
    val readable: Boolean get() = ok && try {
        org.json.JSONObject(body)
        true
    } catch (e: org.json.JSONException) {
        false
    }

    /** [readable], with the list every thread, project and session answer has, even when it is empty. Another
     * object says nothing about what there is, so it must not clear what was read before. */
    val hasList: Boolean get() = readable && org.json.JSONObject(body).let { it.has("data") || it.has("sections") }

    /** claude.ai itself didn't answer: no network, too busy or broken, or Cloudflare's check in front of it. */
    val unanswered: Boolean
        get() = code == null || code >= 500 || code == 408 || code == 429 || (!ok && body.trimStart().startsWith("<")) ||
            (code == 403 && (!body.trimStart().startsWith("{") || "cloudflare" in body))

    companion object {
        /** The [error] of an answer too large to read. */
        const val TOO_LARGE = "TooLarge"
    }
}

/** The calls the probe makes. ClaudeAiClient does them over the network; tests use a fake. */
interface ClaudeAiCalls {
    /** Sent as X-Organization-Uuid with every call once known. */
    var organization: String?

    suspend fun get(path: String): CallResult

    /** Reads a server-sent event stream for at most [millis], then closes it. Body = the lines read. */
    suspend fun stream(path: String, millis: Long): CallResult

    /** Sends [json] with PATCH and returns the answer. */
    suspend fun patch(path: String, json: String): CallResult = CallResult(error = "unsupported")

    /** Sends [json] with POST and returns the answer. */
    suspend fun post(path: String, json: String): CallResult = CallResult(error = "unsupported")

    /**
     * Keeps the event stream at [path] open until it ends or the call is cancelled: [onOpen] once
     * it answers, then [onEvent] with each event's name (see [LiveStreams.eventName]).
     */
    suspend fun listen(path: String, onOpen: () -> Unit, onEvent: (String) -> Unit) {}
}

/**
 * Tries the endpoints Clauder would use and describes what came back, so a live test can confirm the
 * shapes found in the Claude app. The report holds only HTTP codes, field names, counts and status
 * values, plus claude.ai's own error text: no names, messages or the sign-in itself, so it is safe
 * to paste into a thread.
 */
object Probe {
    const val STREAM_MILLIS = 8_000L

    /**
     * Tries the organization claude.ai's sign-in page left ([savedOrganization]) first, then each one
     * in the account's list, and keeps the first one the projects call accepts.
     */
    suspend fun run(calls: ClaudeAiCalls, savedOrganization: String? = null): String {
        val lines = mutableListOf<String>()
        val orgs = calls.get(ClaudeAi.Paths.ORGANIZATIONS)
        lines += line("organizations", orgs) { body ->
            val caps = ClaudeAi.organizationCapabilities(body)
            "${caps.size} in list, capabilities=" + caps.joinToString(" ") +
                (savedOrganization?.let { ", sign-in org=#" + (ClaudeAi.organizations(body).indexOf(it) + 1) }.orEmpty())
        }
        val listed = if (orgs.ok) ClaudeAi.organizations(orgs.body) else emptyList()
        val candidates = (listOfNotNull(savedOrganization) + listed).distinct().ifEmpty { listOf<String?>(null) }
        var channels = CallResult()
        for ((i, org) in candidates.withIndex()) {
            calls.organization = org
            channels = calls.get(ClaudeAi.Paths.channels())
            lines += line("channels (org ${i + 1} of ${candidates.size})", channels) { describeChannels(it) }
            if (channels.ok) break
        }
        val channelId = if (channels.ok) firstChannelId(channels.body) else null
        var threadSessionId: String? = null
        if (channelId != null) {
            val threads = calls.get(ClaudeAi.Paths.threads(channelId, limit = 20))
            if (threads.ok) threadSessionId = firstBoundSessionId(threads.body)
            lines += line("threads", threads) { describeThreads(it) }
            lines += line("thread roots", calls.get(ClaudeAi.Paths.threadRoots(channelId))) { describeThreadRoots(it) }
            lines += line("project pull requests", calls.get(ClaudeAi.Paths.projectPullRequests(channelId))) { describePullRequests(it) }
            val threadId = if (threads.ok) firstThreadId(threads.body) else null
            if (threadId != null) {
                lines += line("thread outputs", calls.get(ClaudeAi.Paths.threadOutputs(channelId, threadId))) { describeOutputs(it) }
            }
            lines += line("project chat", calls.get(ClaudeAi.Paths.timeline(channelId, limit = 10))) { describeTimeline(it) }
            lines += line("channel stream", calls.stream(ClaudeAi.Paths.channelStream(channelId), STREAM_MILLIS)) { describeStream(it) }
        } else {
            lines += "threads: skipped (no project)"
        }
        lines += sessionLines(calls, threadSessionId)
        lines += line("pull request", calls.get(ClaudeAi.Paths.pullRequest(PROBE_OWNER, PROBE_REPO, PROBE_PR))) { body ->
            val pr = PullRequests.status(body, PrRef(PROBE_OWNER, PROBE_REPO, PROBE_PR))
            describeObject(body) + ", read: state=${pr?.state ?: "no"} ci=${pr?.ci ?: "no"} review=${pr?.review ?: "no"} landing=${pr?.landing ?: "no"}"
        }
        return lines.joinToString("\n")
    }

    /** A public pull request of Clauder's own repository, so the lookup has something real to find. */
    const val PROBE_OWNER = "wim-to"
    const val PROBE_REPO = "clauder"
    const val PROBE_PR = 63

    /**
     * The calls that could replace the hooks: the session list, one session, and its events. Uses a
     * session bound to a project thread, or else the first one the list gives.
     */
    private suspend fun sessionLines(calls: ClaudeAiCalls, threadSessionId: String?): List<String> {
        val lines = mutableListOf<String>()
        val list = calls.get(ClaudeAi.Paths.sessions())
        lines += line("sessions", list) { describeSessions(it) }
        val sessionId = threadSessionId ?: if (list.ok) firstSessionId(list.body) else null
        if (sessionId == null) {
            lines += "session events: skipped (no session)"
            return lines
        }
        lines += line("session", calls.get(ClaudeAi.Paths.session(sessionId))) { describeObject(it) }
        lines += line("session events", calls.get(ClaudeAi.Paths.sessionEvents(sessionId, limit = 50))) { describeEvents(it) }
        lines += line("session event stream", calls.stream(ClaudeAi.Paths.sessionEventStream(sessionId), STREAM_MILLIS)) { describeStream(it) }
        return lines
    }

    fun line(name: String, result: CallResult, describe: (String) -> String): String {
        val head = "$name: " + (result.code?.let { "HTTP $it" } ?: "error ${result.error}")
        if (!result.ok) return head + challengeNote(result) + errorType(result)
        val detail = try {
            describe(result.body)
        } catch (e: JSONException) {
            "not JSON (${result.body.length} chars)"
        }
        return "$head, $detail"
    }

    /** Cloudflare's bot check answers 403 with an HTML page that says "Just a moment". */
    private fun challengeNote(result: CallResult): String =
        if (result.body.contains("Just a moment") || result.body.contains("challenge-platform")) ", Cloudflare check" else ""

    /**
     * claude.ai's JSON errors have a type (not_found_error, say) and a short message that names what
     * it didn't accept. Both are claude.ai's own words, never the account's data.
     */
    private fun errorType(result: CallResult): String = try {
        val error = JSONObject(result.body).optJSONObject("error")
        val type = error?.optString("type")?.takeIf { it.isNotBlank() }?.let { ", $it" }.orEmpty()
        val message = error?.optString("message")?.takeIf { it.isNotBlank() }?.let { ": " + it.take(MAX_ERROR_CHARS) }.orEmpty()
        type + message
    } catch (e: JSONException) {
        ""
    }

    private const val MAX_ERROR_CHARS = 160

    /** The id of the first thread in the threads answer. */
    fun firstThreadId(body: String): String? = try {
        val sections = JSONObject(body).optJSONArray("sections") ?: JSONArray()
        (0 until sections.length()).asSequence()
            .mapNotNull { sections.optJSONObject(it)?.optJSONArray("data")?.optJSONObject(0)?.optString("id")?.takeIf { id -> id.isNotBlank() } }
            .firstOrNull()
    } catch (e: JSONException) {
        null
    }

    /** Item count and field names of a list answer (bare array, or wrapped in an object). */
    fun describeList(body: String): String {
        val trimmed = body.trimStart()
        if (trimmed.startsWith("[")) {
            val list = JSONArray(trimmed)
            return "items=${list.length()}" + (list.optJSONObject(0)?.let { ", item keys=${keysOf(it)}" }.orEmpty())
        }
        val o = JSONObject(body)
        val list = o.keys().asSequence().mapNotNull { o.optJSONArray(it)?.let { a -> it to a } }.firstOrNull()
        return "keys=${keysOf(o)}" + (list?.let { (k, a) -> ", $k=${a.length()}" + (a.optJSONObject(0)?.let { ", item keys=${keysOf(it)}" }.orEmpty()) }.orEmpty())
    }

    /** The list's shape and what Clauder reads from it: entries with a pull request, a thread or session, a state. */
    fun describePullRequests(body: String): String {
        val listed = PullRequests.listed(body)
        return describeList(body) + ", read: prs=${listed.size} with thread=${listed.count { it.ids.isNotEmpty() }} with state=${listed.count { it.pr != null }}" +
            listed.mapNotNull { it.pr?.ci }.toSortedSet().let { if (it.isEmpty()) "" else ", ci=$it" }
    }

    /** The outputs answer's shape and how many pull requests Clauder reads from it. */
    fun describeOutputs(body: String): String =
        describeList(body) + ", read: prs=${ThreadOutputs.pullRequests(body).size}"

    fun firstChannelId(body: String): String? = try {
        JSONObject(body).optJSONArray("data")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
    } catch (e: JSONException) {
        null
    }

    fun describeChannels(body: String): String {
        val o = JSONObject(body)
        val data = o.optJSONArray("data") ?: JSONArray()
        val first = data.optJSONObject(0)
        return "projects=${data.length()}, keys=${keysOf(o)}" + (first?.let { ", project keys=${keysOf(it)}" } ?: "")
    }

    /** How many thread roots the timeline gave, and the thread statuses and session buckets among them. */
    fun describeThreadRoots(body: String): String {
        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
        val roots = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
        val statuses = roots.mapNotNull { it.optString("thread_status").takeIf { s -> s.isNotBlank() } }.toSortedSet()
        val buckets = roots.flatMap { r ->
            val bound = r.optJSONArray("bound_sessions") ?: JSONArray()
            (0 until bound.length()).mapNotNull { bound.optJSONObject(it)?.optString("status_bucket")?.takeIf { b -> b.isNotBlank() } }
        }.toSortedSet()
        return "roots=${roots.size}, thread_status=${statuses.joinToString(",", "[", "]")}, buckets=${buckets.joinToString(",", "[", "]")}" +
            (roots.firstOrNull()?.let { ", thread keys=${keysOf(it)}" }.orEmpty())
    }

    fun describeThreads(body: String): String {
        val o = JSONObject(body)
        val sections = o.optJSONArray("sections") ?: JSONArray()
        val counts = (0 until sections.length()).mapNotNull { sections.optJSONObject(it) }.joinToString(", ") {
            val shown = it.optJSONArray("data")?.length() ?: 0
            "${it.optString("status", "?")}=${it.opt("count") ?: "?"}/$shown"
        }
        val root = (0 until sections.length())
            .mapNotNull { sections.optJSONObject(it)?.optJSONArray("data")?.optJSONObject(0) }
            .firstOrNull()
        val session = root?.optJSONArray("bound_sessions")?.optJSONObject(0)
        val statuses = (0 until sections.length())
            .flatMap { i ->
                val data = sections.optJSONObject(i)?.optJSONArray("data") ?: JSONArray()
                (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("thread_status")?.takeIf { s -> s.isNotBlank() } }
            }
            .toSortedSet()
        return buildString {
            append("sections=[$counts], keys=${keysOf(o)}")
            if (statuses.isNotEmpty()) append(", thread_status=${statuses.joinToString(",", "[", "]")}")
            root?.let { append(", thread keys=${keysOf(it)}") }
            session?.let { append(", session keys=${keysOf(it)}") }
            val roots = (0 until sections.length()).flatMap { i ->
                val data = sections.optJSONObject(i)?.optJSONArray("data") ?: JSONArray()
                (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            }
            val open = roots.mapNotNull { it.opt("open_decisions")?.takeIf { v -> v != JSONObject.NULL } }
            if (open.isNotEmpty()) {
                append(", open_decisions=${open.map { RemoteThreads.openDecisions(it) ?: "?" }.joinToString(",", "[", "]")}")
                open.firstNotNullOfOrNull { (it as? JSONArray)?.optJSONObject(0) }?.let { append(", decision keys=${keysOf(it)}") }
            }
        }
    }

    /**
     * The project chat's messages as author kind, top-level or reply, and time: enough to check that
     * a reply from Claude after the person's last message can be told apart. No message text.
     */
    fun describeTimeline(body: String): String {
        val o = JSONObject(body)
        val data = o.optJSONArray("data") ?: JSONArray()
        val messages = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
        val rows = messages.take(6).joinToString(" ") { m ->
            val root = m.optString("thread_root_id").takeIf { it.isNotBlank() && it != "null" }
            val place = if (root == null || root == m.optString("id")) "top" else "reply"
            "${authorKind(m)}/$place@${m.optString("created_at", "?")}"
        }
        return "messages=${messages.size}, keys=${keysOf(o)}" +
            (messages.firstOrNull()?.let { ", message keys=${keysOf(it)}" } ?: "") +
            ", newest=[$rows]"
    }

    /** person, claude (a session or agent wrote it), or other (a server notice, say). */
    fun authorKind(message: JSONObject): String {
        fun has(key: String) = !message.isNull(key) && message.optString(key).isNotBlank()
        return when {
            has("author_session_id") || has("author_agent_id") -> "claude"
            has("author_account_id") -> "person"
            else -> "other"
        }
    }

    /** Event names and the field names of each event's data, from the lines of an event stream. */
    fun describeStream(body: String): String {
        val events = sortedSetOf<String>()
        val dataKeys = sortedSetOf<String>()
        var dataLines = 0
        body.lineSequence().forEach { raw ->
            val lineText = raw.trimEnd('\r')
            when {
                lineText.startsWith("event:") -> events += lineText.removePrefix("event:").trim()
                lineText.startsWith("data:") -> {
                    dataLines++
                    try {
                        val o = JSONObject(lineText.removePrefix("data:").trim())
                        o.keys().forEach { dataKeys += it }
                        o.optString("type").takeIf { it.isNotBlank() }?.let { events += "type:$it" }
                    } catch (e: JSONException) {
                        // A data line that isn't JSON (a keep-alive, say) only counts.
                    }
                }
            }
        }
        return "events=${events.joinToString(",", "[", "]")}, data lines=$dataLines, data keys=${dataKeys.joinToString(",", "[", "]")}"
    }

    /** The first session bound to any thread in the threads answer. */
    fun firstBoundSessionId(body: String): String? = try {
        val sections = JSONObject(body).optJSONArray("sections") ?: JSONArray()
        (0 until sections.length()).asSequence()
            .mapNotNull { sections.optJSONObject(it)?.optJSONArray("data") }
            .flatMap { data -> (0 until data.length()).asSequence().mapNotNull { data.optJSONObject(it) } }
            .mapNotNull { it.optJSONArray("bound_sessions")?.optJSONObject(0)?.optString("id")?.takeIf { id -> id.isNotBlank() } }
            .firstOrNull()
    } catch (e: JSONException) {
        null
    }

    /** The list's items, whether claude.ai wraps them in data, sessions or sends a bare array. */
    private fun items(body: String): Pair<JSONObject?, List<JSONObject>> {
        val trimmed = body.trimStart()
        if (trimmed.startsWith("[")) {
            val list = JSONArray(trimmed)
            return null to (0 until list.length()).mapNotNull { list.optJSONObject(it) }
        }
        val o = JSONObject(body)
        val list = o.optJSONArray("data") ?: o.optJSONArray("sessions") ?: o.optJSONArray("events") ?: JSONArray()
        return o to (0 until list.length()).mapNotNull { list.optJSONObject(it) }
    }

    fun firstSessionId(body: String): String? = try {
        items(body).second.firstOrNull()?.optString("id")?.takeIf { it.isNotBlank() }
    } catch (e: JSONException) {
        null
    }

    /** Session count, field names and the status values seen: no titles. */
    fun describeSessions(body: String): String {
        val (o, sessions) = items(body)
        val statuses = sessions.flatMap { s -> STATUS_KEYS.mapNotNull { k -> s.optString(k).takeIf { it.isNotBlank() && it != "null" }?.let { v -> "$k=$v" } } }
            .toSortedSet()
        return "sessions=${sessions.size}" + (o?.let { ", keys=${keysOf(it)}" }.orEmpty()) +
            (sessions.firstOrNull()?.let { ", session keys=${keysOf(it)}" }.orEmpty()) +
            ", statuses=${statuses.joinToString(",", "[", "]")}"
    }

    private val STATUS_KEYS = listOf("status", "session_status", "status_bucket", "connection_status", "worker_status")

    /** Field names of an object and of the objects inside it, one level down. */
    fun describeObject(body: String): String {
        val o = JSONObject(body)
        val nested = o.keys().asSequence().toSortedSet()
            .mapNotNull { k -> o.optJSONObject(k)?.let { "$k=${keysOf(it)}" } }
        return "keys=${keysOf(o)}" + if (nested.isEmpty()) "" else ", inside: " + nested.joinToString(" ")
    }

    /**
     * Event count, the event types and the tool names called: enough to tell whether the checklist,
     * tasks and questions can be read from here. No message text or tool input.
     */
    fun describeEvents(body: String): String {
        val (o, events) = items(body)
        val types = sortedSetOf<String>()
        val tools = sortedSetOf<String>()
        events.forEach { collectTypes(it, types, tools, depth = 0) }
        val seqs = events.map { it.optLong("sequence_num", -1) }.filter { it >= 0 }
        val order = if (seqs.size < 2) "" else ", sequence ${seqs.first()}..${seqs.last()}"
        return "events=${events.size}$order" + (o?.let { ", keys=${keysOf(it)}" }.orEmpty()) +
            (events.firstOrNull()?.let { ", event keys=${keysOf(it)}" }.orEmpty()) +
            ", types=${types.take(MAX_NAMES).joinToString(",", "[", "]")}" +
            ", tools=${tools.take(MAX_NAMES).joinToString(",", "[", "]")}" +
            rateLimitShape(events) + readBack(body)
    }

    /** The keys and status values of the newest rate limit event, so its reset field can be checked. */
    private fun rateLimitShape(events: List<JSONObject>): String {
        val event = events.filter { it.optString("event_type") == RemoteSessions.RATE_LIMIT_EVENT || it.optJSONObject("payload")?.optString("type") == RemoteSessions.RATE_LIMIT_EVENT }
            .maxByOrNull { it.optLong("sequence_num", 0) } ?: return ""
        val payload = event.optJSONObject("payload") ?: return ", rate limit event without payload"
        val inner = payload.keys().asSequence().mapNotNull { payload.optJSONObject(it) }.firstOrNull { it.has("status") }
        return ", rate limit keys=${keysOf(payload)}" + (inner?.let { ", rate limit info keys=${keysOf(it)}, status=${it.optString("status")}" }.orEmpty())
    }

    /** What Clauder reads from these events, as yes or no (no text). */
    private fun readBack(body: String): String {
        val p = RemoteSessions.progress(body)
        fun yes(v: Any?) = if (v == null) "no" else "yes"
        return ", read: question=${yes(p.question)} reply=${yes(p.reply)} model=${p.model?.let { ModelName.readable(it) } ?: "no"} rate limited=${yes(p.rateLimitUntil)}"
    }

    private const val MAX_NAMES = 40

    private fun collectTypes(value: Any?, types: MutableSet<String>, tools: MutableSet<String>, depth: Int) {
        if (depth > 6) return
        when (value) {
            is JSONObject -> {
                val type = value.optString("type").takeIf { it.isNotBlank() && it.length <= 60 }
                type?.let { types += it }
                if (type == "tool_use") value.optString("name").takeIf { it.isNotBlank() && it.length <= 80 }?.let { tools += it }
                value.keys().forEach { k -> if (k != "input" && k != "text") collectTypes(value.opt(k), types, tools, depth + 1) }
            }
            is JSONArray -> (0 until value.length()).forEach { collectTypes(value.opt(it), types, tools, depth + 1) }
        }
    }

    fun keysOf(o: JSONObject): String = o.keys().asSequence().toSortedSet().joinToString(",", "[", "]")
}
