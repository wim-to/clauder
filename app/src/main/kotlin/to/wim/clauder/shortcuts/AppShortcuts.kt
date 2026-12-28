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
 * The shortcuts on a long press of the app icon: the whole list and the three projects that changed
 * last (see [ShortcutPlan]), which open it filtered. They open Clauder's own screens, never the Claude app.
 */
object AppShortcuts {
    // The app's own pair (Clauder's primary container and its text colour), for the whole list.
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

    /**
     * Sets the shortcuts for the projects in [snapshot], and greys out those of older versions.
     * Without one (signed out) pinned project shortcuts lose their project's name and are greyed
     * out, until a read lists the project again.
     */
    fun update(context: Context, snapshot: RemoteSnapshot?) {
        val projects = ProjectOverview.projects(snapshot)
        val picked = picked(projects)
        val looks = projects.associate { it.id to it.look }
        // Rank 0 sits next to the icon: the whole list, then the projects.
        fun project(id: String, projectId: String, name: String): ShortcutInfoCompat.Builder {
            val look = looks[projectId] ?: ProjectLook.of(null, null)
            val pair = lightTint(look.tint)
            return shortcut(
                context, id, name, glyphIcon(look.glyph),
                pair?.container?.toArgb() ?: APP_CONTAINER, pair?.content?.toArgb() ?: APP_CONTENT,
            ).setIntent(intent(context, AppLaunch.ACTION_PROJECT, projectId))
        }
        val shortcuts = buildList {
            add(
                shortcut(context, ShortcutPlan.SESSIONS, context.getString(R.string.shortcut_list), R.drawable.ic_sessions, APP_CONTAINER, APP_CONTENT)
                    .setIntent(intent(context, AppLaunch.ACTION_SESSIONS)).setRank(0).build(),
            )
            picked.forEachIndexed { i, p ->
                add(project(p.id, p.projectId, p.name).setRank(1 + i).build())
            }
        }
        try {
            val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).map { it.id }
            val names = projects.associate { it.id to it.name }
            val (known, unknown) = ShortcutPlan.pinnedProjects(pinned).entries.partition { it.value in names }
            // Before the dynamic ones: Android refuses to publish a shortcut that is still disabled.
            if (known.isNotEmpty()) {
                val back = known.map { project(it.key, it.value, names.getValue(it.value)).build() }
                ShortcutManagerCompat.enableShortcuts(context, back)
                ShortcutManagerCompat.updateShortcuts(context, back)
            }
            // Signed out, or another account: only the person can take a pinned shortcut off the
            // home screen, but it no longer names the project.
            if (snapshot == null && unknown.isNotEmpty()) {
                val name = context.getString(R.string.app_name)
                ShortcutManagerCompat.updateShortcuts(context, unknown.map { project(it.key, it.value, name).build() })
                ShortcutManagerCompat.disableShortcuts(context, unknown.map { it.key }, context.getString(R.string.shortcuts_signed_out))
            }
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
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
