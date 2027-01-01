package uz.lifeos.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uz.lifeos.app.LifeOsApp
import uz.lifeos.app.data.db.AppMetaEntity
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.widget.WidgetUpdater
import uz.lifeos.engine.salary.PeriodStatus
import java.util.concurrent.TimeUnit

/**
 * Fon ishlari (18.4): hammasi idempotent. Watchdog ilova ochilganda kechikkan ishni darhol bajaradi
 * (OEM batareya menejerlari WorkManager'ni o'ldirishi mumkin — 27-bo'lim).
 */
object Scheduler {
    private const val DAILY = "lifeos-daily"
    private const val FORGOT = "lifeos-forgot"
    const val META_LAST_DAILY = "lastRun:daily"

    fun ensurePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<DailyWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Oxirgi kunlik ish 24 soatdan eski bo'lsa — hozir bajarish. */
    suspend fun watchdog(context: Context, c: AppContainer) {
        val last = c.db.meta().get(META_LAST_DAILY)?.toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - last > 24 * 3_600_000L) {
            WorkManager.getInstance(context).enqueueUniqueWork("$DAILY-now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<DailyWorker>().build())
        }
    }

    /**
     * Faoliyat boshlanganda `maxExpectedMinutes` dan keyin bitta "Hali davom etyaptimi?" eslatmasi.
     * [extend] — "Ha, davom" bosilganda chegara ×1.5.
     */
    suspend fun scheduleForgottenTimer(context: Context, c: AppContainer, extend: Boolean = false) {
        val wm = WorkManager.getInstance(context)
        val running = c.time.running()
        if (running == null) { wm.cancelUniqueWork(FORGOT); return }
        val activity = c.time.activity(running.activityId) ?: return
        val now = System.currentTimeMillis()
        val limitMs = activity.maxExpectedMinutes * 60_000L
        val delay = if (extend) limitMs / 2 else (running.startMs + limitMs - now).coerceAtLeast(60_000L)
        val req = OneTimeWorkRequestBuilder<ForgottenTimerWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("startMs" to running.startMs))
            .build()
        wm.enqueueUniqueWork(FORGOT, ExistingWorkPolicy.REPLACE, req)
    }
}

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = LifeOsApp.container(applicationContext)
        return try {
            c.salary.ensurePeriods()
            c.salary.generateAccruals { c.time.workMinutes(it) }
            notifySalaryIfDue(c)
            notifyDebtDue(c)
            c.backup.autoBackup()
            c.db.meta().pruneDiagnostics(System.currentTimeMillis() - 90L * 24 * 3_600_000L)
            c.db.meta().put(AppMetaEntity(Scheduler.META_LAST_DAILY, System.currentTimeMillis().toString()))
            WidgetUpdater.updateAll(applicationContext)
            Notifications.refreshOngoing(applicationContext, c)
            Result.success()
        } catch (e: Exception) {
            (applicationContext as LifeOsApp).logDiag("daily", e)
            Result.retry()
        }
    }

    /** Qaytarish kuni kelgan qarzlar: har muddat uchun bir marta. */
    private suspend fun notifyDebtDue(c: AppContainer) {
        val today = c.clock.today()
        val fresh = c.debts.observePersons().first().filter { it.netMinor != 0L && it.due != null && !it.due.isAfter(today) }
            .filter { c.db.meta().get("notified:debt:${it.personId}:${it.currency}:${it.due}") == null }
        if (fresh.isEmpty()) return
        Notifications.showDebtDue(applicationContext, fresh)
        fresh.forEach { c.db.meta().put(AppMetaEntity("notified:debt:${it.personId}:${it.currency}:${it.due}", "1")) }
    }

    /** Maosh kuni kelgan, lekin to'liq olinmagan davr — bildirishnoma (kuniga bir marta). */
    private suspend fun notifySalaryIfDue(c: AppContainer) {
        val today = c.clock.today().toString()
        val key = "notified:salary:$today"
        if (c.db.meta().get(key) != null) return
        val views = c.salary.observePeriodViews().first()
        val due = views.firstOrNull { it.summary.status == PeriodStatus.DUE || it.summary.status == PeriodStatus.OVERDUE ||
            (it.summary.status == PeriodStatus.PARTIAL && it.period.dueLocalDate <= today) } ?: return
        val hasAccount = c.ledger.activeAccounts().any { it.currency == due.employer.currency }
        Notifications.showSalaryDue(applicationContext, due.period.id, due.employer.name, due.summary.outstandingMinor, due.employer.currency, hasAccount)
        c.db.meta().put(AppMetaEntity(key, "1"))
    }
}

class ForgottenTimerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = LifeOsApp.container(applicationContext)
        val startMs = inputData.getLong("startMs", 0L)
        val running = c.time.running() ?: return Result.success()
        if (running.startMs != startMs) return Result.success()
        Notifications.showForgotten(applicationContext, c)
        return Result.success()
    }
}

/**
 * Qayta yuklash / yangilanish / vaqt o'zgarishi: bildirishnoma, widget va rejalarni tiklash (T12, T19, 27).
 * RUNNING faoliyat xotirada emas — DB'dagi oxirgi hodisadan tiklanadi.
 */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)) return
        val app = context.applicationContext as LifeOsApp
        val pending = goAsync()
        app.container.appScope.launch {
            try {
                Scheduler.ensurePeriodic(context)
                Notifications.refreshOngoing(context, app.container)
                Scheduler.scheduleForgottenTimer(context, app.container)
                WidgetUpdater.updateAll(context)
            } catch (e: Exception) {
                app.logDiag("system", e)
            } finally {
                pending.finish()
            }
        }
    }
}
