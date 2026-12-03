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
            CallResult(connection.responseCode, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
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
            CallResult(connection.responseCode, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        }
    }

    override suspend fun createFile(path: String, token: String, params: String, fileName: String, mediaType: String, bytes: ByteArray): CallResult =
        withContext(Dispatchers.IO) {
            try {
                val connection = URL(ClaudeAi.BASE + path).openConnection() as HttpURLConnection
                try {
                    val boundary = "clauder" + System.nanoTime()
                    connection.connectTimeout = 10_000
                    connection.readTimeout = 30_000
                    connection.instanceFollowRedirects = false
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    // The file store takes the upload token, not the sign-in cookie.
                    connection.setRequestProperty("Authorization", "Bearer $token")
                    organization?.let { connection.setRequestProperty("X-Organization-Uuid", it) }
                    connection.setRequestProperty("Accept", "application/json")
                    connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    connection.setRequestProperty("User-Agent", "Clauder/${BuildConfig.VERSION_NAME} (Android)")
                    connection.outputStream.use { out ->
                        out.write(Multipart.body(boundary, params, fileName, mediaType, bytes))
                    }
                    val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                    CallResult(connection.responseCode, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
                } finally {
                    connection.disconnect()
                }
            } catch (e: IOException) {
                CallResult(error = e.javaClass.simpleName)
            }
        }

    override suspend fun stream(path: String, millis: Long): CallResult = withContext(Dispatchers.IO) {
        request(path, accept = "text/event-stream", readTimeout = millis.toInt()) { connection ->
            val code = connection.responseCode
            if (code !in 200..299) {
                return@request CallResult(code, connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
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
                        val line = lines.readLine() ?: break
                        LiveStreams.eventName(line)?.let(onEvent)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: IOException) {
                // Dropped or silent too long: the caller opens it again.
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
    }

    private companion object {
        const val MAX_STREAM_CHARS = 200_000

        /** A stream with nothing at all for this long counts as dropped. */
        const val STREAM_READ_TIMEOUT_MS = 120_000
    }
}
