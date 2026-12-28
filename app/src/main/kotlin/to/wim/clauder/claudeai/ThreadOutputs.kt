package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Finds the pull requests in what a thread delivered (`v1/code/channels/{id}/threads/{id}/outputs`).
 * The answer is undocumented, so every link in it is looked at. The pages and files in it are left
 * out: the Claude app shows those.
 */
object ThreadOutputs {
    fun pullRequests(body: String): List<PrRef> = try {
        PullRequests.inJson(JSONObject(body))
    } catch (e: JSONException) {
        try {
            PullRequests.inJson(JSONArray(body))
        } catch (e: JSONException) {
            emptyList()
        }
    }
}
