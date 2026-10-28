package uz.lifeos.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as GColorProvider
import uz.lifeos.app.LifeOsApp
import uz.lifeos.app.QuickEntryActivity
import uz.lifeos.app.R
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.work.Notifications
import uz.lifeos.engine.money.MoneyFormat
import java.util.concurrent.ConcurrentHashMap

/** W1/W8 — Tezkor amallar widget'i (Glance). Bevosita amallar ilovani ochmaydi (REQ-WGT-01). */
class QuickWidget : GlanceAppWidget() {

    data class PresetUi(val id: Long, val label: String, val expense: Boolean)

    data class Data(
        val todayExpense: String,
        val runningName: String?,
        val runningSince: String?,
        val workRunning: Boolean,
        val presets: List<PresetUi>,
        val hidden: Boolean,
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = load(context)
        provideContent { Content(context, data) }
    }

    private suspend fun load(context: Context): Data {
        val c = LifeOsApp.container(context)
        val s = c.settings.current()
        val today = c.clock.today()
        val expense = c.ledger.expenseTotals(today, today).firstOrNull { it.currency == s.baseCurrency }?.total ?: 0L
        val running = c.time.running()
        val act = running?.let { c.time.activity(it.activityId) }
        val work = c.time.activityByKey("work")
        val presets = c.db.meta().presets().take(2).map {
            PresetUi(it.id, "${it.name} ${MoneyFormat.format(it.amountMinor, it.currency, null)}", it.type == TxType.EXPENSE.name)
        }
        val symbol = if (s.baseCurrency == "UZS") context.getString(R.string.currency_uzs_symbol) else s.baseCurrency
        return Data(
            todayExpense = if (s.hideAmounts) "••••" else MoneyFormat.format(expense, s.baseCurrency, symbol),
            runningName = act?.name,
            runningSince = running?.let { Notifications.formatDuration(TimeRepository.effectiveMs(it, System.currentTimeMillis())) },
            workRunning = running != null && work != null && running.activityId == work.id,
            presets = presets,
            hidden = s.hideAmounts,
        )
    }

    @Composable
    private fun Content(context: Context, d: Data) {
        val bg = ColorProvider(day = Color(0xFFEAEDF1), night = Color(0xFF1C222B))
        val fg = ColorProvider(day = Color(0xFF14181F), night = Color(0xFFE6EAF0))
        val sub = ColorProvider(day = Color(0xFF4A5361), night = Color(0xFFA3ACBA))
        val primaryBg = ColorProvider(day = Color(0xFFCDEFF0), night = Color(0xFF004F52))
        val primaryFg = ColorProvider(day = Color(0xFF00353A), night = Color(0xFFB9F0F2))
        val expenseBg = ColorProvider(day = Color(0xFFFFDAD6), night = Color(0xFF5C1712))
        val expenseFg = ColorProvider(day = Color(0xFF8C1D18), night = Color(0xFFFFDAD6))

        Column(GlanceModifier.fillMaxSize().background(bg).cornerRadius(16.dp).padding(10.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    context.getString(R.string.widget_today_expense, d.todayExpense),
                    style = TextStyle(color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                )
                if (d.runningName != null) {
                    Text("${d.runningName} · ${d.runningSince}", style = TextStyle(color = sub, fontSize = 12.sp), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                Tile(
                    label = context.getString(if (d.workRunning) R.string.widget_work_stop else R.string.widget_work_start),
                    bg = primaryBg, fg = primaryFg,
                    modifier = GlanceModifier.defaultWeight().clickable(actionRunCallback<ToggleWorkAction>()),
                )
                for (p in d.presets) {
                    Spacer(GlanceModifier.width(6.dp))
                    Tile(
                        label = (if (p.expense) "− " else "+ ") + (if (d.hidden) p.label.substringBefore(' ') else p.label),
                        bg = if (p.expense) expenseBg else primaryBg, fg = if (p.expense) expenseFg else primaryFg,
                        modifier = GlanceModifier.defaultWeight().clickable(
                            actionRunCallback<PresetAction>(actionParametersOf(PresetAction.KEY to p.id))
                        ),
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                Tile(
                    label = context.getString(R.string.widget_add),
                    bg = expenseBg, fg = expenseFg,
                    modifier = GlanceModifier.defaultWeight().clickable(
                        actionStartActivity(
                            Intent(context, QuickEntryActivity::class.java).setAction(QuickEntryActivity.MODE_EXPENSE)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        )
                    ),
                )
            }
        }
    }

    @Composable
    private fun Tile(label: String, bg: GColorProvider, fg: GColorProvider, modifier: GlanceModifier) {
        Box(
            modifier = modifier.height(52.dp).background(bg).cornerRadius(12.dp).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = TextStyle(color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 2)
        }
    }
}

class QuickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickWidget()
}

class ToggleWorkAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val c = LifeOsApp.container(context)
        try {
            val work = c.time.activityByKey("work") ?: return
            val running = c.time.running()
            if (running != null && running.activityId == work.id) c.time.stop(work.id, "WIDGET")
            else c.time.start(work.id, "WIDGET")
        } catch (e: Exception) {
            (context.applicationContext as LifeOsApp).logDiag("widget-toggle", e)
        }
        WidgetUpdater.updateAll(context)
    }
}

/** Preset: bir teginishda yoziladi + 10 s "Bekor qilish" bildirishnomasi; 1.5 s ikki marta bosish himoyasi (REQ-WGT-06). */
class PresetAction : ActionCallback {
    companion object {
        val KEY = ActionParameters.Key<Long>("presetId")
        private val lastTap = ConcurrentHashMap<Long, Long>()
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[KEY] ?: return
        val now = System.currentTimeMillis()
        val prev = lastTap.put(id, now)
        if (prev != null && now - prev < 1500) return
        val c = LifeOsApp.container(context)
        try {
            val p = c.db.meta().preset(id) ?: return
            val type = if (p.type == TxType.INCOME.name) TxType.INCOME else TxType.EXPENSE
            val txId = c.ledger.record(type, p.accountId, p.amountMinor, p.categoryId, note = p.name)
            Notifications.showRecordedWithUndo(context, txId, p.name)
        } catch (e: Exception) {
            (context.applicationContext as LifeOsApp).logDiag("widget-preset", e)
        }
        WidgetUpdater.updateAll(context)
    }
}
