package to.wim.clauder.share

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import to.wim.clauder.ClauderApp
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.tasks.Summary

/**
 * Read-only status for the Assistant app's widget. `content://<applicationId>.status/status` is one
 * row of counts ([SharedStatus]); `content://<applicationId>.status/projects` is one row per project
 * with claude.ai's mark ([SharedProject]). Only apps signed with Clauder's own key can read it (the
 * READ_STATUS permission is a signature permission).
 */
class StatusProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val app = context?.applicationContext as ClauderApp
        val cursor = if (uri.lastPathSegment == PROJECTS) {
            val projects = runBlocking { projects(app) }
            MatrixCursor(SharedProject.COLUMNS, projects.size).apply { projects.forEach { addRow(it.row()) } }
        } else {
            val status = runBlocking { current(app) }
            MatrixCursor(SharedStatus.COLUMNS, 1).apply { addRow(status.row()) }
        }
        // Both paths change together, so the status URI's notification covers both.
        return cursor.apply { setNotificationUri(app.contentResolver, uri(app)) }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val PROJECTS = "projects"
        private var lastSent: Pair<SharedStatus, List<SharedProject>>? = null

        fun uri(context: Context): Uri = Uri.parse("content://${context.packageName}.status/status")

        private suspend fun current(app: ClauderApp): SharedStatus =
            SharedStatus.of(Summary.from(app.board(), app.store.muted.first(), System.currentTimeMillis()))

        /** The Projects screen's rows, from claude.ai's last read (as [ClauderApp.board] reads it). */
        private suspend fun projects(app: ClauderApp): List<SharedProject> =
            SharedProject.all(ProjectOverview.projects(ClaudeAiSync.snapshot.value ?: app.claudeAiLogin.snapshot.first()))

        /** Tells the Assistant app when the counts or a project's mark changed, so its widget reads them again. */
        suspend fun changed(app: ClauderApp) {
            val now = current(app) to projects(app)
            if (now == lastSent) return
            lastSent = now
            app.contentResolver.notifyChange(uri(app), null)
            app.contentResolver.notifyChange(Uri.parse("content://${app.packageName}.status/$PROJECTS"), null)
            app.sendBroadcast(Intent(SharedStatus.ACTION_CHANGED).setPackage(SharedStatus.ASSISTANT_PACKAGE))
        }
    }
}
