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

        /** The Claude app always asks for the projects the account has joined. */
        fun channels(limit: Int) = "v1/code/channels?scope=joined&limit=$limit"
        fun threads(channelId: String, limit: Int) = "v1/code/channels/${encode(channelId)}/threads?limit=$limit"
        /** The project chat: top-level messages, newest first. */
        fun timeline(channelId: String, limit: Int) = "v1/code/channels/${encode(channelId)}/timeline?limit=$limit"
        /** One thread; PATCH {"resolved": true} resolves it, as the Claude app's own Resolve does. */
        fun thread(channelId: String, threadId: String) = "v1/code/channels/${encode(channelId)}/threads/${encode(threadId)}"
        /** POST marks a project's chat and threads as read for the account, as the Claude app does. */
        fun channelMarkRead(channelId: String) = "v1/code/channels/${encode(channelId)}/mark_read"
        /** POST marks a session as read for the account, as the Claude app does. */
        fun sessionMarkRead(sessionId: String) = "v1/code/sessions/${encode(sessionId)}/mark_read"
        const val NOTIFICATIONS_SUMMARY = "v1/code/notifications/summary"

        /** Live events for every thread in a project (server-sent events). */
        fun channelStream(channelId: String) = "v1/code/channels/${encode(channelId)}/messages/stream?scope=channel"

        /** Live changes to the account's sessions (server-sent events). */
        const val SESSIONS_WATCH = "v1/code/sessions/watch"

        /**
         * The account's Code sessions, project threads and plain sessions alike. Found in the Claude
         * app; the query it sends is not known yet, so the probe reports what claude.ai answers.
         */
        fun sessions(limit: Int) = "v1/code/sessions?limit=$limit"
        fun session(sessionId: String) = "v1/code/sessions/${encode(sessionId)}"

        /** A session's transcript events: messages and tool calls, the checklist and tasks among them. */
        fun sessionEvents(sessionId: String, limit: Int) = "v1/code/sessions/${encode(sessionId)}/events?limit=$limit"
        fun sessionEventStream(sessionId: String) = "v1/code/sessions/${encode(sessionId)}/events/stream"

        /** The same events under the older sessions API, which the Claude app also lists. */
        fun legacySessionEvents(sessionId: String, limit: Int) = "v1/sessions/${encode(sessionId)}/events?limit=$limit"

        /** claude.ai's own GitHub lookup of one pull request, which the Claude app uses for PR cards. */
        fun pullRequest(owner: String, repo: String, number: Int) =
            "v1/code/github/pull-request?repo=${encode("$owner/$repo")}&number=$number"

        /** A project's pull requests, as the Claude app's PR list shows them. */
        fun projectPullRequests(channelId: String) = "v1/code/channels/${encode(channelId)}/pull_requests"

        /** What a thread delivered: its attached files, links and pages. */
        fun threadOutputs(channelId: String, threadId: String) =
            "v1/code/channels/${encode(channelId)}/threads/${encode(threadId)}/outputs"

        /** claude.ai's own notifications (the bell in the Claude app). Only the probe reads it so far. */
        const val NOTIFICATIONS = "v1/code/notifications"

        /** POST archives a Code session, as the Claude app's Archive does. */
        fun archiveSession(sessionId: String) = "v1/code/sessions/${encode(sessionId)}/archive"

        private fun encode(id: String) = URLEncoder.encode(id, "UTF-8")
    }
}
