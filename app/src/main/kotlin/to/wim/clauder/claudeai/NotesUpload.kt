package to.wim.clauder.claudeai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import to.wim.clauder.notes.NotesFile

/**
 * Puts a project's notes file in its claude.ai project files, the way the Claude app's own Files
 * page writes a file (request shapes from the app, claude-1.261120.19):
 *
 * 1. POST files:beginUpload `{"count":1}` → `{filesystem_id, filestore_jwt, upload_paths[]}`
 * 2. POST the file store's createFile (Bearer filestore_jwt), multipart: `params`
 *    `{filesystem_id, path, media_type, overwrite_existing}`, then the file
 * 3. POST files:write `{"files":[{"path", "staged_upload_path"}]}` → `{results[{path, entry, error_reason}]}`
 *
 * Every thread in the project then finds it in `/mnt/project-files/`.
 */
object NotesUpload {

    /** What beginUpload handed out: where to stage the file, and the token for the file store. */
    data class Grant(val filesystemId: String, val token: String, val path: String)

    /** How one upload went: done, or the step that failed and what claude.ai said. */
    data class Outcome(val ok: Boolean, val problem: String? = null)

    fun beginBody(): String = JSONObject().put("count", 1).toString()

    fun grant(body: String): Grant? = try {
        val o = JSONObject(body)
        val paths = o.optJSONArray("upload_paths")
        val path = paths?.optString(0)?.takeIf { it.isNotBlank() }
        val id = o.optString("filesystem_id").takeIf { it.isNotBlank() }
        val token = o.optString("filestore_jwt").takeIf { it.isNotBlank() }
        if (path != null && id != null && token != null) Grant(id, token, path) else null
    } catch (e: JSONException) {
        null
    }

    fun createParams(grant: Grant, mediaType: String): String = JSONObject()
        .put("filesystem_id", grant.filesystemId)
        .put("path", grant.path)
        .put("media_type", mediaType)
        .put("overwrite_existing", true)
        .toString()

    fun writeBody(path: String, stagedPath: String): String = JSONObject()
        .put("files", JSONArray().put(JSONObject().put("path", path).put("staged_upload_path", stagedPath)))
        .toString()

    /** The error files:write gave for [path], or null when it wrote it. */
    fun writeProblem(body: String, path: String): String? = try {
        val results = JSONObject(body).optJSONArray("results") ?: return null
        (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .firstOrNull { it.optString("path") == path }
            ?.let { r -> if (r.isNull("error_reason")) null else r.optString("error_reason").takeIf { it.isNotBlank() } }
    } catch (e: JSONException) {
        null
    }

    /** Uploads [text] as the notes file of project [channelId]. */
    suspend fun upload(calls: ClaudeAiCalls, channelId: String, text: String): Outcome {
        val begin = calls.post(ClaudeAi.Paths.beginFileUpload(channelId), beginBody())
        if (!begin.ok) return failed("beginUpload", begin)
        val grant = grant(begin.body) ?: return Outcome(false, "beginUpload: unexpected answer")
        val stored = calls.createFile(
            ClaudeAi.Paths.CREATE_FILE,
            grant.token,
            createParams(grant, NotesFile.MEDIA_TYPE),
            NotesFile.PATH,
            NotesFile.MEDIA_TYPE,
            text.toByteArray(),
        )
        if (!stored.ok) return failed("createFile", stored)
        val write = calls.post(ClaudeAi.Paths.writeFiles(channelId), writeBody(NotesFile.PATH, grant.path))
        if (!write.ok) return failed("files:write", write)
        return writeProblem(write.body, NotesFile.PATH)?.let { Outcome(false, "files:write: $it") } ?: Outcome(true)
    }

    private fun failed(step: String, result: CallResult): Outcome {
        val what = result.error ?: "HTTP ${result.code}"
        val said = ErrorText.of(result.body)
        return Outcome(false, listOfNotNull("$step: $what", said).joinToString(", "))
    }

    /** claude.ai's own error message, short enough for one line. */
    private object ErrorText {
        fun of(body: String): String? = try {
            val o = JSONObject(body)
            val error = o.optJSONObject("error")
            (error?.optString("message") ?: o.optString("message")).takeIf { it.isNotBlank() }?.take(120)
        } catch (e: JSONException) {
            null
        }
    }
}

/** A multipart/form-data body with a JSON `params` part and one file part. */
object Multipart {
    fun body(boundary: String, params: String, fileName: String, mediaType: String, bytes: ByteArray): ByteArray {
        val head = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"params\"\r\n")
            append("Content-Type: application/json\r\n\r\n")
            append(params).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"file\"; filename=\"").append(fileName.replace("\"", "")).append("\"\r\n")
            append("Content-Type: ").append(mediaType).append("\r\n\r\n")
        }.toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        return head + bytes + tail
    }
}
