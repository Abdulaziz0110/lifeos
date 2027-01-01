package uz.lifeos.app.work

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import uz.lifeos.app.MainActivity
import uz.lifeos.app.R
import uz.lifeos.app.data.repo.PersonDebt
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.di.AppContainer
import uz.lifeos.engine.money.MoneyFormat

/**
 * Bildirishnomalar (F27): har biri amalli. Qulf ekranida summa ko'rinmaydi (VISIBILITY_PRIVATE).
 * Ruxsat rad etilgan bo'lsa — hech narsa qilinmaydi (ilova ichidagi ma'lumot saqlanadi, T15).
 */
object Notifications {
    const val CH_ACTIVITY = "activity"
    const val CH_REMINDERS = "reminders"
    const val ID_ONGOING = 1001
    const val ID_FORGOT = 1002
    const val ID_SALARY = 1003

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_ACTIVITY, context.getString(R.string.ch_activity), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDERS, context.getString(R.string.ch_reminders), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun openApp(context: Context, request: Int): PendingIntent =
        PendingIntent.getActivity(
            context, request,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun action(context: Context, action: String, request: Int, extras: (Intent) -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(
            context, request,
            Intent(context, ActionReceiver::class.java).setAction(action).also(extras),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Ishlab turgan faoliyat uchun doimiy bildirishnoma (FGS emas, chronometer bilan). */
    @SuppressLint("MissingPermission") // canPost() oldindan tekshiradi
    suspend fun refreshOngoing(context: Context, c: AppContainer) {
        val nm = NotificationManagerCompat.from(context)
        val running = c.time.running()
        val enabled = c.settings.current().ongoingNotification
        if (running == null || !enabled || !canPost(context)) {
            nm.cancel(ID_ONGOING); return
        }
        val activity = c.time.activity(running.activityId)
        val paused = TimeRepository.pausedSince(running) != null
        val effectiveStart = System.currentTimeMillis() - TimeRepository.effectiveMs(running, System.currentTimeMillis())
        val b = NotificationCompat.Builder(context, CH_ACTIVITY)
            .setSmallIcon(R.drawable.ic_clock)
            .setContentTitle(activity?.name ?: context.getString(R.string.time_activity))
            .setContentText(context.getString(if (paused) R.string.time_paused else R.string.time_running))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openApp(context, 1))
            .addAction(0, context.getString(R.string.action_stop), action(context, ActionReceiver.ACTION_STOP, 11))
            .addAction(0, context.getString(if (paused) R.string.action_resume else R.string.action_pause), action(context, ActionReceiver.ACTION_PAUSE, 12))
        if (!paused) {
            b.setUsesChronometer(true).setWhen(effectiveStart).setShowWhen(true)
        } else {
            b.setShowWhen(false).setSubText(formatDuration(TimeRepository.effectiveMs(running, System.currentTimeMillis())))
        }
        try {
            nm.notify(ID_ONGOING, b.build())
        } catch (e: SecurityException) {
            // ruxsat orada bekor qilingan
        }
    }

    /** Unutilgan timer: hech qachon jimgina yopilmaydi (REQ-TIME-04). */
    @SuppressLint("MissingPermission") // canPost() oldindan tekshiradi
    suspend fun showForgotten(context: Context, c: AppContainer) {
        if (!canPost(context)) return
        val running = c.time.running() ?: return
        val activity = c.time.activity(running.activityId)
        val b = NotificationCompat.Builder(context, CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_clock)
            .setContentTitle(context.getString(R.string.forgot_title, activity?.name ?: ""))
            .setContentText(context.getString(R.string.forgot_text, formatDuration(TimeRepository.effectiveMs(running, System.currentTimeMillis()))))
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openApp(context, 2))
            .addAction(0, context.getString(R.string.forgot_continue), action(context, ActionReceiver.ACTION_FORGOT_CONTINUE, 21))
            .addAction(0, context.getString(R.string.forgot_stop_now), action(context, ActionReceiver.ACTION_STOP, 22) { it.putExtra(ActionReceiver.EXTRA_DISMISS, ID_FORGOT) })
        try { NotificationManagerCompat.from(context).notify(ID_FORGOT, b.build()) } catch (e: SecurityException) { }
    }

    /** "Maosh keldimi?" — summa qulf ekranida ko'rinmaydi. */
    @SuppressLint("MissingPermission") // canPost() oldindan tekshiradi
    fun showSalaryDue(context: Context, periodId: Long, employer: String, amountMinor: Long, currency: String, canConfirm: Boolean) {
        if (!canPost(context)) return
        val b = NotificationCompat.Builder(context, CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_wallet)
            .setContentTitle(context.getString(R.string.salary_due_title))
            .setContentText(context.getString(R.string.salary_due_text, employer, MoneyFormat.format(amountMinor, currency, null)))
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, CH_REMINDERS).setSmallIcon(R.drawable.ic_wallet)
                    .setContentTitle(context.getString(R.string.salary_due_title)).build()
            )
            .setContentIntent(openApp(context, 3))
        if (canConfirm) {
            b.addAction(0, context.getString(R.string.salary_yes_full),
                action(context, ActionReceiver.ACTION_SALARY_FULL, 31) { it.putExtra(ActionReceiver.EXTRA_PERIOD, periodId) })
        }
        try { NotificationManagerCompat.from(context).notify(ID_SALARY, b.build()) } catch (e: SecurityException) { }
    }

    const val ID_DEBT = 1005

    /** Qaytarish kuni kelgan qarz. Qulf ekranida ism va summa ko'rinmaydi. */
    @SuppressLint("MissingPermission") // canPost() oldindan tekshiradi
    fun showDebtDue(context: Context, list: List<PersonDebt>) {
        if (!canPost(context) || list.isEmpty()) return
        val p = list.first()
        val title = when {
            list.size > 1 -> context.getString(R.string.debt_due_many, list.size)
            p.netMinor > 0 -> context.getString(R.string.debt_due_me, p.name)
            else -> context.getString(R.string.debt_due_i, p.name)
        }
        val text = list.joinToString(", ") { it.name + " " + MoneyFormat.format(Math.abs(it.netMinor), it.currency, null) }
        val open = PendingIntent.getActivity(
            context, 4,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_ROUTE, if (list.size == 1) Routes.person(p.personId) else Routes.debts("")),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, CH_REMINDERS).setSmallIcon(R.drawable.ic_debt).setContentTitle(title).setContentText(text)
            .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, CH_REMINDERS).setSmallIcon(R.drawable.ic_debt).setContentTitle(context.getString(R.string.debt_due_public)).build())
            .setContentIntent(open)
        try { NotificationManagerCompat.from(context).notify(ID_DEBT, b.build()) } catch (e: SecurityException) { }
    }

    const val ID_UNDO = 1004

    /** Widget preseti yozildi — 10 soniyalik "Bekor qilish" (F19). */
    @SuppressLint("MissingPermission") // canPost() oldindan tekshiradi
    fun showRecordedWithUndo(context: Context, txId: Long, label: String) {
        if (!canPost(context)) return
        val b = NotificationCompat.Builder(context, CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_wallet)
            .setContentTitle(context.getString(R.string.recorded_title, label))
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(10_000)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, context.getString(R.string.undo),
                action(context, ActionReceiver.ACTION_UNDO_TX, 41) { it.putExtra(ActionReceiver.EXTRA_TX, txId).putExtra(ActionReceiver.EXTRA_DISMISS, ID_UNDO) })
        try { NotificationManagerCompat.from(context).notify(ID_UNDO, b.build()) } catch (e: SecurityException) { }
    }

    fun formatDuration(ms: Long): String {
        val totalMin = ms / 60_000
        return String.format(java.util.Locale.ROOT, "%d:%02d", totalMin / 60, totalMin % 60)
    }
}
