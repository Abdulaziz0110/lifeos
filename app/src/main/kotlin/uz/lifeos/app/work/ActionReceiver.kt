package uz.lifeos.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.lifeos.app.LifeOsApp
import uz.lifeos.app.R
import uz.lifeos.app.data.repo.SalaryResult
import uz.lifeos.app.data.repo.StopResult
import uz.lifeos.app.domain.TxType

/**
 * Bildirishnoma va widget tugmalari (ilovani ochmasdan, REQ-WGT-01). Ichki: exported=false.
 * Noaniq holat (masalan STOP, lekin hech narsa ishlamayapti) jimgina yutilmaydi — foydalanuvchiga xabar (15.5).
 */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STOP = "uz.lifeos.app.action.STOP"
        const val ACTION_PAUSE = "uz.lifeos.app.action.PAUSE"
        const val ACTION_START = "uz.lifeos.app.action.START"
        const val ACTION_TOGGLE_WORK = "uz.lifeos.app.action.TOGGLE_WORK"
        const val ACTION_FORGOT_CONTINUE = "uz.lifeos.app.action.FORGOT_CONTINUE"
        const val ACTION_SALARY_FULL = "uz.lifeos.app.action.SALARY_FULL"
        const val ACTION_UNDO_TX = "uz.lifeos.app.action.UNDO_TX"
        const val ACTION_PRESET = "uz.lifeos.app.action.PRESET"
        const val EXTRA_PRESET = "presetId"
        private val lastTap = java.util.concurrent.ConcurrentHashMap<Long, Long>()
        const val EXTRA_TX = "txId"
        const val EXTRA_ACTIVITY = "activityId"
        const val EXTRA_PERIOD = "periodId"
        const val EXTRA_DISMISS = "dismissId"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as LifeOsApp
        val c = app.container
        val pending = goAsync()
        c.appScope.launch {
            try {
                intent.getIntExtra(EXTRA_DISMISS, 0).takeIf { it != 0 }?.let { NotificationManagerCompat.from(context).cancel(it) }
                when (intent.action) {
                    ACTION_STOP -> handleStop(context, c.time.stop(null, "NOTIF"))
                    ACTION_PAUSE -> c.time.pauseOrResume("NOTIF")
                    ACTION_START -> {
                        val id = intent.getLongExtra(EXTRA_ACTIVITY, 0L)
                        if (id > 0) c.time.start(id, "WIDGET")
                    }
                    ACTION_TOGGLE_WORK -> {
                        val work = c.time.activityByKey("work")
                        val running = c.time.running()
                        if (running != null && (work == null || running.activityId == work.id)) handleStop(context, c.time.stop(null, "WIDGET"))
                        else if (work != null) c.time.start(work.id, "WIDGET")
                    }
                    ACTION_PRESET -> {
                        // Tezkor tugma: bir bosishda yoziladi, 10 soniya «Bekor qilish» turadi; ikki marta bosilib ketishdan himoya
                        val id = intent.getLongExtra(EXTRA_PRESET, 0L)
                        val now = System.currentTimeMillis()
                        val prev = lastTap.put(id, now)
                        val p = c.db.meta().preset(id)
                        if (p != null && (prev == null || now - prev >= 1500)) {
                            val type = if (p.type == TxType.INCOME.name) TxType.INCOME else TxType.EXPENSE
                            val txId = c.ledger.record(type, p.accountId, p.amountMinor, p.categoryId, note = p.name)
                            toast(context, R.string.saved)
                            Notifications.showRecordedWithUndo(context, txId, p.name)
                        }
                    }
                    ACTION_UNDO_TX -> {
                        val txId = intent.getLongExtra(EXTRA_TX, 0L)
                        if (txId > 0) { c.ledger.void(txId, "undo"); toast(context, R.string.undone) }
                    }
                    ACTION_FORGOT_CONTINUE -> {
                        NotificationManagerCompat.from(context).cancel(Notifications.ID_FORGOT)
                        Scheduler.scheduleForgottenTimer(context, c, extend = true)
                    }
                    ACTION_SALARY_FULL -> {
                        val periodId = intent.getLongExtra(EXTRA_PERIOD, 0L)
                        val period = c.db.salary().period(periodId)
                        val employer = period?.let { c.db.salary().employer(it.employerId) }
                        val sameCurrency = c.ledger.activeAccounts().filter { it.currency == employer?.currency }
                        val preferred = listOf(employer?.defaultAccountId, c.settings.current().defaultAccountId)
                        val accountId = preferred.firstNotNullOfOrNull { id -> sameCurrency.firstOrNull { it.id == id }?.id }
                            ?: sameCurrency.firstOrNull()?.id
                        NotificationManagerCompat.from(context).cancel(Notifications.ID_SALARY)
                        if (periodId > 0 && accountId != null) {
                            val r = c.salary.confirmFull(periodId, accountId)
                            val msg = when (r) {
                                is SalaryResult.Recorded -> R.string.salary_recorded
                                SalaryResult.AlreadyRecorded -> R.string.salary_already
                                SalaryResult.NothingOutstanding -> R.string.salary_nothing
                            }
                            toast(context, msg)
                        }
                    }
                }
            } catch (e: Exception) {
                app.logDiag("action", e)
                toast(context, R.string.err_generic)
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * Fon receiver'dan Activity ochish Android 12+ da cheklangan, shuning uchun noaniq STOP
     * (poyga holati: tugma bosilganda faoliyat allaqachon to'xtagan) — qisqa xabar; hech narsa yozilmaydi.
     */
    private suspend fun handleStop(context: Context, r: StopResult) {
        if (r is StopResult.Ambiguous) toast(context, R.string.time_nothing_running)
    }

    private suspend fun toast(context: Context, res: Int) = withContext(Dispatchers.Main) {
        Toast.makeText(context, res, Toast.LENGTH_SHORT).show()
    }
}
