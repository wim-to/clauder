package to.wim.clauder.claudeai

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesUploadTest {
    private val begin = """{"filesystem_id":"fs1","filestore_jwt":"jwt1","upload_paths":["/staged/u1"],"expires_at":"2026-12-03T13:00:00Z"}"""

    private class Calls(val answers: Map<String, CallResult>) : ClaudeAiCalls {
        override var organization: String? = "org"
        val posts = mutableListOf<Pair<String, String>>()
        var created: List<String>? = null
        override suspend fun get(path: String) = CallResult(404)
        override suspend fun stream(path: String, millis: Long) = CallResult(404)
        override suspend fun post(path: String, json: String): CallResult {
            posts += path to json
            return answers[path] ?: CallResult(200, "{}")
        }
        override suspend fun createFile(path: String, token: String, params: String, fileName: String, mediaType: String, bytes: ByteArray): CallResult {
            created = listOf(path, token, params, fileName, mediaType, String(bytes))
            return answers[path] ?: CallResult(200, "{}")
        }
    }

    @Test
    fun `the grant is read from beginUpload's answer`() {
        assertEquals(NotesUpload.Grant("fs1", "jwt1", "/staged/u1"), NotesUpload.grant(begin))
        assertNull(NotesUpload.grant("""{"filesystem_id":"fs1","upload_paths":[]}"""))
        assertNull(NotesUpload.grant("not json"))
    }

    @Test
    fun `the three calls use the Claude app's own shapes`() = runBlocking {
        val calls = Calls(mapOf("v1/code/channels/chan_c/files:beginUpload" to CallResult(200, begin)))
        val outcome = NotesUpload.upload(calls, "chan_c", "# Notes")
        assertTrue(outcome.ok)
        assertEquals("v1/code/channels/chan_c/files:beginUpload", calls.posts[0].first)
        assertEquals(1, JSONObject(calls.posts[0].second).getInt("count"))
        val created = calls.created!!
        val path = created[0]; val token = created[1]; val params = created[2]
        val fileName = created[3]; val mediaType = created[4]; val text = created[5]
        assertEquals("v1/filestore/fs/createFile", path)
        assertEquals("jwt1", token)
        assertEquals("fs1", JSONObject(params).getString("filesystem_id"))
        assertEquals("/staged/u1", JSONObject(params).getString("path"))
        assertEquals("clauder-notes.md", fileName)
        assertEquals("text/markdown", mediaType)
        assertEquals("# Notes", text)
        val write = JSONObject(calls.posts[1].second).getJSONArray("files").getJSONObject(0)
        assertEquals("v1/code/channels/chan_c/files:write", calls.posts[1].first)
        assertEquals("clauder-notes.md", write.getString("path"))
        assertEquals("/staged/u1", write.getString("staged_upload_path"))
    }

    @Test
    fun `a failing step says which one and what claude ai said`() = runBlocking {
        val calls = Calls(
            mapOf(
                "v1/code/channels/chan_c/files:beginUpload" to CallResult(200, begin),
                "v1/filestore/fs/createFile" to CallResult(400, """{"error":{"message":"missing file part"}}"""),
            ),
        )
        val outcome = NotesUpload.upload(calls, "chan_c", "x")
        assertFalse(outcome.ok)
        assertEquals("createFile: HTTP 400, missing file part", outcome.problem)
        assertEquals(1, calls.posts.size)
    }

    @Test
    fun `an error for the file in files write's results counts as failed`() = runBlocking {
        val calls = Calls(
            mapOf(
                "v1/code/channels/chan_c/files:beginUpload" to CallResult(200, begin),
                "v1/code/channels/chan_c/files:write" to CallResult(200, """{"results":[{"path":"clauder-notes.md","entry":null,"error_reason":"staged_upload_not_found"}]}"""),
            ),
        )
        assertEquals("files:write: staged_upload_not_found", NotesUpload.upload(calls, "chan_c", "x").problem)
        assertNull(NotesUpload.writeProblem("""{"results":[{"path":"clauder-notes.md","entry":{},"error_reason":null}]}""", "clauder-notes.md"))
    }

    @Test
    fun `the multipart body has the params part first and the file second`() {
        val body = String(Multipart.body("B", """{"a":1}""", "clauder-notes.md", "text/markdown", "hi".toByteArray()))
        assertTrue(body.startsWith("--B\r\nContent-Disposition: form-data; name=\"params\"\r\nContent-Type: application/json\r\n\r\n{\"a\":1}\r\n"))
        assertTrue(body.contains("name=\"file\"; filename=\"clauder-notes.md\"\r\nContent-Type: text/markdown\r\n\r\nhi\r\n--B--\r\n"))
    }
}
