package to.wim.clauder.tasks

/**
 * Where a project's GitHub issues are, for the Issues tab and the New issue buttons. Clauder
 * learns a project's repositories from the pull requests its threads opened: each one once,
 * the repository of the newest thread first.
 */
object GitHubIssues {
    data class Repo(val owner: String, val name: String) {
        val fullName: String get() = "$owner/$name"
        val issuesUrl: String get() = "https://github.com/$owner/$name/issues"
        val newIssueUrl: String get() = "$issuesUrl/new"
    }

    private val PR_URL = Regex("^https://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/pull/\\d+")

    /** The repository of a pull request link, or null when it is no GitHub pull request. */
    fun repoOf(prUrl: String): Repo? = PR_URL.find(prUrl)?.destructured?.let { (owner, name) -> Repo(owner, name) }

    /** The repositories [threads] opened pull requests in. GitHub names ignore case, so
     * Wimvdon/Clauder and wimvdon/clauder are one. */
    fun repos(threads: List<TaskList>): List<Repo> =
        ProjectLibrary.pullRequests(threads)
            .mapNotNull { repoOf(it.pr.url) }
            .distinctBy { it.fullName.lowercase() }

    /** What to call each of [repos] side by side: just the repository's name when they share an
     * owner, else owner/name, so the narrow cards don't cut off the part that tells them apart.
     * A repository on its own keeps owner/name. */
    fun labels(repos: List<Repo>): List<String> {
        val oneOwner = repos.size > 1 && repos.map { it.owner.lowercase() }.distinct().size == 1
        return repos.map { if (oneOwner) it.name else it.fullName }
    }

    /** Each project's repositories, by project id; projects without any are left out. */
    fun byProject(threads: List<TaskList>): Map<String, List<Repo>> =
        threads.filter { it.projectId != null }
            .groupBy { it.projectId.orEmpty() }
            .mapValues { (_, own) -> repos(own) }
            .filterValues { it.isNotEmpty() }
}
