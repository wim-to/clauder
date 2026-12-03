package to.wim.clauder.notes

import org.json.JSONException
import org.json.JSONObject

/**
 * Keeps each project's notes file in step with the notes on the phone. Which file went up last is
 * remembered per project (on this phone only), so an unchanged file is not sent again.
 */
object NotesSync {

    /** How a project's file stands: the fingerprint last uploaded, when, and the last problem. */
    data class State(val fingerprint: String? = null, val syncedMillis: Long = 0, val problem: String? = null)

    /** A file to upload. */
    data class Upload(val projectId: String, val text: String, val fingerprint: String)

    /**
     * The files that differ from what was last uploaded: one per project with notes, and one (saying
     * there are none) for a project whose last note was deleted or moved away.
     */
    fun plan(notes: List<Note>, names: Map<String, String>, states: Map<String, State>): List<Upload> {
        val ids = Notes.projectIds(notes) + states.filterValues { it.fingerprint != null }.keys
        return ids.sorted().mapNotNull { id ->
            val own = notes.filter { it.projectId == id }
            val name = names[id] ?: own.firstNotNullOfOrNull { it.projectName } ?: ""
            val text = NotesFile.markdown(name, own)
            val fingerprint = NotesFile.fingerprint(text)
            if (states[id]?.fingerprint == fingerprint) null else Upload(id, text, fingerprint)
        }
    }

    /** Where a project's file stands, as the Notes tab shows it. */
    sealed interface Status {
        /** The file holds the notes as they are now. */
        data object Current : Status

        /** The notes changed; the file follows in a moment. */
        data object Pending : Status

        /** The last upload failed; the next change or app start tries again. */
        data class Failed(val problem: String) : Status
    }

    /** The status of every project in [plan]'s view of [notes]. */
    fun statuses(notes: List<Note>, names: Map<String, String>, states: Map<String, State>): Map<String, Status> {
        val waiting = plan(notes, names, states).map { it.projectId }.toSet()
        return Notes.projectIds(notes).associateWith { id ->
            val problem = states[id]?.problem
            when {
                id !in waiting -> Status.Current
                problem != null -> Status.Failed(problem)
                else -> Status.Pending
            }
        }
    }

    /** [states] after an upload of [upload]: on success its fingerprint, otherwise the problem. */
    fun after(states: Map<String, State>, upload: Upload, ok: Boolean, problem: String?, nowMillis: Long): Map<String, State> {
        val before = states[upload.projectId] ?: State()
        val now = if (ok) State(upload.fingerprint, nowMillis, null) else before.copy(problem = problem ?: "failed")
        return states + (upload.projectId to now)
    }

    fun toJson(states: Map<String, State>): String = JSONObject().apply {
        states.forEach { (id, s) ->
            put(
                id,
                JSONObject()
                    .put("fingerprint", s.fingerprint ?: JSONObject.NULL)
                    .put("synced", s.syncedMillis)
                    .put("problem", s.problem ?: JSONObject.NULL),
            )
        }
    }.toString()

    fun fromJson(json: String?): Map<String, State> {
        if (json.isNullOrBlank()) return emptyMap()
        val o = try {
            JSONObject(json)
        } catch (e: JSONException) {
            return emptyMap()
        }
        return o.keys().asSequence().mapNotNull { id ->
            val s = o.optJSONObject(id) ?: return@mapNotNull null
            id to State(
                fingerprint = if (s.isNull("fingerprint")) null else s.optString("fingerprint").takeIf { it.isNotBlank() },
                syncedMillis = s.optLong("synced"),
                problem = if (s.isNull("problem")) null else s.optString("problem").takeIf { it.isNotBlank() },
            )
        }.toMap()
    }
}
