package uz.lifeos.app

import android.app.Application
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import uz.lifeos.app.data.Seeder
import uz.lifeos.app.data.db.DiagnosticsLogEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.repo.DomainEvent
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.di.StartupState
import uz.lifeos.app.work.Notifications
import uz.lifeos.app.work.Scheduler
import uz.lifeos.app.widget.WidgetUpdater
import java.io.File

class LifeOsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        installCrashMarker()
        Notifications.createChannels(this)
        container.appScope.launch(Dispatchers.IO) { startup() }
    }

    private suspend fun startup() {
        when (val guard = LifeOsDatabase.preOpenCheck(this)) {
            is LifeOsDatabase.Guard.Newer -> {
                container.startup.value = StartupState.DB_NEWER
                return
            }
            is LifeOsDatabase.Guard.Unreadable -> Log.w(TAG, "pre-open: ${guard.reason}")
            LifeOsDatabase.Guard.Ok -> Unit
        }
        try {
            Seeder.seedIfEmpty(this, container.db)
            container.startup.value = StartupState.READY
            container.salary.ensurePeriods()
            container.salary.generateAccruals { container.time.workMinutes(it) }
            if (container.backup.restoreWasInterrupted()) {
                // DB tranzaksiyasi atomik — yarim holat yo'q; faqat belgini tozalaymiz va projection'ni qayta quramiz
                container.time.rebuild()
                container.backup.clearInterruptedFlag()
            }
            Scheduler.ensurePeriodic(this)
            Scheduler.watchdog(this, container)
            startEffects()
            WidgetUpdater.updateAll(this)
            Notifications.refreshOngoing(this, container)
        } catch (e: Exception) {
            logDiag("startup", e)
            if (container.startup.value == StartupState.CHECKING) container.startup.value = StartupState.READY
        }
    }

    /** Domain hodisalari → widget, bildirishnoma, yo'lkira (4.3 integratsiya oqimlari). */
    @OptIn(FlowPreview::class)
    private fun startEffects() {
        val c = container
        c.appScope.launch {
            c.events.events.collect { e ->
                try {
                    when (e) {
                        is DomainEvent.TimeChanged -> {
                            Notifications.refreshOngoing(this@LifeOsApp, c)
                            Scheduler.scheduleForgottenTimer(this@LifeOsApp, c)
                        }
                        is DomainEvent.SessionClosed -> c.salary.generateAccruals { c.time.workMinutes(it) }
                        DomainEvent.DataRestored -> {
                            c.salary.ensurePeriods()
                            Notifications.refreshOngoing(this@LifeOsApp, c)
                        }
                        else -> Unit
                    }
                } catch (ex: Exception) {
                    logDiag("effects", ex)
                }
            }
        }
        c.appScope.launch {
            c.events.events.debounce(500).collect {
                try { WidgetUpdater.updateAll(this@LifeOsApp) } catch (ex: Exception) { logDiag("widgets", ex) }
            }
        }
    }

    /** Mahalliy diagnostika: summa/ism yozilmaydi — faqat istisno turi va joyi. */
    fun logDiag(tag: String, e: Throwable) {
        Log.w(TAG, tag, e)
        container.appScope.launch(Dispatchers.IO) {
            try {
                container.db.meta().diag(
                    DiagnosticsLogEntity(level = "W", tag = tag, message = e.javaClass.simpleName,
                        stack = e.stackTrace.take(6).joinToString("\n"), atMs = System.currentTimeMillis())
                )
            } catch (_: Exception) {
            }
        }
    }

    /** Kutilmagan yopilish belgisi (18.5): keyingi ishga tushishda xabar ko'rsatiladi. */
    private fun installCrashMarker() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { File(filesDir, CRASH_MARKER).writeText(e.javaClass.simpleName) } catch (_: Exception) {}
            previous?.uncaughtException(t, e)
        }
    }

    fun consumeCrashMarker(): Boolean {
        val f = File(filesDir, CRASH_MARKER)
        return if (f.exists()) { f.delete(); true } else false
    }

    companion object {
        private const val TAG = "LifeOS"
        private const val CRASH_MARKER = "crashed_last_time"

        fun container(context: Context): AppContainer = (context.applicationContext as LifeOsApp).container
    }
}
