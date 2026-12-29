package to.wim.clauder.claudeai

import org.json.JSONException
import org.json.JSONObject

/**
 * Tells a sign-in that claude.ai no longer accepts (expired, revoked, signed out everywhere) from a
 * call that merely failed. claude.ai answers such a call with 401 or 403 and a JSON error.
 * Cloudflare in front of it also answers 403 (its bot check, a blocked address), with a page, plain text or its own
 * JSON: that says nothing about the sign-in.
 */
object SignInCheck {
    fun refused(result: CallResult): Boolean =
        (result.code == 401 && !result.body.trimStart().startsWith("<")) || (result.code == 403 && isClaudeError(result.body))

    private fun isClaudeError(body: String): Boolean = try {
        JSONObject(body).let { it.optString("type") == "error" || it.optJSONObject("error") != null }
    } catch (e: JSONException) {
        false
    }
}
