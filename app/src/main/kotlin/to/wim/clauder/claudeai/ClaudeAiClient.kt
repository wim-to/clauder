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

    override suspend fun awaitEvent(path: String, millis: Long): StreamWait {
        val open = AtomicReference<HttpURLConnection?>()
        // The read blocks; closing the connection is the only way to stop it early, so it runs
        // outside this coroutine and is closed here when the wait is cancelled.
        val reader = CoroutineScope(Dispatchers.IO).async {
            try {
                val connection = URL(ClaudeAi.BASE + path).openConnection() as HttpURLConnection
                open.set(connection)
                try {
                    connection.connectTimeout = 10_000
                    connection.readTimeout = millis.toInt()
                    connection.instanceFollowRedirects = false
                    ClaudeAi.headers(sessionKey, organization, "text/event-stream").forEach { (name, value) -> connection.setRequestProperty(name, value) }
                    connection.setRequestProperty("User-Agent", "Clauder/${BuildConfig.VERSION_NAME} (Android)")
                    if (connection.responseCode !in 200..299) return@async StreamWait.Failed
                    val opened = System.currentTimeMillis()
                    val deadline = opened + millis
                    val lines = connection.inputStream.bufferedReader()
                    while (System.currentTimeMillis() < deadline) {
                        val line = lines.readLine() ?: return@async StreamWait.Failed
                        if (System.currentTimeMillis() - opened >= LiveStreams.SETTLE_MS && LiveStreams.isChange(line)) {
                            return@async StreamWait.Changed
                        }
                    }
                    StreamWait.Quiet
                } finally {
                    connection.disconnect()
                }
            } catch (e: SocketTimeoutException) {
                StreamWait.Quiet
            } catch (e: IOException) {
                StreamWait.Failed
            }
        }
        try {
            return reader.await()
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
    }
}
