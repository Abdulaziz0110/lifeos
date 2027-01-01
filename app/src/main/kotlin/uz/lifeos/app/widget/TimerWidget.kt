package uz.lifeos.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.lifeos.app.LifeOsApp
import uz.lifeos.app.MainActivity
import uz.lifeos.app.R
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.work.ActionReceiver
import uz.lifeos.app.work.Notifications

/**
 * W4 — Joriy faoliyat (klassik RemoteViews + Chronometer): har soniya yangilash kerak emas (15.3).
 */
class TimerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        LifeOsApp.container(context).appScope.launch {
            try { WidgetUpdater.updateTimer(context) } finally { pending.finish() }
        }
    }
}

object WidgetUpdater {
    suspend fun updateAll(context: Context) {
        MoneyWidgets.updateAll(context)
        updateTimer(context)
        TileService.requestListeningState(context, ComponentName(context, WorkTileService::class.java))
    }

    suspend fun updateTimer(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, TimerWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val c = LifeOsApp.container(context)
        val running = c.time.running()
        val views = RemoteViews(context.packageName, R.layout.widget_timer)
        val openApp = android.app.PendingIntent.getActivity(
            context, 100, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "time"),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_root, openApp)
        if (running == null) {
            views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_idle))
            views.setChronometer(R.id.widget_chrono, SystemClock.elapsedRealtime(), null, false)
            views.setTextViewText(R.id.widget_button, context.getString(R.string.widget_work_start))
            views.setInt(R.id.widget_button, "setBackgroundResource", R.drawable.widget_btn_green)
            views.setOnClickPendingIntent(R.id.widget_button, Notifications.action(context, ActionReceiver.ACTION_TOGGLE_WORK, 101))
        } else {
            val now = System.currentTimeMillis()
            val effective = TimeRepository.effectiveMs(running, now)
            val paused = TimeRepository.pausedSince(running) != null
            val name = c.time.activity(running.activityId)?.name ?: ""
            views.setTextViewText(R.id.widget_title, if (paused) context.getString(R.string.widget_paused, name) else name)
            views.setChronometer(R.id.widget_chrono, SystemClock.elapsedRealtime() - effective, null, !paused)
            views.setTextViewText(R.id.widget_button, context.getString(R.string.action_stop))
            views.setInt(R.id.widget_button, "setBackgroundResource", R.drawable.widget_btn_red)
            views.setOnClickPendingIntent(R.id.widget_button, Notifications.action(context, ActionReceiver.ACTION_STOP, 102))
        }
        manager.updateAppWidget(ids, views)
    }
}

/** Quick Settings: "Ish" toggle (holat DB'dagi oxirgi hodisadan). */
class WorkTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val c = LifeOsApp.container(this)
        c.appScope.launch {
            val work = c.time.activityByKey("work")
            val running = c.time.running()
            val active = running != null && work != null && running.activityId == work.id
            withContext(Dispatchers.Main) {
                qsTile?.let { t ->
                    t.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    t.label = getString(R.string.tile_work)
                    t.updateTile()
                }
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val c = LifeOsApp.container(this)
        c.appScope.launch {
            try {
                val work = c.time.activityByKey("work") ?: return@launch
                val running = c.time.running()
                if (running != null && running.activityId == work.id) c.time.stop(work.id, "TILE") else c.time.start(work.id, "TILE")
                withContext(Dispatchers.Main) {
                    qsTile?.let { t ->
                        t.state = if (running != null && running.activityId == work.id) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
                        t.updateTile()
                    }
                }
            } catch (e: Exception) {
                (application as LifeOsApp).logDiag("tile", e)
            }
        }
    }
}
