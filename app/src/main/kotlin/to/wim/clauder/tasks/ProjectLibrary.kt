package to.wim.clauder.tasks

/**
 * What threads delivered, for the Library and Pull requests parts of the list: every page and
 * file the threads attached, and every pull request they work on, each with the thread it came
 * from. Newest thread first; something two threads share shows once, under the newer one.
 */
object ProjectLibrary {
    data class Output(val link: OutputLink, val thread: TaskList)

    data class Pr(val pr: PullRequest, val thread: TaskList)

    fun outputs(threads: List<TaskList>): List<Output> = newestFirst(threads)
        .flatMap { list -> delivered(list).map { Output(it, list) } }
        .distinctBy { it.link.url }

    fun pullRequests(threads: List<TaskList>): List<Pr> = newestFirst(threads)
        .mapNotNull { list -> list.pr?.let { Pr(it, list) } }
        .distinctBy { it.pr.url }

    /** The pages and files [list] delivered: the one its latest reply attached, then the rest.
     * Its pull request has its own place and is not counted. */
    fun delivered(list: TaskList): List<OutputLink> =
        (listOfNotNull(list.link?.let { OutputLink(it, list.linkTitle) }) + list.outputs)
            .filter { it.url != list.pr?.url }
            .distinctBy { it.url }

    private fun newestFirst(threads: List<TaskList>) = threads.sortedByDescending { it.updatedMillis() ?: Long.MAX_VALUE }
}
