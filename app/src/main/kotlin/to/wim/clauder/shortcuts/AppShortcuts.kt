package to.wim.clauder.shortcuts

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import to.wim.clauder.MainActivity
import to.wim.clauder.R
import to.wim.clauder.claudeai.ProjectOverview
import to.wim.clauder.claudeai.RemoteSnapshot
import to.wim.clauder.tasks.ProjectLook
import to.wim.clauder.ui.tasks.glyphIcon
import to.wim.clauder.ui.theme.lightTint

/**
 * The shortcuts on a long press of the app icon: New note, Sessions and the two projects that
 * changed last (see [ShortcutPlan]). They open Clauder's own screens, never the Claude app.
 */
object AppShortcuts {
    // The app's own pair (Clauder's primary container and its text colour), for New note and Sessions.
    private const val APP_CONTAINER = 0xFFF5DED4.toInt()
    private const val APP_CONTENT = 0xFF8A3A1C.toInt()

    /** The intent that opens the screen for [action] in Clauder, for shortcuts and widget buttons. */
    fun intent(context: Context, action: String, projectId: String? = null): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { if (projectId != null) putExtra(AppLaunch.EXTRA_PROJECT, projectId) }

    /** Tells the launcher a shortcut's screen was opened (from the shortcut or a widget button). */
    fun reportUsed(context: Context, launch: AppLaunch) {
        ShortcutManagerCompat.reportShortcutUsed(context, ShortcutPlan.idOf(launch))
    }

    private fun picked(projects: List<ProjectOverview.Project>) =
        ShortcutPlan.projects(projects.map { ShortcutPlan.Candidate(it.id, it.name, it.lastActivityMillis) })

    /** True when the projects that get a shortcut (or their look) differ between two reads. */
    fun changed(before: RemoteSnapshot?, after: RemoteSnapshot?): Boolean {
        fun key(s: RemoteSnapshot?): List<Any> {
            val projects = ProjectOverview.projects(s)
            val looks = projects.associate { it.id to it.look }
            return picked(projects).map { it to looks[it.projectId] }
        }
        return key(before) != key(after)
    }

    /** Sets the shortcuts for the projects in [snapshot], and greys out those of older versions. */
    fun update(context: Context, snapshot: RemoteSnapshot?) {
        val projects = ProjectOverview.projects(snapshot)
        val picked = picked(projects)
        val looks = projects.associate { it.id to it.look }
        // Rank 0 sits next to the icon: New note, then Sessions, then the projects.
        val shortcuts = buildList {
            add(
                shortcut(context, ShortcutPlan.NEW_NOTE, context.getString(R.string.notes_new), R.drawable.ic_edit, APP_CONTAINER, APP_CONTENT)
                    .setIntent(intent(context, AppLaunch.ACTION_NEW_NOTE)).setRank(0).build(),
            )
            add(
                shortcut(context, ShortcutPlan.SESSIONS, context.getString(R.string.nav_sessions), R.drawable.ic_sessions, APP_CONTAINER, APP_CONTENT)
                    .setIntent(intent(context, AppLaunch.ACTION_SESSIONS)).setRank(1).build(),
            )
            picked.forEachIndexed { i, p ->
                val look = looks[p.projectId] ?: ProjectLook.of(null, null)
                val pair = lightTint(look.tint)
                add(
                    shortcut(
                        context,
                        p.id,
                        p.name,
                        glyphIcon(look.glyph),
                        pair?.container?.toArgb() ?: APP_CONTAINER,
                        pair?.content?.toArgb() ?: APP_CONTENT,
                    ).setIntent(intent(context, AppLaunch.ACTION_PROJECT, p.projectId)).setRank(2 + i).build(),
                )
            }
        }
        try {
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).map { it.id }
            val retired = ShortcutPlan.retired(pinned)
            if (retired.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(context, retired, context.getString(R.string.shortcuts_removed))
        } catch (e: IllegalStateException) {
            // The launcher limits how often shortcuts change; the next read tries again.
        } catch (e: IllegalArgumentException) {
            // A shortcut the launcher won't take; leave the ones it has.
        }
    }

    private fun shortcut(context: Context, id: String, label: String, @DrawableRes icon: Int, container: Int, content: Int) =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithAdaptiveBitmap(adaptiveBitmap(context, icon, container, content)))

    /** An adaptive icon: [icon] in [content] on [container], inside the launcher's safe zone. */
    private fun adaptiveBitmap(context: Context, @DrawableRes icon: Int, container: Int, content: Int): Bitmap {
        val size = (108 * context.resources.displayMetrics.density).toInt()
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        canvas.drawColor(container)
        ContextCompat.getDrawable(context, icon)?.mutate()?.let { d ->
            d.setTint(content)
            val glyph = size * 40 / 108
            val start = (size - glyph) / 2
            d.setBounds(start, start, start + glyph, start + glyph)
            d.draw(canvas)
        }
        return bitmap
    }
}
