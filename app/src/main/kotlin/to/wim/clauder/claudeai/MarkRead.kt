package to.wim.clauder.claudeai

/** claude.ai's mark-read calls for one row, as the Claude app makes them. */
object MarkRead {
    /** The body of a session's mark-read call. */
    const val SESSION_BODY = "{}"

    /** The body of a project's mark-read call for one thread. */
    fun threadBody(threadId: String): String = org.json.JSONObject().put("thread_id", threadId).toString()

    /**
     * The calls (path to body) that mark the row [key] as read: every session behind it, and for
     * a project thread also the thread in its project. None when [snapshot] doesn't know the row.
     */
    fun calls(snapshot: RemoteSnapshot, key: String): List<Pair<String, String>> {
        val thread = RemoteThreads.threadFor(snapshot, key)
        val sessions = (thread?.sessionIds.orEmpty() + listOfNotNull(RemoteThreads.sessionIdOf(key)))
            .distinctBy { it.substringAfter('_') }
        return sessions.map { ClaudeAi.Paths.sessionMarkRead(it) to SESSION_BODY } +
            listOfNotNull(thread?.let { ClaudeAi.Paths.channelMarkRead(it.project.id) to threadBody(it.id) })
    }
}
