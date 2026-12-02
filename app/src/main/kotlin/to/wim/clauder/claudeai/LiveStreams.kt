package to.wim.clauder.claudeai

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.TaskList

/** How waiting on claude.ai's event streams ended. */
enum class StreamWait {
    /** An event came in: something changed, read claude.ai now. */
    Changed,

    /** The streams stayed open and quiet for the whole wait. */
    Quiet,

    /** No stream could be opened (or every one closed early): wait the usual time instead. */
    Failed,
}

/**
 * While the phone follows claude.ai live (see LiveSyncService), it listens on claude.ai's own event
 * streams, the ones the Claude app keeps open, instead of only reading every 15 seconds: a
 * project's stream for its threads, a session's stream for a plain Code session. When an event
 * arrives, it reads at once (but not more often than every [MIN_GAP_MS]); the 15-second read stays
 * as the fallback.
 */
object LiveStreams {
    /** The shortest time between two reads that events start. */
    const val MIN_GAP_MS = 4_000L

    /** At most this many streams at once. */
    const val MAX_STREAMS = 4

    /** Events in the first moment after connecting can be a replay of what is already known. */
    const val SETTLE_MS = 1_000L

    /** Event names that only keep the connection alive. */
    private val KEEP_ALIVE = setOf("ping", "heartbeat", "keepalive", "keep_alive", "keep-alive", "connected", "open", "hello")

    /** The streams worth listening on for the [followed] rows, at most [MAX_STREAMS]. */
    fun paths(followed: List<TaskList>): List<String> = followed.mapNotNull { row ->
        val session = RemoteThreads.sessionIdOf(row.key)
        when {
            session != null -> ClaudeAi.Paths.sessionEventStream(session)
            row.projectId != null -> ClaudeAi.Paths.channelStream(row.projectId)
            else -> null
        }
    }.distinct().take(MAX_STREAMS)

    /**
     * True when one line of an event stream says something happened: an `event:` line, or a
     * `data:` line with JSON, unless it only keeps the connection alive. Comments (lines starting
     * with a colon) and blank lines never count.
     */
    fun isChange(line: String): Boolean {
        val text = line.trimEnd('\r')
        return when {
            text.startsWith("event:") -> text.removePrefix("event:").trim().let { it.isNotEmpty() && it.lowercase() !in KEEP_ALIVE }
            text.startsWith("data:") -> try {
                val o = JSONObject(text.removePrefix("data:").trim())
                val type = o.optString("type").lowercase()
                if (type.isEmpty()) o.length() > 0 else type !in KEEP_ALIVE
            } catch (e: JSONException) {
                false
            }
            else -> false
        }
    }

    /**
     * Listens on every path in [paths] for at most [millis] and returns as soon as one of them
     * brings an event. The other streams are closed then.
     */
    suspend fun waitAny(calls: ClaudeAiCalls, paths: List<String>, millis: Long): StreamWait {
        if (paths.isEmpty()) return StreamWait.Failed
        return coroutineScope {
            val first = CompletableDeferred<StreamWait>()
            val results = mutableListOf<StreamWait>()
            val jobs = paths.map { path ->
                launch {
                    val result = calls.awaitEvent(path, millis)
                    synchronized(results) { results += result }
                    if (result == StreamWait.Changed) first.complete(StreamWait.Changed)
                }
            }
            launch {
                jobs.joinAll()
                first.complete(if (synchronized(results) { StreamWait.Quiet in results }) StreamWait.Quiet else StreamWait.Failed)
            }
            val result = first.await()
            coroutineContext.cancelChildren()
            result
        }
    }
}
