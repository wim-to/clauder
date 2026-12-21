package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.OutputLink
import to.wim.clauder.tasks.clip

/**
 * Reads what a thread delivered (`v1/code/channels/{id}/threads/{id}/outputs`): the files, links
 * and published pages Claude attached to its replies. The answer is undocumented; this takes every
 * object that carries an https link (`ref` or `url`) with an optional title, the same fields a
 * reply's attached outputs use.
 */
object ThreadOutputs {
    private const val MAX_OUTPUTS = 6
    private const val MAX_TITLE = 60

    /** The links in the answer that the phone can open, without duplicates, at most [MAX_OUTPUTS]. */
    fun links(body: String): List<OutputLink> = try {
        val trimmed = body.trimStart()
        val root: Any = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(body)
        val found = mutableListOf<OutputLink>()
        collect(root, found, depth = 0)
        found.distinctBy { it.url }.take(MAX_OUTPUTS)
    } catch (e: JSONException) {
        emptyList()
    }

    /** The pull requests the outputs link to (shown with their own button, not as an output). */
    fun pullRequests(body: String): List<PrRef> = try {
        PullRequests.inJson(JSONObject(body))
    } catch (e: JSONException) {
        try {
            PullRequests.inJson(JSONArray(body))
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private fun collect(value: Any?, found: MutableList<OutputLink>, depth: Int) {
        if (depth > 6) return
        when (value) {
            is JSONObject -> {
                val url = listOf("ref", "url", "href").firstNotNullOfOrNull { k ->
                    value.optString(k).takeIf { !value.isNull(k) && it.startsWith("https://") }
                }
                if (url != null && PullRequests.inText(url).isEmpty()) {
                    val title = listOf("title", "name", "label").firstNotNullOfOrNull { k ->
                        value.optString(k).takeIf { !value.isNull(k) && it.isNotBlank() }
                    }
                    found += OutputLink(url, title?.let { clip(it) })
                } else {
                    value.keys().asSequence().toList().forEach { collect(value.opt(it), found, depth + 1) }
                }
            }
            is JSONArray -> (0 until value.length()).forEach { collect(value.opt(it), found, depth + 1) }
        }
    }

    private fun clip(text: String): String {
        val one = text.trim().split(Regex("\\s+")).joinToString(" ")
        return if (one.length <= MAX_TITLE) one else one.clip(MAX_TITLE - 1).trimEnd() + "…"
    }
}
