package to.wim.clauder.claudeai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInCheckTest {
    @Test
    fun `401 and 403 from claude_ai mean the sign-in is no longer accepted`() {
        assertTrue(SignInCheck.refused(CallResult(401, """{"type":"error","error":{"type":"authentication_error"}}""")))
        assertTrue(SignInCheck.refused(CallResult(403, """{"type":"error","error":{"type":"permission_error"}}""")))
        assertTrue(SignInCheck.refused(CallResult(401, "")))
    }

    @Test
    fun `other failures say nothing about the sign-in`() {
        assertFalse(SignInCheck.refused(CallResult(200, "[]")))
        assertFalse(SignInCheck.refused(CallResult(404, "{}")))
        assertFalse(SignInCheck.refused(CallResult(429, "{}")))
        assertFalse(SignInCheck.refused(CallResult(500, "")))
        assertFalse(SignInCheck.refused(CallResult(error = "SocketTimeoutException")))
    }

    @Test
    fun `Cloudflare's bot check is not a refused sign-in`() {
        assertFalse(SignInCheck.refused(CallResult(403, "<!DOCTYPE html><html><head><title>Just a moment...</title></head></html>")))
        assertFalse(SignInCheck.refused(CallResult(403, "  \n<html>challenge-platform</html>")))
    }

    @Test
    fun `an address that Cloudflare blocks is no refused sign-in, in whatever form it says so`() {
        listOf("", "error code: 1020", """{"title":"Error 1020: Access denied","status":403,"cloudflare_error":true}""").forEach {
            assertFalse(it, SignInCheck.refused(CallResult(403, it)))
            assertTrue(it, CallResult(403, it).unanswered)
        }
    }
}
