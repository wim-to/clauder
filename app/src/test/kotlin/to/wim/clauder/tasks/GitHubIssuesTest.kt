package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.clauder.tasks.GitHubIssues.Repo

class GitHubIssuesTest {
    private fun list(key: String, updatedAt: String, prUrl: String?, project: String? = "p1") =
        TaskList(
            key,
            key,
            null,
            SessionState.Done,
            1,
            updatedAt,
            emptyList(),
            pr = prUrl?.let { PullRequest(1, it, PrState.Open, CiState.Passed) },
            projectId = project,
        )

    @Test
    fun `a pull request link names its repository`() {
        assertEquals(Repo("wimvdon", "clauder"), GitHubIssues.repoOf("https://github.com/wimvdon/clauder/pull/63"))
        assertNull(GitHubIssues.repoOf("https://github.com/wimvdon/clauder/issues/3"))
        assertNull(GitHubIssues.repoOf("https://example.com/wimvdon/clauder/pull/3"))
    }

    @Test
    fun `a repository links to its issues and to a new issue`() {
        val repo = Repo("wimvdon", "clauder")
        assertEquals("wimvdon/clauder", repo.fullName)
        assertEquals("https://github.com/wimvdon/clauder/issues", repo.issuesUrl)
        assertEquals("https://github.com/wimvdon/clauder/issues/new", repo.newIssueUrl)
    }

    @Test
    fun `each repository shows once, the newest thread's first, whatever its case`() {
        val threads = listOf(
            list("a", "2026-12-01T10:00:00Z", "https://github.com/wimvdon/clauder/pull/1"),
            list("b", "2026-12-03T10:00:00Z", "https://github.com/wimvdon/android-app/pull/2"),
            list("c", "2026-12-02T10:00:00Z", "https://github.com/Wimvdon/Clauder/pull/3"),
            list("d", "2026-12-04T10:00:00Z", null),
        )
        assertEquals(
            listOf(Repo("wimvdon", "android-app"), Repo("Wimvdon", "Clauder")),
            GitHubIssues.repos(threads),
        )
    }

    @Test
    fun `repositories are kept per project, and projects without any are left out`() {
        val threads = listOf(
            list("a", "2026-12-01T10:00:00Z", "https://github.com/wimvdon/clauder/pull/1", project = "p1"),
            list("b", "2026-12-02T10:00:00Z", "https://github.com/wimvdon/site/pull/2", project = "p2"),
            list("c", "2026-12-02T10:00:00Z", null, project = "p3"),
            list("d", "2026-12-02T10:00:00Z", "https://github.com/wimvdon/loose/pull/4", project = null),
        )
        assertEquals(
            mapOf("p1" to listOf(Repo("wimvdon", "clauder")), "p2" to listOf(Repo("wimvdon", "site"))),
            GitHubIssues.byProject(threads),
        )
    }

    @Test
    fun `repositories side by side drop a shared owner`() {
        val repos = listOf(Repo("wimvdon", "site"), Repo("Wimvdon", "blog"))
        assertEquals(listOf("site", "blog"), GitHubIssues.labels(repos))
    }

    @Test
    fun `repositories of different owners keep their owner`() {
        val repos = listOf(Repo("wimvdon", "site"), Repo("someone", "blog"))
        assertEquals(listOf("wimvdon/site", "someone/blog"), GitHubIssues.labels(repos))
    }

    @Test
    fun `a repository on its own keeps its owner`() {
        assertEquals(listOf("wimvdon/clauder"), GitHubIssues.labels(listOf(Repo("wimvdon", "clauder"))))
    }
}
