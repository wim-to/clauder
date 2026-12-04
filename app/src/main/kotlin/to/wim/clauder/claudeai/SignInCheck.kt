package to.wim.clauder.claudeai

/**
 * Tells a sign-in that claude.ai no longer accepts (expired, revoked, signed out everywhere) from a
 * call that merely failed. claude.ai answers such a call with 401 or 403 and a JSON error.
 * Cloudflare's bot check also answers 403, with an HTML page: that says nothing about the sign-in.
 */
object SignInCheck {
    fun refused(result: CallResult): Boolean =
        (result.code == 401 || result.code == 403) && !result.body.trimStart().startsWith("<")
}
