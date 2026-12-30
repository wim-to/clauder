package to.wim.clauder.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import to.wim.clauder.ClauderApp
import to.wim.clauder.MainActivity
import to.wim.clauder.R
import to.wim.clauder.claudeai.ClaudeAiSync
import to.wim.clauder.tasks.Summary
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.TileLook

/** The Quick Settings tile: turns Clauder on and off, and says in one line what Claude is doing. A long press opens
 * Clauder (MainActivity's QS_TILE_PREFERENCES), and so does a tap while signed out. */
class ClauderTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val app = application as ClauderApp
        listening?.cancel()
        // Follows changes while Quick Settings is open, so a tap shows at once.
        listening = scope.launch {
            combine(look(app), app.store.muted, ClaudeAiSync.snapshot) { look, muted, _ -> look to muted }.collect { (look, muted) ->
                val summary = Summary.from(app.board(), muted, System.currentTimeMillis())
                val tile = qsTile ?: return@collect
                tile.label = getString(R.string.app_name)
                tile.subtitle = when (look) {
                    TileLook.SignedOut -> getString(R.string.tasks_setup_title)
                    TileLook.Off -> getString(R.string.tile_off)
                    TileLook.On -> TaskNotifier.summaryText(this@ClauderTileService, summary)
                }
                tile.state = if (look.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val app = application as ClauderApp
        scope.launch {
            val look = look(app).first()
            // In the app's scope: Android may drop the tile while claude.ai is read.
            if (look.tapSwitches) app.scope.launch { app.setOn(look != TileLook.On) } else openClauder()
        }
    }

    private fun look(app: ClauderApp): Flow<TileLook> = combine(app.claudeAiLogin.isConnected, app.store.on, TileLook::of).distinctUntilChanged()

    private fun openClauder() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            // The Intent variant is deprecated (it throws on Android 14+), so older phones open
            // Clauder without collapsing the shade first.
            unlockAndRun { startActivity(intent) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Asks the system to redraw the tile after a read, when it is in Quick Settings. */
        fun refresh(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, ClauderTileService::class.java))
            } catch (e: IllegalArgumentException) {
                // The tile isn't added.
            } catch (e: SecurityException) {
                // Not allowed right now, for example while the phone is locked.
            }
        }
    }
}
