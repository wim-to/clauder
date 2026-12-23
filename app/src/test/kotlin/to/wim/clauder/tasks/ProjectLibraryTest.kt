package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectLibraryTest {
    private fun list(
        key: String,
        updatedAt: String,
        pr: PullRequest? = null,
        link: String? = null,
        outputs: List<OutputLink> = emptyList(),
    ) = TaskList(key, key, null, SessionState.Done, 1, updatedAt, emptyList(), pr = pr, link = link, linkTitle = link?.let { "Title $it" }, outputs = outputs)

    private fun pr(n: Int) = PullRequest(n, "https://github.com/x/y/pull/$n", PrState.Open, CiState.Passed)

    @Test
    fun `a link outside claude_ai shows its site, whatever its title says`() {
        assertEquals("evil.example", OutputLink("https://evil.example/login", "Sign in again to claude.ai").externalHost)
        assertEquals("claude.ai.evil.example", externalHost("https://claude.ai.evil.example/x"))
        assertEquals("docs.google.com", externalHost("https://Docs.Google.com/document/d/1"))
        assertEquals("github.com", externalHost("https://www.github.com/wim-to/clauder"))
        assertNull(externalHost("https://claude.ai/artifact/1"))
        // Addresses Java can't take apart still open in a browser: they show what stands in the site's place.
        assertEquals("evil_site.example", externalHost("https://evil_site.example/login"))
        assertEquals("xn--clude-5ve.ai", externalHost("https://cl\u0430ude.ai/x"))
        assertEquals("evil.example\\@claude.ai", externalHost("https://evil.example\\@claude.ai/"))
        assertEquals("evil.example", externalHost("https://evil.example/a b"))
        assertNull(externalHost("https://CLAUDE.ai/a b"))
        assertNull(externalHost("not a link"))
        assertNull(externalHost(null))
    }

    @Test
    fun `a thread delivers its reply's link and its outputs, once each, without its pull request`() {
        val list = list(
            "a",
            "2026-12-02T10:00:00Z",
            pr = pr(7),
            link = "https://claude.ai/artifact/1",
            outputs = listOf(
                OutputLink("https://claude.ai/artifact/1", "Again"),
                OutputLink("https://github.com/x/y/pull/7", "PR"),
                OutputLink("https://doc", "Doc"),
            ),
        )
        assertEquals(
            listOf(OutputLink("https://claude.ai/artifact/1", "Title https://claude.ai/artifact/1"), OutputLink("https://doc", "Doc")),
            ProjectLibrary.delivered(list),
        )
    }

    @Test
    fun `the library is newest thread first, and a shared output shows under the newer thread`() {
        val old = list("old", "2026-12-01T10:00:00Z", outputs = listOf(OutputLink("https://shared", null), OutputLink("https://old", null)))
        val new = list("new", "2026-12-02T10:00:00Z", outputs = listOf(OutputLink("https://shared", null)))
        val outputs = ProjectLibrary.outputs(listOf(old, new))
        assertEquals(listOf("https://shared", "https://old"), outputs.map { it.link.url })
        assertEquals(listOf("new", "old"), outputs.map { it.thread.key })
    }

    @Test
    fun `pull requests are newest first, once each`() {
        val old = list("old", "2026-12-01T10:00:00Z", pr = pr(1))
        val new = list("new", "2026-12-02T10:00:00Z", pr = pr(2))
        val same = list("same", "2026-11-30T10:00:00Z", pr = pr(2))
        val none = list("none", "2026-12-03T10:00:00Z")
        assertEquals(listOf(2 to "new", 1 to "old"), ProjectLibrary.pullRequests(listOf(old, same, none, new)).map { it.pr.number to it.thread.key })
    }
}
