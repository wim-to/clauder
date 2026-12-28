package to.wim.clauder.claudeai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.tasks.TaskList
import java.util.concurrent.ConcurrentHashMap

/**
 * While the phone follows claude.ai live (see LiveSyncService), it keeps claude.ai's own event
 * streams open: a project's stream (`messages/stream?from=tail`) for its threads, a session's
 * stream for a plain Code session. Only the events that change a status start a read; a stream that
 * drops is opened again after a growing pause, and the events it sends on connecting start a fresh
 * read. While a stream is open, claude.ai is read again every [RECONCILE_MS] in case an event was
 * missed; without one, every [LiveFollow.POLL_MS]. With the screen off both kinds of read come less
 * often ([minGap], [readEvery]).
 */
object LiveStreams {
    /** The shortest time between two reads that events start. */
    const val MIN_GAP_MS = 4_000L

    /**
     * The same while the phone's screen is off. A working thread sends events all the time, and each
     * read is several calls to claude.ai, so for hours of work this decides what Clauder costs in
     * battery. The first event after a quiet spell still starts a read at once; a question that comes
     * right after another change alerts up to this much later.
     */
    const val MIN_GAP_SCREEN_OFF_MS = 30_000L

    /** The shortest time between two reads that events start, by whether the screen is on. */
    fun minGap(screenOn: Boolean): Long = if (screenOn) MIN_GAP_MS else MIN_GAP_SCREEN_OFF_MS

    /** At most this many streams at once. */
    const val MAX_STREAMS = 4

    /** How often claude.ai is read anyway while a stream is open. */
    const val RECONCILE_MS = 3 * 60_000L

    /** The pause before opening a dropped stream again: doubles each time, up to [MAX_BACKOFF_MS]. */
    const val FIRST_BACKOFF_MS = 2_000L
    const val MAX_BACKOFF_MS = 60_000L

    /**
     * The project stream's events that change what Clauder shows: the five that carry a thread's
     * status, and a new message (`channel_message`), which the project chat alerts need.
     */
    val PROJECT_EVENTS = setOf(
        "thread_starting", "thread_session_bound", "channel_message_updated", "thread_resolved", "session_activity",
        "channel_message",
    )

    /** A session stream sends every tool call too; only `session_update` changes its status. */
    val SESSION_EVENTS = setOf("session_update")

    /** The streams worth listening on for the [followed] rows, at most [MAX_STREAMS]. */
    fun paths(followed: List<TaskList>): List<String> = wanted(followed).take(MAX_STREAMS)

    /** True when [paths] holds a stream for every [followed] row; false when some rows have to be read instead. */
    fun covers(followed: List<TaskList>): Boolean = wanted(followed).size <= MAX_STREAMS

    private fun wanted(followed: List<TaskList>): List<String> = followed.mapNotNull { row ->
        val session = RemoteThreads.sessionIdOf(row.key)
        when {
            session != null -> ClaudeAi.Paths.sessionEventStream(session)
            row.projectId != null -> ClaudeAi.Paths.channelStream(row.projectId)
            else -> null
        }
    }.distinct()

    /** The events that start a read on the stream at [path]. */
    fun eventsFor(path: String): Set<String> = if (path.startsWith("v1/code/sessions/")) SESSION_EVENTS else PROJECT_EVENTS

    /**
     * The event named by one line of an event stream: an `event:` line's name, or the `type` (else
     * `event_type`) of a `data:` line's JSON. Null for anything else.
     */
    fun eventName(line: String): String? {
        val text = line.trimEnd('\r')
        return when {
            text.startsWith("event:") -> text.removePrefix("event:").trim().ifEmpty { null }
            text.startsWith("data:") -> try {
                val o = JSONObject(text.removePrefix("data:").trim())
                o.optString("type").ifEmpty { o.optString("event_type") }.ifEmpty { null }
            } catch (e: JSONException) {
                null
            }
            else -> null
        }
    }

    /** The pause before the [failures]th attempt to open a stream again. */
    fun backoff(failures: Int): Long =
        (FIRST_BACKOFF_MS shl (failures - 1).coerceIn(0, 10)).coerceAtMost(MAX_BACKOFF_MS)

    /** A stream that stayed open this long counts as working: the next drop starts the pauses anew. */
    const val STABLE_MS = 30_000L

    /** One that brought an event counts as working sooner, but not one that sends an event and closes at once. */
    const val STABLE_WITH_EVENT_MS = 5_000L

    /** How long to wait for an event before reading claude.ai anyway. [connected]: every followed row has an open stream. */
    fun readEvery(connected: Boolean, screenOn: Boolean): Long = when {
        connected -> RECONCILE_MS
        screenOn -> LiveFollow.POLL_MS
        else -> LiveFollow.POLL_SCREEN_OFF_MS
    }
}

/**
 * Keeps one stream open per path given to [follow], each opened again after [LiveStreams.backoff]
 * when it drops, and tells [awaitChange] when one of them brings an event in [LiveStreams.eventsFor].
 * [pause] waits between two attempts (tests shorten it).
 */
class LiveListener(
    private val calls: ClaudeAiCalls,
    private val scope: CoroutineScope,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val jobs = mutableMapOf<String, Job>()
    private val open = ConcurrentHashMap.newKeySet<String>()

    /** True while every stream asked for is open. One that claude.ai refuses or that dropped leaves
     * its rows without events, so they are read every [LiveFollow.POLL_MS] meanwhile. */
    val connected: Boolean get() = jobs.isNotEmpty() && open.containsAll(jobs.keys)

    /** Listens on exactly [paths]: opens the new ones, closes those no longer given. */
    fun follow(paths: List<String>) {
        (jobs.keys - paths.toSet()).forEach { path -> jobs.remove(path)?.cancel() }
        paths.filter { it !in jobs }.forEach { path -> jobs[path] = scope.launch { keep(path) } }
    }

    private suspend fun keep(path: String) {
        val wanted = LiveStreams.eventsFor(path)
        var failures = 0
        try {
            while (currentCoroutineContext().isActive) {
                var openedAt = 0L
                var events = false
                calls.listen(
                    path,
                    onOpen = {
                        open += path
                        openedAt = System.nanoTime()
                        // Opened again after a drop: read now, something may have changed meanwhile.
                        if (failures > 0) changes.trySend(Unit)
                    },
                    onEvent = { name ->
                        events = true
                        if (name in wanted) changes.trySend(Unit)
                    },
                )
                open -= path
                // One that closes as soon as it opens keeps its growing pause: opening it again
                // every two seconds would start a full read each time.
                val openMillis = if (openedAt == 0L) 0 else (System.nanoTime() - openedAt) / 1_000_000
                val stable = openMillis >= LiveStreams.STABLE_MS || (events && openMillis >= LiveStreams.STABLE_WITH_EVENT_MS)
                failures = if (stable) 1 else failures + 1
                pause(LiveStreams.backoff(failures))
            }
        } finally {
            open -= path
        }
    }

    /** Waits at most [millis] for an event that changes a status; true when one came. */
    suspend fun awaitChange(millis: Long): Boolean = withTimeoutOrNull(millis) { changes.receive() } != null

    /** Closes every stream. */
    fun close() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        open.clear()
    }
}
