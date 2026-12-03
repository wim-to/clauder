package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import java.net.URLEncoder

/**
 * The private claude.ai endpoints the Claude Android app uses for project threads
 * (see docs/spike-claude-ai-api.md). They are undocumented and can change with any Claude app update.
 * Every call is signed with the claude.ai `sessionKey` cookie, which is a full login.
 */
object ClaudeAi {
    const val ORIGIN = "https://claude.ai"

    /**
     * The Claude app sends the v1/code calls to the site root (https://claude.ai/v1/code/...), not
     * under /api/ like the web app's own calls. Paths below are relative to this.
     */
    const val BASE = "$ORIGIN/"
    const val LOGIN_URL = "$ORIGIN/login"

    /** Sent with every v1/code call, as the Claude app does (its sessions API client). */
    const val ANTHROPIC_VERSION = "2023-06-01"
    const val ANTHROPIC_BETA = "ccr-byoc-2025-07-29"
    const val ANTHROPIC_CLIENT_FEATURE = "ccr"

    private val UUID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    /** Finds the `sessionKey` value in a Cookie header such as CookieManager.getCookie returns. */
    fun sessionKeyFrom(cookieHeader: String?): String? = cookie(cookieHeader, "sessionKey")

    /** The organization claude.ai last used (`lastActiveOrg` cookie), when it is a valid UUID. */
    fun organizationFrom(cookieHeader: String?): String? = cookie(cookieHeader, "lastActiveOrg")?.takeIf { UUID.matches(it) }

    /** The organization uuids in claude.ai's organization list, in its order. */
    fun organizations(body: String): List<String> = try {
        val list = JSONArray(body)
        (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optString("uuid") }.filter { UUID.matches(it) }
    } catch (e: JSONException) {
        emptyList()
    }

    /** Each organization's capabilities (such as chat or claude_max), no names: safe to report. */
    fun organizationCapabilities(body: String): List<String> = try {
        val list = JSONArray(body)
        (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { o ->
            val caps = o.optJSONArray("capabilities") ?: JSONArray()
            (0 until caps.length()).map { caps.optString(it) }.sorted().joinToString(",", "[", "]")
        }
    } catch (e: JSONException) {
        emptyList()
    }

    /** Headers for one call. The organization header is left out while it is still unknown. */
    fun headers(sessionKey: String, organization: String?, accept: String): Map<String, String> = buildMap {
        put("Cookie", "sessionKey=$sessionKey")
        put("Accept", accept)
        put("Anthropic-Version", ANTHROPIC_VERSION)
        put("Anthropic-Beta", ANTHROPIC_BETA)
        put("Anthropic-Client-Feature", ANTHROPIC_CLIENT_FEATURE)
        organization?.let { put("X-Organization-Uuid", it) }
    }

    private fun cookie(cookieHeader: String?, name: String): String? = cookieHeader.orEmpty()
        .split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("$name=") }
        ?.removePrefix("$name=")
        ?.takeIf { it.isNotBlank() }

    object Paths {
        /** The account's organizations (the web app's own endpoint, under /api/). */
        const val ORGANIZATIONS = "api/organizations"

        /** The projects the account has joined, as claude.ai's own web app asks for them. */
        fun channels(limit: Int = 200) =
            "v1/code/channels?scope=joined&include_archived=true&limit=$limit&include_needs_attention_thread_count=true"

        /** A project's threads: only the thread roots of its timeline, each with its status and bound sessions. */
        fun threadRoots(channelId: String, limit: Int = 200) =
            "v1/code/channels/${encode(channelId)}/timeline?limit=$limit&thread_roots_only=true"

        /** The older thread list, grouped in status sections. Only the Test report still reads it. */
        fun threads(channelId: String, limit: Int) = "v1/code/channels/${encode(channelId)}/threads?limit=$limit"
        /** The project chat: top-level messages, newest first. */
        fun timeline(channelId: String, limit: Int) = "v1/code/channels/${encode(channelId)}/timeline?limit=$limit"
        /** One thread; PATCH {"resolved": true} resolves it, as the Claude app's own Resolve does. */
        fun thread(channelId: String, threadId: String) = "v1/code/channels/${encode(channelId)}/threads/${encode(threadId)}"

        /**
         * Live events for every thread in a project (server-sent events). `from=tail` skips the
         * history: claude.ai sends where each session stands, then every change as it happens.
         */
        fun channelStream(channelId: String) = "v1/code/channels/${encode(channelId)}/messages/stream?from=tail"

        /** The account's open Code sessions (active, paused or failed), project threads and plain sessions alike. */
        fun sessions(limit: Int = 100) = "v1/code/sessions?limit=$limit&statuses=active&statuses=paused&statuses=failed"
        fun session(sessionId: String) = "v1/code/sessions/${encode(sessionId)}?omit_bound_device=true"

        /**
         * A session's transcript events, newest first: messages and tool calls, the checklist and
         * tasks among them. Streaming fragments, tool progress and keep-alives are left out.
         */
        fun sessionEvents(sessionId: String, limit: Int) = "v1/code/sessions/${encode(sessionId)}/events?limit=$limit" +
            "&sort_order=desc&exclude_types=stream_event&exclude_types=tool_progress&exclude_types=keep_alive"
        fun sessionEventStream(sessionId: String) = "v1/code/sessions/${encode(sessionId)}/events/stream"

        /** claude.ai's own GitHub lookup of one pull request, which the Claude app uses for PR cards. */
        fun pullRequest(owner: String, repo: String, number: Int) =
            "v1/code/github/pull-request?repo=${encode("$owner/$repo")}&number=$number"

        /** A project's pull requests, as the Claude app's PR list shows them. */
        fun projectPullRequests(channelId: String, limit: Int = 50) = "v1/code/channels/${encode(channelId)}/pull_requests?limit=$limit"

        /** What a thread delivered: its attached files, links and pages. */
        fun threadOutputs(channelId: String, threadId: String) =
            "v1/code/channels/${encode(channelId)}/threads/${encode(threadId)}/outputs"

        /** POST archives a Code session, as the Claude app's Archive does. */
        /** One thread with its newest replies, to find the message a read mark goes up to. */
        fun threadMessages(channelId: String, threadId: String, limit: Int = 50) =
            "v1/code/channels/${encode(channelId)}/threads/${encode(threadId)}?limit=$limit"

        /** Marks a thread read, as the Claude app does when a thread is opened (see [ReadMarks]). */
        fun markThreadRead(channelId: String) = "v1/code/channels/${encode(channelId)}/mark_read"

        /** Marks a plain session read, as the Claude app does when a session is opened (see [ReadMarks]). */
        fun markSessionRead(sessionId: String) = "v1/code/sessions/${encode(sessionId)}/mark_read"

        /**
         * A project's files, as the Claude app's Files page writes them: beginUpload hands out a
         * place to stage a file, the file store takes the bytes, and files:write moves the staged
         * file to its path (see [NotesUpload]).
         */
        fun beginFileUpload(channelId: String) = "v1/code/channels/${encode(channelId)}/files:beginUpload"
        fun writeFiles(channelId: String) = "v1/code/channels/${encode(channelId)}/files:write"

        /** Where the bytes of a staged file go, with the token beginUpload gave. */
        const val CREATE_FILE = "v1/filestore/fs/createFile"

        fun archiveSession(sessionId: String) = "v1/code/sessions/${encode(sessionId)}/archive"

        private fun encode(id: String) = URLEncoder.encode(id, "UTF-8")
    }
}
