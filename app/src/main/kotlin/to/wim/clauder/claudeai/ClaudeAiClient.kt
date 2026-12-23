package to.wim.clauder.claudeai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import to.wim.clauder.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.atomic.AtomicReference

/**
 * Calls claude.ai with the sign-in cookie. It says honestly that it is Clauder (User-Agent) and
 * never sends the cookie anywhere but https://claude.ai.
 */
class ClaudeAiClient(private val sessionKey: String) : ClaudeAiCalls {

    override var organization: String? = null

    override suspend fun get(path: String): CallResult = withContext(Dispatchers.IO) {
        request(path, accept = "application/json", readTimeout = 15_000) { connection ->
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            answer(connection.responseCode, stream)
        }
    }

    // Android's HttpURLConnection accepts PATCH (the plain JVM one doesn't).
    override suspend fun patch(path: String, json: String): CallResult = send("PATCH", path, json)

    override suspend fun post(path: String, json: String): CallResult = send("POST", path, json)

    private suspend fun send(method: String, path: String, json: String): CallResult = withContext(Dispatchers.IO) {
        request(path, accept = "application/json", readTimeout = 15_000) { connection ->
            connection.requestMethod = method
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(json.toByteArray()) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            answer(connection.responseCode, stream)
        }
    }

    override suspend fun stream(path: String, millis: Long): CallResult = withContext(Dispatchers.IO) {
        request(path, accept = "text/event-stream", readTimeout = millis.toInt()) { connection ->
            val code = connection.responseCode
            if (code !in 200..299) {
                return@request answer(code, connection.errorStream)
            }
            val deadline = System.currentTimeMillis() + millis
            val lines = StringBuilder()
            val reader = connection.inputStream.bufferedReader()
            try {
                while (System.currentTimeMillis() < deadline && lines.length < MAX_STREAM_CHARS) {
                    val line = reader.readLine() ?: break
                    lines.append(line).append('\n')
                }
            } catch (e: SocketTimeoutException) {
                // Nothing more came before the time ran out: what was read is the answer.
            }
            CallResult(code, lines.toString())
        }
    }

    override suspend fun listen(path: String, onOpen: () -> Unit, onEvent: (String) -> Unit) {
        val open = AtomicReference<HttpURLConnection?>()
        // The read blocks; closing the connection is the only way to stop it, so it runs outside
        // this coroutine and is closed here when the listening is cancelled.
        val reader = CoroutineScope(Dispatchers.IO).async {
            try {
                val connection = URL(ClaudeAi.BASE + path).openConnection() as HttpURLConnection
                open.set(connection)
                try {
                    connection.connectTimeout = 10_000
                    connection.readTimeout = STREAM_READ_TIMEOUT_MS
                    connection.instanceFollowRedirects = false
                    ClaudeAi.headers(sessionKey, organization, "text/event-stream").forEach { (name, value) -> connection.setRequestProperty(name, value) }
                    connection.setRequestProperty("User-Agent", "Clauder/${BuildConfig.VERSION_NAME} (Android)")
                    if (connection.responseCode !in 200..299) return@async
                    onOpen()
                    val lines = connection.inputStream.bufferedReader()
                    while (true) {
                        // Only an event's name is read, so a long line (a tool's result) is cut short.
                        val line = BoundedText.line(lines, MAX_STREAM_CHARS) ?: break
                        LiveStreams.eventName(line)?.let(onEvent)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: IOException) {
                // Dropped or silent too long: the caller opens it again.
            } catch (e: IllegalArgumentException) {
                // A sign-in that can't be sent as a header (damaged): nothing to listen to.
            }
        }
        try {
            reader.await()
        } finally {
            if (!reader.isCompleted) {
                open.get()?.disconnect()
                reader.cancel()
            }
        }
    }

    private fun request(path: String, accept: String, readTimeout: Int, read: (HttpURLConnection) -> CallResult): CallResult = try {
        val connection = URL(ClaudeAi.BASE + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = readTimeout
            connection.instanceFollowRedirects = false
            ClaudeAi.headers(sessionKey, organization, accept).forEach { (name, value) -> connection.setRequestProperty(name, value) }
            connection.setRequestProperty("User-Agent", "Clauder/${BuildConfig.VERSION_NAME} (Android)")
            read(connection)
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        CallResult(error = e.javaClass.simpleName)
    } catch (e: IllegalArgumentException) {
        // A sign-in or id that can't be sent as a header (damaged): a failed call, not a crash.
        CallResult(error = e.javaClass.simpleName)
    }

    private fun answer(code: Int, stream: java.io.InputStream?): CallResult {
        val body = stream?.bufferedReader()?.use { BoundedText.read(it, MAX_BODY_CHARS) ?: return CallResult(error = CallResult.TOO_LARGE) }
        return CallResult(code, body.orEmpty())
    }

    private companion object {
        /** No list Clauder reads comes near this; more is not held in memory but counts as a failed call. */
        const val MAX_BODY_CHARS = 8_000_000

        const val MAX_STREAM_CHARS = 200_000

        /** A stream with nothing at all for this long counts as dropped. */
        const val STREAM_READ_TIMEOUT_MS = 120_000
    }
}
