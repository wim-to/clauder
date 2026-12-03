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
import to.wim.clauder.tasks.Summary

/**
 * Read-only counts for the Assistant app's widget (see [SharedStatus]). Only apps signed with
 * Clauder's own key can read it (the READ_STATUS permission is a signature permission).
 */
class StatusProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val app = context?.applicationContext as ClauderApp
        val status = runBlocking { current(app) }
        return MatrixCursor(SharedStatus.COLUMNS, 1).apply {
            addRow(status.row())
            setNotificationUri(app.contentResolver, uri(app))
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private var lastSent: SharedStatus? = null

        fun uri(context: Context): Uri = Uri.parse("content://${context.packageName}.status/status")

        private suspend fun current(app: ClauderApp): SharedStatus =
            SharedStatus.of(Summary.from(app.board(), app.store.muted.first(), System.currentTimeMillis()))

        /** Tells the Assistant app when the counts changed, so its widget reads them again. */
        suspend fun changed(app: ClauderApp) {
            val status = current(app)
            if (status == lastSent) return
            lastSent = status
            app.contentResolver.notifyChange(uri(app), null)
            app.sendBroadcast(Intent(SharedStatus.ACTION_CHANGED).setPackage(SharedStatus.ASSISTANT_PACKAGE))
        }
    }
}
