package uz.lifeos.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uz.lifeos.app.LifeOsApp
import uz.lifeos.app.MainActivity
import uz.lifeos.app.QuickEntryActivity
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.DateText
import uz.lifeos.app.data.db.CategoryTotalRow
import uz.lifeos.app.data.db.PresetEntity
import uz.lifeos.app.data.repo.PersonDebt
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.work.ActionReceiver
import uz.lifeos.app.work.Notifications
import uz.lifeos.engine.money.MoneyFormat
import java.time.YearMonth

/** Vidjetlar uchun tayyor ma'lumot (hammasiga bir marta o'qiladi). */
data class WidgetData(
    val currency: String, val hidden: Boolean,
    val pocket: Long, val owedToMe: Long, val iOwe: Long,
    val persons: List<PersonDebt>, val presets: List<PresetEntity>,
    val month: YearMonth, val spentMonth: Long, val spentToday: Long, val categories: List<CategoryTotalRow>,
) {
    fun money(minor: Long, currency: String = this.currency, plus: Boolean = false): String =
        if (hidden) "••••" else MoneyFormat.format(minor, currency, if (currency == "UZS") null else currency, showPlus = plus)
}

/**
 * Uch vidjet: cho'ntak (pul, haqqim, qarzim), qarzlar ro'yxati, oy sarfi. Oddiy RemoteViews -
 * hamma launcher'da bir xil ishlaydi. O'lchamga qarab ixcham yoki to'liq ko'rinadi.
 */
object MoneyWidgets {

    suspend fun updateAll(context: Context) {
        val m = AppWidgetManager.getInstance(context) ?: return
        val pocket = ids(context, m, QuickWidgetReceiver::class.java)
        val debts = ids(context, m, DebtWidgetReceiver::class.java)
        val spend = ids(context, m, SpendWidgetReceiver::class.java)
        if (pocket.isEmpty() && debts.isEmpty() && spend.isEmpty()) return
        val d = load(LifeOsApp.container(context))
        pocket.forEach { m.updateAppWidget(it, sized(m, it, POCKET_SIZES) { s -> pocket(context, d, s) }) }
        debts.forEach { m.updateAppWidget(it, sized(m, it, DEBT_SIZES) { s -> debts(context, d, s) }) }
        spend.forEach { m.updateAppWidget(it, spend(context, d)) }
    }

    private fun ids(c: Context, m: AppWidgetManager, cls: Class<*>) = m.getAppWidgetIds(ComponentName(c, cls)).toList()

    suspend fun load(c: AppContainer): WidgetData {
        val s = c.settings.current()
        val cur = s.baseCurrency
        val today = c.clock.today()
        val month = YearMonth.from(today)
        val persons = c.debts.observePersons().first().filter { it.netMinor != 0L }
        val own = persons.filter { it.currency == cur }
        return WidgetData(
            currency = cur, hidden = s.hideAmounts,
            pocket = c.ledger.observeAccounts().first().filter { !it.archived && it.liquid && it.currency == cur }.sumOf { it.balanceMinor },
            owedToMe = own.filter { it.netMinor > 0 }.sumOf { it.netMinor }, iOwe = -own.filter { it.netMinor < 0 }.sumOf { it.netMinor },
            persons = persons, presets = c.db.meta().presets().take(3), month = month,
            spentMonth = c.ledger.expenseTotals(month.atDay(1), month.atEndOfMonth()).firstOrNull { it.currency == cur }?.total ?: 0L,
            spentToday = c.ledger.expenseTotals(today, today).firstOrNull { it.currency == cur }?.total ?: 0L,
            categories = c.ledger.observeCategoryExpense(month.atDay(1), month.atEndOfMonth()).first().filter { it.currency == cur && it.total < 0 },
        )
    }

    private val POCKET_SIZES = listOf(SizeF(180f, 50f), SizeF(180f, 98f), SizeF(280f, 148f), SizeF(280f, 205f))
    private val DEBT_SIZES = listOf(SizeF(160f, 100f), SizeF(160f, 160f), SizeF(160f, 220f), SizeF(160f, 290f), SizeF(160f, 360f))

    /** Android 12+ o'zi tanlaydi; eskisida hozirgi balandlikka sig'adigan eng kattasi. */
    private fun sized(m: AppWidgetManager, id: Int, sizes: List<SizeF>, make: (SizeF) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) return RemoteViews(sizes.associateWith(make))
        val h = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
        return make(sizes.lastOrNull { it.height <= h } ?: sizes.first())
    }

    // ---- cho'ntak ----
    fun pocket(context: Context, d: WidgetData, size: SizeF): RemoteViews {
        if (size.height < 90f) return RemoteViews(context.packageName, R.layout.widget_pocket_small).apply {
            setTextViewText(R.id.w_amount, d.money(d.pocket))
            setOnClickPendingIntent(R.id.w_label, open(context, null, 200))
            setOnClickPendingIntent(R.id.w_spend, entry(context, QuickEntryActivity.MODE_EXPENSE, 201))
            setOnClickPendingIntent(R.id.w_debt, entry(context, QuickEntryActivity.MODE_DEBT, 203))
        }
        val full = size.height >= 140f
        return RemoteViews(context.packageName, if (full) R.layout.widget_pocket else R.layout.widget_pocket_mid).apply {
            setTextViewText(R.id.w_amount, d.money(d.pocket))
            setTextViewText(R.id.w_me, d.money(d.owedToMe))
            setTextViewText(R.id.w_i, d.money(d.iOwe))
            setOnClickPendingIntent(R.id.w_label, open(context, null, 200))
            setOnClickPendingIntent(R.id.w_me_box, open(context, "debts?f=me", 204))
            setOnClickPendingIntent(R.id.w_i_box, open(context, "debts?f=i", 205))
            setOnClickPendingIntent(R.id.w_spend, entry(context, QuickEntryActivity.MODE_EXPENSE, 201))
            setOnClickPendingIntent(R.id.w_income, entry(context, QuickEntryActivity.MODE_INCOME, 202))
            setOnClickPendingIntent(R.id.w_debt, entry(context, QuickEntryActivity.MODE_DEBT, 203))
            if (!full) return@apply
            removeAllViews(R.id.w_presets)
            val show = size.height >= 200f && d.presets.isNotEmpty()
            setViewVisibility(R.id.w_presets, if (show) View.VISIBLE else View.GONE)
            if (show) d.presets.forEach { p ->
                addView(R.id.w_presets, RemoteViews(context.packageName, R.layout.widget_preset).apply {
                    setTextViewText(R.id.w_preset_name, p.name)
                    setTextViewText(R.id.w_preset_sum, d.money(if (p.type == TxType.EXPENSE.name) -p.amountMinor else p.amountMinor, p.currency, plus = true))
                    setOnClickPendingIntent(R.id.w_preset, Notifications.action(context, ActionReceiver.ACTION_PRESET, 3000 + p.id.toInt()) { it.putExtra(ActionReceiver.EXTRA_PRESET, p.id) })
                })
            }
        }
    }

    // ---- qarzlar ----
    fun debts(context: Context, d: WidgetData, size: SizeF): RemoteViews = RemoteViews(context.packageName, R.layout.widget_debts).apply {
        setTextViewText(R.id.w_me, d.money(d.owedToMe, plus = true))
        setTextViewText(R.id.w_i, d.money(-d.iOwe))
        setOnClickPendingIntent(R.id.w_title, open(context, "debts?f=", 206))
        setOnClickPendingIntent(R.id.w_debt, entry(context, QuickEntryActivity.MODE_DEBT, 203))
        removeAllViews(R.id.w_rows)
        val n = ((size.height - 66f) / 34f).toInt().coerceIn(1, 8)
        setViewVisibility(R.id.w_empty, if (d.persons.isEmpty()) View.VISIBLE else View.GONE)
        d.persons.take(n).forEach { p ->
            addView(R.id.w_rows, RemoteViews(context.packageName, R.layout.widget_debt_row).apply {
                setTextViewText(R.id.w_name, p.name)
                setTextViewText(R.id.w_sum, d.money(p.netMinor, p.currency, plus = true))
                // Rang resursdan: qorong'i mavzuda launcher o'zi almashtiradi (Android 12+)
                val color = if (p.netMinor > 0) R.color.widget_receivable else R.color.widget_payable
                if (Build.VERSION.SDK_INT >= 31) setColorStateList(R.id.w_sum, "setTextColor", color) else setTextColor(R.id.w_sum, ContextCompat.getColor(context, color))
                setViewVisibility(R.id.w_late, if (p.overdue) View.VISIBLE else View.GONE)
                setOnClickPendingIntent(R.id.w_row, open(context, "person/${p.personId}", 4000 + p.personId.toInt()))
            })
        }
    }

    // ---- oy sarfi ----
    fun spend(context: Context, d: WidgetData): RemoteViews = RemoteViews(context.packageName, R.layout.widget_spend).apply {
        setTextViewText(R.id.w_title, context.getString(R.string.month_spent, DateText.month(context, d.month)))
        setTextViewText(R.id.w_amount, d.money(d.spentMonth))
        setTextViewText(R.id.w_today, context.getString(R.string.widget_today_expense, d.money(d.spentToday)))
        setViewVisibility(R.id.w_bar, if (d.categories.isEmpty() || d.hidden) View.INVISIBLE else View.VISIBLE)
        if (d.categories.isNotEmpty()) setImageViewBitmap(R.id.w_bar, bar(d.categories))
        setOnClickPendingIntent(R.id.w_label, open(context, "spend?cat=0", 207))
        setOnClickPendingIntent(R.id.w_spend, entry(context, QuickEntryActivity.MODE_EXPENSE, 201))
    }

    private fun bar(cats: List<CategoryTotalRow>): Bitmap {
        val w = 480; val h = 20
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val total = cats.sumOf { -it.total }.coerceAtLeast(1L)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var x = 0f
        cats.forEach { cat ->
            val part = w * ((-cat.total).toFloat() / total)
            paint.color = try { android.graphics.Color.parseColor(cat.colorHex ?: "#6B7480") } catch (e: IllegalArgumentException) { 0xFF6B7480.toInt() }
            if (part >= 3f) c.drawRect(x, 0f, x + part - 3f, h.toFloat(), paint)
            x += part
        }
        return bmp
    }

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun entry(context: Context, mode: String, code: Int): PendingIntent = PendingIntent.getActivity(
        context, code, Intent(context, QuickEntryActivity::class.java).setAction(mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK), FLAGS)

    private fun open(context: Context, route: String?, code: Int): PendingIntent = PendingIntent.getActivity(
        context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .also { if (route != null) it.putExtra(MainActivity.EXTRA_ROUTE, route) }, FLAGS)
}

abstract class MoneyWidgetReceiver : AppWidgetProvider() {
    private fun refresh(context: Context) {
        val app = context.applicationContext as? LifeOsApp ?: return
        val pending = goAsync()
        app.container.appScope.launch {
            try { MoneyWidgets.updateAll(context) } catch (e: Exception) { app.logDiag("widget", e) } finally { pending.finish() }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) = refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) = refresh(context)
}

/** Nomi o'zgarmagan: bosh ekranga oldin qo'yilgan vidjet yangilanganda ham joyida qoladi. */
class QuickWidgetReceiver : MoneyWidgetReceiver()
class DebtWidgetReceiver : MoneyWidgetReceiver()
class SpendWidgetReceiver : MoneyWidgetReceiver()
