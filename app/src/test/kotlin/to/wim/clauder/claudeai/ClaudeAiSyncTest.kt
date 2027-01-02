package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ClaudeAiSyncTest {
    private val now = java.time.Instant.parse("2026-12-04T12:00:00Z").toEpochMilli()
    private val org = "11111111-1111-1111-1111-111111111111"
    private val other = "22222222-2222-2222-2222-222222222222"
    private val orgList = """[{"uuid":"$org"},{"uuid":"$other"}]"""
    private val refusal = """{"type":"error","error":{"type":"authentication_error","message":"Invalid authorization"}}"""

    /** Answers the projects call with [channels] and the organization list with [organizations]; the rest is empty. */
    private fun calls(channels: (String?) -> CallResult, organizations: CallResult) = object : ClaudeAiCalls {
        override var organization: String? = null
        override suspend fun get(path: String): CallResult = when {
            path.startsWith("v1/code/channels?") -> channels(organization)
            path == ClaudeAi.Paths.ORGANIZATIONS -> organizations
            else -> CallResult(200, """{"data":[]}""")
        }
        override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
    }

    private val working = calls({ CallResult(200, """{"data":[]}""") }, CallResult(200, orgList))
    private val signedOut = calls({ CallResult(401, refusal) }, CallResult(401, refusal))
    private val offline = calls({ CallResult(error = "UnknownHostException") }, CallResult(error = "UnknownHostException"))

    @Before
    fun reset() = ClaudeAiSync.clear()

    @Test
    fun `a read that breaks counts as failed and leaves the next one unharmed`() = runBlocking {
        val broken = object : ClaudeAiCalls {
            override var organization: String? = null
            override suspend fun get(path: String): CallResult = throw IllegalStateException("boom")
            override suspend fun stream(path: String, millis: Long) = CallResult(404, "")
        }
        assertNull(ClaudeAiSync.refresh(broken, org, now, minGapMillis = 0))
        assertEquals(1, ClaudeAiSync.failedReads)
        assertNotNull(ClaudeAiSync.refresh(working, org, now + 1, minGapMillis = 0))
        assertEquals(0, ClaudeAiSync.failedReads)
    }

    @Test
    fun `a sign-in claude_ai refuses is reported`() = runBlocking {
        var refused = 0
        assertNull(ClaudeAiSync.read(signedOut, org, now, onSignInRefused = { refused++ }))
        assertEquals(1, refused)
        val forbidden = calls({ CallResult(403, refusal) }, CallResult(403, refusal))
        assertNull(ClaudeAiSync.read(forbidden, null, now, onSignInRefused = { refused++ }))
        assertEquals(2, refused)
    }

    @Test
    fun `no network, a server error or Cloudflare's check is not a refused sign-in`() = runBlocking {
        var refused = 0
        assertNull(ClaudeAiSync.read(offline, org, now, onSignInRefused = { refused++ }))
        val broken = calls({ CallResult(500, "") }, CallResult(503, ""))
        assertNull(ClaudeAiSync.read(broken, org, now, onSignInRefused = { refused++ }))
        val challenged = calls({ CallResult(403, "<html>Just a moment...</html>") }, CallResult(403, "<html>Just a moment...</html>"))
        assertNull(ClaudeAiSync.read(challenged, org, now, onSignInRefused = { refused++ }))
        assertEquals(0, refused)
    }

    @Test
    fun `an organization that refuses while the account still signs in is not a refused sign-in`() = runBlocking {
        var refused = 0
        // The saved organization answers 403 (no longer a member); the account's other one answers.
        val moved = calls({ o -> if (o == org) CallResult(403, refusal) else CallResult(200, """{"data":[]}""") }, CallResult(200, orgList))
        assertEquals(other, ClaudeAiSync.read(moved, org, now, onSignInRefused = { refused++ })?.organization)
        // Every organization refuses its projects, but the account itself is accepted.
        val none = calls({ CallResult(403, refusal) }, CallResult(200, orgList))
        assertNull(ClaudeAiSync.read(none, org, now, onSignInRefused = { refused++ }))
        assertEquals(0, refused)
    }

    @Test
    fun `failed reads in a row are counted until one answers`() = runBlocking {
        assertEquals(0, ClaudeAiSync.failedReads)
        assertNull(ClaudeAiSync.refresh(offline, org, now, minGapMillis = 0))
        assertNull(ClaudeAiSync.refresh(offline, org, now + 1, minGapMillis = 0))
        assertEquals(2, ClaudeAiSync.failedReads)
        // A read skipped because one ran a moment ago is not a failed read.
        assertNull(ClaudeAiSync.refresh(offline, org, now + 2))
        assertEquals(2, ClaudeAiSync.failedReads)
        assertNotNull(ClaudeAiSync.refresh(working, org, now + 3, minGapMillis = 0))
        assertEquals(0, ClaudeAiSync.failedReads)
    }

    @Test
    fun `opening the app always reads, also right after another read`() = runBlocking {
        assertNotNull(ClaudeAiSync.refresh(working, org, now, minGapMillis = ReadReason.Background.minGapMillis))
        assertNull(ClaudeAiSync.refresh(working, org, now + 1, minGapMillis = ReadReason.Background.minGapMillis))
        assertNotNull(ClaudeAiSync.refresh(working, org, now + 1, minGapMillis = ReadReason.Opened.minGapMillis))
    }

    @Test
    fun `opening the app reads every list, but only a refresh tries a refused sign-in`() {
        assertEquals(listOf(ReadReason.Opened, ReadReason.Asked), ReadReason.entries.filter { it.everything })
        assertEquals(listOf(ReadReason.Asked), ReadReason.entries.filter { it.despiteRefusal })
    }

    @Test
    fun `signing out or in forgets the failed reads`() = runBlocking {
        assertNull(ClaudeAiSync.refresh(offline, org, now, minGapMillis = 0))
        assertEquals(1, ClaudeAiSync.failedReads)
        ClaudeAiSync.clear()
        assertEquals(0, ClaudeAiSync.failedReads)
    }

    @Test
    fun `a refused sign-in reaches the caller of refresh`() = runBlocking {
        var refused = 0
        assertNull(ClaudeAiSync.refresh(signedOut, org, now, minGapMillis = 0, onSignInRefused = { refused++ }))
        assertEquals(1, refused)
    }
}
