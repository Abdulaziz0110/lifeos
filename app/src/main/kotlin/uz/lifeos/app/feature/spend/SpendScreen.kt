package uz.lifeos.app.feature.spend

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.CategoryBadge
import uz.lifeos.app.core.ui.Cover
import uz.lifeos.app.core.ui.CoverLabel
import uz.lifeos.app.core.ui.DateText
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.FitText
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.SegmentBar
import uz.lifeos.app.core.ui.SectionTitle
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.CategoryTotalRow
import uz.lifeos.app.data.db.DayTotalRow
import uz.lifeos.app.data.db.TxListRow
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.data.repo.LedgerRepository
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.feature.entry.EntryMode
import uz.lifeos.app.feature.home.CategoryBar
import uz.lifeos.app.feature.home.CategoryLine
import uz.lifeos.app.feature.home.LimitLine
import uz.lifeos.app.feature.home.RowRule
import uz.lifeos.app.feature.home.Sheet
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.engine.money.MoneyFormat
import uz.lifeos.engine.stats.LimitState
import uz.lifeos.engine.stats.SpendLimit
import java.time.YearMonth

data class SpendState(
    val loaded: Boolean = false,
    val month: YearMonth = YearMonth.from(DateText.today()),
    val currency: String = "UZS",
    val spent: Long = 0L,
    val income: Long = 0L,
    val limit: LimitState? = null,
    val spendCats: List<CategoryTotalRow> = emptyList(),
    val incomeCats: List<CategoryTotalRow> = emptyList(),
    val days: List<DayTotalRow> = emptyList(),
    val tx: List<TxListRow> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class SpendVm(private val c: AppContainer) : ViewModel() {
    val month = MutableStateFlow(YearMonth.from(c.clock.today()))

    val state: StateFlow<SpendState> = month.flatMapLatest { m ->
        val from = m.atDay(1); val to = m.atEndOfMonth()
        combine(
            combine(c.ledger.observeExpense(from, to), c.ledger.observeIncome(from, to)) { e, i -> e to i },
            combine(c.ledger.observeCategoryExpense(from, to), c.ledger.observeCategoryIncome(from, to)) { e, i -> e to i },
            c.ledger.observeDailyExpense(from, to), c.ledger.observeTxList(from, to, 2000), c.settings.settings,
        ) { (exp, inc), (ec, ic), days, tx, s ->
            val cur = s.baseCurrency
            val spent = exp.firstOrNull { it.currency == cur }?.total ?: 0L
            val today = c.clock.today()
            SpendState(
                true, m, cur, spent, inc.firstOrNull { it.currency == cur }?.total ?: 0L,
                s.monthLimitMinor.takeIf { it > 0 && m == YearMonth.from(today) }?.let { SpendLimit.of(it, spent, today) },
                ec.filter { it.currency == cur && it.total < 0 }, ic.filter { it.currency == cur }, days.filter { it.currency == cur }, tx,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpendState())

    fun shift(n: Long) { month.value = month.value.plusMonths(n).let { if (it.isAfter(YearMonth.from(c.clock.today()))) month.value else it } }
    fun setLimit(v: Long) = viewModelScope.launch { c.settings.update { it.copy(monthLimitMinor = v) } }
}

private enum class View { SPEND, INCOME, ALL }

/** Sarflar: oy, kunlar ustunchasi, bo'limlar va yozuvlar. Bo'lim yoki kun bosilsa, pastda faqat o'shalar qoladi. */
@Composable
fun SpendScreen(nav: NavController, initialCategory: Long) {
    val c = LocalContainer.current
    val vm: SpendVm = viewModel { SpendVm(c) }
    val s by vm.state.collectAsStateWithLifecycle()
    val settings by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val ctx = LocalContext.current
    val d = LocalDaftar.current
    var view by rememberSaveable { mutableStateOf(View.SPEND) }
    var category by rememberSaveable(initialCategory) { mutableStateOf(initialCategory) } // 0 - hammasi, -1 - bo'limsiz
    var day by rememberSaveable { mutableStateOf("") }
    var allCats by rememberSaveable { mutableStateOf(false) }
    var limitOpen by rememberSaveable { mutableStateOf(false) }
    var openTx by remember { mutableStateOf<TxListRow?>(null) }

    val cats = if (view == View.INCOME) s.incomeCats else s.spendCats
    val total = if (view == View.INCOME) s.income else s.spent
    val rows = s.tx.filter { t ->
        when (view) { View.SPEND -> t.type in TxType.EXPENSE_TYPES; View.INCOME -> t.type in TxType.INCOME_TYPES; View.ALL -> true } &&
            (day.isEmpty() || t.localDate == day) &&
            (category == 0L || view == View.ALL || (if (category == -1L) t.categoryId == null else t.categoryId == category))
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "cover") {
            Cover {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shift(-1); day = "" }) { Icon(painterResource(R.drawable.ic_left), stringResource(R.string.prev_month), tint = d.onCover, modifier = Modifier.size(22.dp)) }
                    Text(DateText.month(ctx, s.month), style = MaterialTheme.typography.titleLarge, color = d.onCover, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    val last = s.month >= YearMonth.from(DateText.today())
                    IconButton(onClick = { vm.shift(1); day = "" }, enabled = !last) {
                        Icon(painterResource(R.drawable.ic_right), stringResource(R.string.next_month), tint = if (last) d.onCoverSoft.copy(alpha = 0.4f) else d.onCover, modifier = Modifier.size(22.dp))
                    }
                }
                CoverLabel {
                    Text(stringResource(if (view == View.INCOME) R.string.total_income else R.string.total_spent), style = MaterialTheme.typography.labelMedium, color = d.labelSoft)
                    FitText(if (s.loaded) formatMoney(total, s.currency) else " ", LifeType.displayMoney, MaterialTheme.colorScheme.onSurface)
                    if (view != View.INCOME && s.month == YearMonth.from(DateText.today())) LimitLine(s.limit, s.currency) { limitOpen = true }
                }
                Spacer(Modifier.height(12.dp))
                SegmentBar(View.entries, view, { ctx.getString(when (it) { View.SPEND -> R.string.seg_spend; View.INCOME -> R.string.seg_income; View.ALL -> R.string.all }) },
                    { view = it; category = 0L }, onCover = true)
            }
        }
        if (view != View.INCOME && s.days.any { it.total < 0 }) item(key = "days") {
            Sheet(Modifier.padding(top = 14.dp)) { DayBars(s.month, s.days, day) { day = if (day == it) "" else it } }
        }
        if (view != View.ALL && cats.isNotEmpty()) {
            item(key = "cats") {
                Sheet(Modifier.padding(top = 14.dp)) {
                    if (view == View.SPEND) CategoryBar(cats, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
                    val shown = if (allCats || cats.size <= 6) cats else cats.take(5)
                    shown.forEachIndexed { i, cat ->
                        if (i > 0) RowRule()
                        val id = cat.categoryId ?: -1L
                        CategoryLine(if (view == View.INCOME) cat.copy(total = -cat.total) else cat, total, category == id) { category = if (category == id) 0L else id }
                    }
                    if (shown.size < cats.size) TextButton(onClick = { allCats = true }, modifier = Modifier.padding(start = 8.dp)) {
                        Text(stringResource(R.string.more_count, cats.size - shown.size), color = LocalFinanceColors.current.receivable)
                    }
                }
            }
        }
        if (s.loaded && rows.isEmpty()) item(key = "empty") { EmptyState(R.string.no_transactions, R.string.act_spend) { nav.navigate(Routes.entry(EntryMode.SPEND)) } }
        if (category != 0L || day.isNotEmpty()) item(key = "filter") {
            SectionTitle(listOfNotNull(
                day.takeIf { it.isNotEmpty() }?.let { DateText.day(ctx, it) },
                if (category != 0L) cats.firstOrNull { (it.categoryId ?: -1L) == category }?.let { it.name ?: ctx.getString(R.string.uncategorized) } else null,
            ).joinToString(" · "), Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp), stringResource(R.string.show_all)) { category = 0L; day = "" }
        }
        rows.groupBy { it.localDate }.forEach { (date, list) ->
            item(key = "d-$date") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 30.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(DateText.day(ctx, date), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    val types = if (view == View.INCOME) TxType.INCOME_TYPES else TxType.EXPENSE_TYPES
                    val sum = list.filter { it.type in types && it.currency == s.currency }.sumOf { it.firstAmount ?: 0L }
                    if (sum != 0L) MoneyText(Math.abs(sum), s.currency, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "l-$date") { Sheet { list.forEachIndexed { i, t -> if (i > 0) RowRule(); TxRow(t) { openTx = t } } } }
        }
    }
    if (limitOpen) LimitDialog(settings.monthLimitMinor, s.currency, onDismiss = { limitOpen = false }) { vm.setLimit(it); limitOpen = false }
    openTx?.let { t -> TxSheet(t, nav, onDismiss = { openTx = null }) }
}

/** Oy kunlari: qaysi kuni ko'p ketgani bir qarashda. Ustun bosiladi. */
@Composable
private fun DayBars(month: YearMonth, days: List<DayTotalRow>, selected: String, onSelect: (String) -> Unit) {
    val by = days.associate { it.localDate to (-it.total).coerceAtLeast(0L) }
    val max = by.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val scheme = MaterialTheme.colorScheme
    val accent = LocalFinanceColors.current.expense
    val today = DateText.today()
    Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(84.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            (1..month.lengthOfMonth()).forEach { n ->
                val date = month.atDay(n)
                val v = by[date.toString()] ?: 0L
                val on = selected == date.toString()
                Box(Modifier.weight(1f).fillMaxHeight().clickable(enabled = v > 0) { onSelect(date.toString()) }, contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(if (v > 0) (v.toFloat() / max).coerceAtLeast(0.05f) else 0.02f).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(when { on -> scheme.onSurface; v > 0 && (selected.isEmpty() || date == today) -> accent; v > 0 -> accent.copy(alpha = 0.45f); else -> scheme.outlineVariant }))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf(1, 10, 20, month.lengthOfMonth()).forEachIndexed { i, n ->
                Text("$n", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                if (i < 3) Spacer(Modifier.weight(if (i == 0) 9f else 10f))
            }
        }
    }
}

fun txTypeLabel(ctx: Context, t: TxType): String = ctx.getString(
    when (t) {
        TxType.INCOME -> R.string.tx_income
        TxType.EXPENSE -> R.string.tx_expense
        TxType.TRANSFER -> R.string.tx_transfer
        TxType.REFUND -> R.string.tx_refund
        TxType.ADJUSTMENT -> R.string.tx_adjustment
        TxType.OPENING -> R.string.tx_opening
        TxType.SALARY_RECEIPT -> R.string.tx_salary
        TxType.DEBT_LEND -> R.string.tx_debt_lend
        TxType.DEBT_BORROW -> R.string.tx_debt_borrow
        TxType.DEBT_REPAY_IN -> R.string.tx_debt_repay_in
        TxType.DEBT_REPAY_OUT -> R.string.tx_debt_repay_out
        TxType.REVERSAL -> R.string.tx_reversal
    }
)

@Composable
fun TxRow(t: TxListRow, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val type = TxType.of(t.type)
    val plain = type == TxType.EXPENSE || type == TxType.INCOME || type == TxType.REFUND
    val title = if (plain) t.categoryName ?: t.note.ifBlank { txTypeLabel(ctx, type) } else txTypeLabel(ctx, type)
    val sub = listOfNotNull(t.note.takeIf { it.isNotBlank() && it != title }, t.accounts).joinToString(" · ")
    ListRow(
        title = title, subtitle = sub,
        leading = {
            when {
                plain || type == TxType.SALARY_RECEIPT -> CategoryBadge(t.categoryKey ?: if (type == TxType.SALARY_RECEIPT) "salary" else null, t.categoryColor ?: if (type == TxType.EXPENSE) null else "#1F8F6F")
                else -> Box(Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Icon(painterResource(when {
                        type == TxType.TRANSFER -> R.drawable.ic_transfer
                        t.type.startsWith("DEBT_") -> R.drawable.ic_debt
                        else -> R.drawable.ic_edit
                    }), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
            }
        },
        trailing = {
            if (t.firstAmount != null && t.currency != null) {
                val move = type == TxType.TRANSFER
                MoneyText(if (move) Math.abs(t.firstAmount) else t.firstAmount, t.currency, style = LifeType.rowMoney, showPlus = !move,
                    color = if (!move && t.firstAmount > 0) LocalFinanceColors.current.income else MaterialTheme.colorScheme.onSurface)
            }
        }, onClick = onClick,
    )
}

/** Yozuv bosilganda: tahrirlash yoki o'chirish (qaytarish mumkin). Qarz yozuvi odam sahifasini ochadi. */
@Composable
fun TxSheet(t: TxListRow, nav: NavController, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val debt = t.type.startsWith("DEBT_")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.categoryName ?: txTypeLabel(ctx, TxType.of(t.type))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (t.firstAmount != null && t.currency != null) FitText(formatMoney(t.firstAmount, t.currency, showPlus = true), LifeType.displayMoney, MaterialTheme.colorScheme.onSurface)
                Text(listOfNotNull(DateText.day(ctx, t.localDate), t.accounts).joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
                if (t.note.isNotBlank()) Text(t.note, style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {
            if (debt) TextButton(onClick = { scope.launch { val id = c.debts.personOfTx(t.id); onDismiss(); if (id != null) nav.navigate(Routes.person(id)) } }) {
                Text(stringResource(R.string.open_debt), color = LocalFinanceColors.current.receivable)
            } else if (t.type in LedgerRepository.EDITABLE) TextButton(onClick = { onDismiss(); nav.navigate(Routes.entry(EntryMode.SPEND, edit = t.id)) }) {
                Text(stringResource(R.string.edit), color = LocalFinanceColors.current.receivable)
            }
        },
        dismissButton = {
            if (!debt) TextButton(onClick = {
                c.appScope.launch {
                    try {
                        c.ledger.void(t.id, "user")
                        snack?.show(ctx.getString(R.string.deleted), ctx.getString(R.string.undo)) { c.appScope.launch { c.ledger.unvoid(t.id) } }
                    } catch (e: Exception) { snack?.show(err(e)) }
                }
                onDismiss()
            }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            else TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = MaterialTheme.colorScheme.onSurface) }
        },
    )
}

/** Oylik chegara: shundan oshmay deb qo'yilgan summa. */
@Composable
fun LimitDialog(current: Long, currency: String, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (current > 0) MoneyFormat.plain(current, currency) else "") }
    val v = parseAmountInput(text, currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.limit_title)) },
        text = { AmountField(text, { text = it }, stringResource(R.string.limit_hint), supporting = v?.let { formatMoney(it, currency) }) },
        confirmButton = { TextButton(enabled = v != null && v > 0, onClick = { onSave(v ?: 0L) }) { Text(stringResource(R.string.save), color = LocalFinanceColors.current.receivable) } },
        dismissButton = {
            TextButton(onClick = { if (current > 0) onSave(0L) else onDismiss() }) { Text(stringResource(if (current > 0) R.string.limit_remove else R.string.cancel), color = MaterialTheme.colorScheme.onSurface) }
        },
    )
}
