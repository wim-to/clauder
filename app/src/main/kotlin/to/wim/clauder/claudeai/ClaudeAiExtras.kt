package to.wim.clauder.claudeai

import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.SessionState

/**
 * The extra reads after claude.ai's thread and session lists, only for the threads and sessions a
 * row shows (working or waiting): the pull request in each thread's outputs, the project's pull
 * request list, and claude.ai's lookup of each pull request a row links to. Each has its own limit
 * per read, so a busy account doesn't make one read slow.
 */
object ClaudeAiExtras {
    /** How often a pull request (or a project's list of them) is read again while its row shows. */
    const val PR_REFRESH_MS = 60_000L

    /** How long to leave a thread's outputs alone after claude.ai didn't answer for them. */
    const val OUTPUT_RETRY_MS = 60_000L
    private const val OUTPUTS_MARK = "outputs:"
    const val MAX_OUTPUT_READS = 6
    const val MAX_LIST_READS = 4
    const val MAX_PR_READS = 6

    /** [fresh]'s threads with what [previous] read for the same threads (the pull request). */
    fun carry(fresh: List<RemoteThread>, previous: RemoteSnapshot?): List<RemoteThread> {
        val before = previous?.threads.orEmpty().associateBy { it.id }
        return fresh.map { t ->
            val old = before[t.id] ?: return@map t
            if (t.outputsMark != null || t.prKey != null) t else t.copy(outputsMark = old.outputsMark, prKey = old.prKey)
        }
    }

    /** [snapshot] with pull request links and pull request states read where needed. */
    suspend fun read(calls: ClaudeAiCalls, snapshot: RemoteSnapshot, nowMillis: Long): RemoteSnapshot {
        val sessionById = snapshot.sessions.associateBy { id(it.id) }
        fun bound(t: RemoteThread) = t.sessionIds.mapNotNull { sessionById[id(it)] }
        val shown = snapshot.threads.filter { t ->
            RemoteThreads.threadState(t).let { it == SessionState.Waiting || it == SessionState.Running }
        }.map { it.id }.toSet()
        val readAt = snapshot.readAt.toMutableMap()
        val prs = snapshot.pullRequests.toMutableMap()

        // The pull request each shown thread delivered, read again when the thread changed.
        var outputReads = 0
        var threads = snapshot.threads.map { t ->
            if (t.id !in shown || t.outputsMark == (t.updatedAt ?: "") || outputReads >= MAX_OUTPUT_READS) return@map t
            if (nowMillis - (readAt[OUTPUTS_MARK + t.id] ?: 0) in 0 until OUTPUT_RETRY_MS) return@map t
            outputReads++
            val answer = calls.get(ClaudeAi.Paths.threadOutputs(t.project.id, t.id))
            if (answer.unanswered) {
                readAt[OUTPUTS_MARK + t.id] = nowMillis
                return@map t
            }
            readAt.remove(OUTPUTS_MARK + t.id)
            if (!answer.ok) return@map t.copy(outputsMark = t.updatedAt ?: "")
            t.copy(
                outputsMark = t.updatedAt ?: "",
                prKey = ThreadOutputs.pullRequests(answer.body).lastOrNull()?.key ?: t.prKey,
            )
        }

        // Each project's pull request list, for the projects with a shown thread.
        val projects = threads.filter { it.id in shown }.map { it.project.id }.distinct()
        var listReads = 0
        projects.forEach { projectId ->
            val mark = "list:$projectId"
            if (nowMillis - (readAt[mark] ?: 0) in 0 until PR_REFRESH_MS || listReads >= MAX_LIST_READS) return@forEach
            listReads++
            readAt[mark] = nowMillis
            val answer = calls.get(ClaudeAi.Paths.projectPullRequests(projectId))
            if (!answer.ok) return@forEach
            val listed = PullRequests.listed(answer.body)
            listed.forEach { entry ->
                // The list says less than the lookup below (no review, no auto-merge), so it only updates
                // what it knows and doesn't take the lookup's place.
                // "Closed" may leave out that it was merged: the lookup says which.
                entry.pr?.takeIf { it.state != PrState.Closed }?.let { prs[entry.ref.key] = it.keeping(prs[entry.ref.key]) }
            }
            threads = threads.map { t ->
                if (t.project.id != projectId) return@map t
                val ids = (t.sessionIds + t.id).map { id(it) }.toSet()
                val matches = listed.filter { e -> e.ids.any { id(it) in ids } }
                // The one in the thread's outputs is its latest; the list only fills in when that is missing.
                if (matches.isEmpty() || matches.any { it.ref.key == t.prKey }) t else t.copy(prKey = matches.last().ref.key)
            }
        }

        // claude.ai's lookup of each pull request a shown row links to, until it is merged or closed.
        val taken = threads.flatMap { it.sessionIds }.map { id(it) }.toSet()
        val wanted = (
            threads.filter { it.id in shown }.mapNotNull { t -> t.prKey ?: bound(t).firstNotNullOfOrNull { it.prRef } } +
                snapshot.sessions.filter { id(it.id) !in taken && (it.state == SessionState.Waiting || it.state == SessionState.Running) }
                    .mapNotNull { it.prRef }
            ).distinct()
        // Also one that is landing under a thread or session that went idle, to see it merge.
        val landing = (threads.mapNotNull { it.prKey } + snapshot.sessions.mapNotNull { it.prRef }).filter { prs[it]?.landing == true }
        var prReads = 0
        // The one read longest ago first, so with many every one gets its turn.
        (wanted + landing).distinct().sortedBy { readAt["pr:$it"] ?: 0 }.forEach { key ->
            val known = prs[key]
            if (known != null && known.state != PrState.Open) return@forEach
            if (nowMillis - (readAt["pr:$key"] ?: 0) in 0 until PR_REFRESH_MS || prReads >= MAX_PR_READS) return@forEach
            val ref = PrRef.fromKey(key) ?: return@forEach
            prReads++
            readAt["pr:$key"] = nowMillis
            val answer = calls.get(ClaudeAi.Paths.pullRequest(ref.owner, ref.repo, ref.number))
            if (answer.ok) PullRequests.status(answer.body, ref)?.let { prs[key] = it }
        }

        // Forget pull requests and marks nothing links to any more.
        val linked = (threads.mapNotNull { it.prKey } + snapshot.sessions.mapNotNull { it.prRef }).toSet()
        val keptPrs: Map<String, PullRequest> = prs.filterKeys { it in linked }
        val keptMarks = readAt.filterKeys { k ->
            (k.startsWith("pr:") && k.removePrefix("pr:") in linked) || (k.startsWith("list:") && k.removePrefix("list:") in projects) ||
                (k.startsWith(OUTPUTS_MARK) && k.removePrefix(OUTPUTS_MARK) in shown)
        }
        return snapshot.copy(threads = threads, pullRequests = keptPrs, readAt = keptMarks)
    }

    private fun id(sessionId: String): String = sessionId.substringAfter('_')
}
