package uz.lifeos.app.feature.home

import uz.lifeos.app.core.ui.StackButton
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.CategoryBadge
import uz.lifeos.app.core.ui.Cover
import uz.lifeos.app.core.ui.CoverLabel
import uz.lifeos.app.core.ui.DateText
import uz.lifeos.app.core.ui.FitText
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalHideAmounts
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.PersonBadge
import uz.lifeos.app.core.ui.PickChip
import uz.lifeos.app.core.ui.RuleLine
import uz.lifeos.app.core.ui.SectionTitle
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.parseHex
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.AllowanceAccrualEntity
import uz.lifeos.app.data.db.CategoryTotalRow
import uz.lifeos.app.data.db.TxListRow
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.data.repo.PersonDebt
import uz.lifeos.app.data.repo.SalaryResult
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.feature.accounts.ActualMoneyDialog
import uz.lifeos.app.feature.debts.personSubtitle
import uz.lifeos.app.feature.entry.EntryMode
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.app.feature.spend.TxRow
import uz.lifeos.app.feature.spend.TxSheet
import uz.lifeos.app.feature.spend.LimitDialog
import uz.lifeos.app.update.UpdateBanner
import uz.lifeos.engine.salary.PeriodStatus
import uz.lifeos.engine.stats.LimitState
import uz.lifeos.engine.stats.SpendLimit
import java.time.YearMonth

/** Maosh kuni keldi: bitta bosishda yozish uchun. */
data class SalaryDue(val periodId: Long, val employer: String, val leftMinor: Long, val currency: String, val accountId: Long?)

data class HomeState(
    val loaded: Boolean = false,
    val currency: String = "UZS",
    val pocketMinor: Long = 0L,
    val accounts: List<Account> = emptyList(),
    val owedToMe: Long = 0L,
    val iOwe: Long = 0L,
    val persons: List<PersonDebt> = emptyList(),
    val spentMonth: Long = 0L,
    val spentPrevMonth: Long = 0L,
    val limit: LimitState? = null,
    val categories: List<CategoryTotalRow> = emptyList(),
    val today: List<TxListRow> = emptyList(),
    val salary: SalaryDue? = null,
    val allowance: List<AllowanceAccrualEntity> = emptyList(),
)

class HomeVm(private val c: AppContainer) : ViewModel() {
    private val today = c.clock.today()
    private val month = YearMonth.from(today)

    private val spending = combine(
        c.ledger.observeExpense(month.atDay(1), month.atEndOfMonth()),
        c.ledger.observeCategoryExpense(month.atDay(1), month.atEndOfMonth()),
        c.ledger.observeTxList(today, today),
        c.ledger.observeExpense(month.minusMonths(1).atDay(1), today.minusMonths(1)),
    ) { total, cats, tx, prev -> Spending(total, cats, tx, prev) }

    private class Spending(
        val total: List<uz.lifeos.app.data.db.CurrencyTotal>, val cats: List<CategoryTotalRow>, val tx: List<TxListRow>,
        val prev: List<uz.lifeos.app.data.db.CurrencyTotal>,
    )

    private val income = combine(c.salary.observePeriodViews(), c.salary.observeAccruals(today.minusDays(6), today)) { p, a -> p to a }

    val state: StateFlow<HomeState> = combine(
        c.ledger.observeAccounts(), c.debts.observePersons(), c.settings.settings, spending, income,
    ) { accounts, persons, settings, sp, (periods, accruals) ->
        val cur = settings.baseCurrency
        val active = accounts.filter { !it.archived }
        val own = persons.filter { it.currency == cur }
        val spent = sp.total.firstOrNull { it.currency == cur }?.total ?: 0L
        val due = periods.firstOrNull {
            it.summary.outstandingMinor > 0 && it.summary.status in setOf(PeriodStatus.DUE, PeriodStatus.OVERDUE)
        }
        HomeState(
            loaded = true, currency = cur,
            pocketMinor = active.filter { it.liquid && it.currency == cur }.sumOf { it.balanceMinor },
            accounts = active,
            owedToMe = own.filter { it.netMinor > 0 }.sumOf { it.netMinor }, iOwe = -own.filter { it.netMinor < 0 }.sumOf { it.netMinor },
            persons = persons.filter { it.netMinor != 0L },
            spentMonth = spent, spentPrevMonth = sp.prev.firstOrNull { it.currency == cur }?.total ?: 0L,
            limit = settings.monthLimitMinor.takeIf { it > 0 }?.let { SpendLimit.of(it, spent, today) },
            categories = sp.cats.filter { it.currency == cur && it.total < 0 },
            today = sp.tx,
            salary = due?.let { p ->
                val fit = active.filter { it.currency == p.employer.currency }
                SalaryDue(p.period.id, p.employer.name, p.summary.outstandingMinor, p.employer.currency,
                    (fit.firstOrNull { it.id == p.employer.defaultAccountId } ?: fit.firstOrNull { it.id == settings.defaultAccountId } ?: fit.firstOrNull())?.id)
            },
            allowance = accruals.filter { it.status == "PENDING" }.sortedBy { it.localDate },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun toggleHide() = viewModelScope.launch { c.settings.update { it.copy(hideAmounts = !it.hideAmounts) } }
    fun setLimit(v: Long) = viewModelScope.launch { c.settings.update { it.copy(monthLimitMinor = v) } }

    fun confirmSalary(s: SalaryDue, onResult: (Boolean) -> Unit, onError: (Throwable) -> Unit) = viewModelScope.launch {
        try { onResult(s.accountId != null && c.salary.confirmFull(s.periodId, s.accountId) is SalaryResult.Recorded) } catch (e: Exception) { onError(e) }
    }

    fun confirmAllowance(a: AllowanceAccrualEntity, ok: Boolean) = viewModelScope.launch {
        c.salary.setAccrualStatus(a.ruleId, java.time.LocalDate.parse(a.localDate), ok)
    }
}

/** Bosh ekran: cho'ntakdagi pul, haqqim, qarzim va bu oy pul qayerga ketgani. */
@Composable
fun HomeScreen(nav: NavController) {
    val c = LocalContainer.current
    val vm: HomeVm = viewModel { HomeVm(c) }
    val s by vm.state.collectAsStateWithLifecycle()
    val settings by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    var actual by remember { mutableStateOf<Account?>(null) }
    var limitOpen by rememberSaveable { mutableStateOf(false) }
    var openTx by remember { mutableStateOf<TxListRow?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "cover") {
            HomeCover(s, onHide = { vm.toggleHide() }, onPocket = {
                val own = s.accounts.filter { it.currency == s.currency && it.liquid }
                if (own.size == 1) actual = own.first() else nav.navigate(Routes.ACCOUNTS)
            }, onAccount = { actual = it }, onAdd = { nav.navigate(Routes.ACCOUNTS) },
                onDebts = { dir -> nav.navigate(Routes.debts(dir)) { launchSingleTop = true } })
        }
        item(key = "actions") {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StackButton(stringResource(R.string.act_spend), R.drawable.ic_out, Color(0xFFBF3027), Modifier.weight(1f)) { nav.navigate(Routes.entry(EntryMode.SPEND)) }
                StackButton(stringResource(R.string.act_income), R.drawable.ic_in, LocalDaftar.current.button, Modifier.weight(1f)) { nav.navigate(Routes.entry(EntryMode.INCOME)) }
                StackButton(stringResource(R.string.act_debt), R.drawable.ic_debt, Color(0xFF24529E), Modifier.weight(1f)) { nav.navigate(Routes.entry(EntryMode.GAVE)) }
            }
        }
        item(key = "update") { UpdateBanner(c.updater, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
        s.salary?.let { due ->
            item(key = "salary") {
                Notice(R.drawable.ic_salary, stringResource(R.string.home_salary_q, due.employer), formatMoney(due.leftMinor, due.currency), stringResource(R.string.came_yes),
                    onYes = {
                        vm.confirmSalary(due, { ok -> if (ok) snack?.show(ctx.getString(R.string.salary_recorded)) else nav.navigate(Routes.SALARY) }) { snack?.show(err(it)) }
                    }, other = stringResource(R.string.came_part), onOther = { nav.navigate(Routes.SALARY) })
            }
        }
        items(s.allowance, key = { "al-${it.id}" }) { a ->
            Notice(R.drawable.ic_c_allowance, stringResource(R.string.home_allowance_q, DateText.day(ctx, a.localDate)), null, stringResource(R.string.yes), onYes = { vm.confirmAllowance(a, true) },
                other = stringResource(R.string.no), onOther = { vm.confirmAllowance(a, false) })
        }
        if (s.loaded) {
            item(key = "month") {
                MonthBlock(s, onLimit = { limitOpen = true }, onAll = { nav.navigate(Routes.spend(0L)) { launchSingleTop = true } }, onCategory = { nav.navigate(Routes.spend(it)) { launchSingleTop = true } })
            }
            if (s.persons.isNotEmpty()) {
                item(key = "debts-title") { SectionTitle(stringResource(R.string.debts), Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp), stringResource(R.string.all)) { nav.navigate(Routes.debts("")) { launchSingleTop = true } } }
                item(key = "debts") {
                    Sheet { s.persons.take(4).forEachIndexed { i, p -> if (i > 0) RowRule(); PersonLine(p) { nav.navigate(Routes.person(p.personId)) } } }
                }
            }
            item(key = "today-title") { SectionTitle(stringResource(R.string.today), Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp)) }
            item(key = "today") {
                Sheet {
                    if (s.today.isEmpty()) Text(stringResource(R.string.today_empty), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    s.today.forEachIndexed { i, t -> if (i > 0) RowRule(); TxRow(t) { openTx = t } }
                }
            }
        }
    }

    actual?.let { a -> ActualMoneyDialog(a, onDismiss = { actual = null }) }
    if (limitOpen) LimitDialog(settings.monthLimitMinor, s.currency, onDismiss = { limitOpen = false }) { vm.setLimit(it); limitOpen = false }
    openTx?.let { t -> TxSheet(t, nav, onDismiss = { openTx = null }) }
}

/** Oq qog'oz: qatorlar shu yerda turadi. */
@Composable
fun Sheet(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)) { content() }
}

@Composable
fun RowRule() = RuleLine(Modifier.padding(start = 70.dp))

@Composable
private fun HomeCover(s: HomeState, onHide: () -> Unit, onPocket: () -> Unit, onAccount: (Account) -> Unit, onAdd: () -> Unit, onDebts: (String) -> Unit) {
    val d = LocalDaftar.current
    val fin = LocalFinanceColors.current
    val hidden = LocalHideAmounts.current
    Cover {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pocket_title), style = MaterialTheme.typography.titleLarge, color = d.onCover, modifier = Modifier.weight(1f))
            IconButton(onClick = onHide) {
                Icon(painterResource(if (hidden) R.drawable.ic_eye_off else R.drawable.ic_eye), stringResource(R.string.hide_amounts), tint = d.onCoverSoft, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        CoverLabel {
            FitText(if (s.loaded) formatMoney(s.pocketMinor, s.currency) else " ", LifeType.displayMoney, MaterialTheme.colorScheme.onSurface,
                Modifier.clickable(onClick = onPocket))
            Spacer(Modifier.height(8.dp))
            RuleLine()
            Row(Modifier.padding(top = 8.dp)) {
                DebtSum(stringResource(R.string.owed_to_me), s.owedToMe, s.currency, fin.receivable, R.drawable.ic_in, Modifier.weight(1f)) { onDebts("me") }
                DebtSum(stringResource(R.string.i_owe), s.iOwe, s.currency, fin.payable, R.drawable.ic_out, Modifier.weight(1f)) { onDebts("i") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.accounts.forEach { a ->
                Row(Modifier.heightIn(min = 44.dp).clip(MaterialTheme.shapes.small).background(d.coverDeep).clickable { onAccount(a) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(a.name, style = MaterialTheme.typography.labelLarge, color = d.onCoverSoft, maxLines = 1)
                    Text(formatMoney(a.balanceMinor, a.currency), style = LifeType.amount, color = d.onCover, maxLines = 1)
                }
            }
            if (s.loaded) Row(Modifier.heightIn(min = 44.dp).clip(MaterialTheme.shapes.small).background(d.coverDeep).clickable(onClick = onAdd).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (s.accounts.isEmpty()) Text(stringResource(R.string.add_account), style = MaterialTheme.typography.labelLarge, color = d.onCover)
                else Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.add_account), tint = d.onCoverSoft, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun DebtSum(title: String, minor: Long, currency: String, color: Color, @DrawableRes icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(15.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = LocalDaftar.current.labelSoft)
        }
        FitText(formatMoney(minor, currency), LifeType.headMoney.copy(fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)), if (minor == 0L) LocalDaftar.current.labelSoft else color, Modifier.padding(end = 8.dp))
    }
}

/** Javob kerak bo'lgan savol. */
@Composable
private fun Notice(@DrawableRes icon: Int, text: String, sum: String?, yes: String, onYes: () -> Unit, other: String, onOther: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = LocalFinanceColors.current.warning, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (sum != null) Text(sum, style = LifeType.amount, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(yes, onYes, Modifier.weight(1f))
            PickChip(other, false, onOther, Modifier.heightIn(min = 54.dp))
        }
    }
}

@Composable
private fun MonthBlock(s: HomeState, onLimit: () -> Unit, onAll: () -> Unit, onCategory: (Long) -> Unit) {
    val ctx = LocalContext.current
    val fin = LocalFinanceColors.current
    Column {
        SectionTitle(stringResource(R.string.month_spent, DateText.month(ctx, YearMonth.from(DateText.today()))), Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp), stringResource(R.string.all), onAll)
        Sheet {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FitText(formatMoney(s.spentMonth, s.currency), LifeType.headMoney, MaterialTheme.colorScheme.onSurface, Modifier.clickable(onClick = onAll))
                if (s.categories.isNotEmpty()) CategoryBar(s.categories)
                LimitLine(s.limit, s.currency, onLimit)
                if (s.limit == null && s.spentPrevMonth > 0) Text(
                    stringResource(R.string.vs_prev, formatMoney(s.spentPrevMonth, s.currency)), style = MaterialTheme.typography.bodyMedium,
                    color = if (s.spentMonth > s.spentPrevMonth) fin.warning else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            s.categories.take(4).forEach { cat ->
                RowRule()
                CategoryLine(cat, s.spentMonth) { onCategory(cat.categoryId ?: -1L) }
            }
        }
    }
}

/** Oy sarfi bitta chiziqda: har bo'lim o'z ulushida. */
@Composable
fun CategoryBar(cats: List<CategoryTotalRow>, modifier: Modifier = Modifier) {
    val total = cats.sumOf { -it.total }.coerceAtLeast(1L)
    Row(modifier.fillMaxWidth().height(14.dp).clip(MaterialTheme.shapes.extraSmall), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        cats.forEach { cat ->
            val share = (-cat.total).toFloat() / total
            if (share > 0.01f) Box(Modifier.weight(share).fillMaxSize().background(parseHex(cat.colorHex ?: "#6B7480")))
        }
    }
}

@Composable
fun LimitLine(limit: LimitState?, currency: String, onClick: () -> Unit) {
    val fin = LocalFinanceColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(if (limit?.over == true) R.drawable.ic_warning else R.drawable.ic_target), null, tint = if (limit?.over == true) fin.expense else fin.receivable, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                limit == null -> stringResource(R.string.limit_set)
                limit.over -> stringResource(R.string.limit_over, formatMoney(-limit.leftMinor, currency))
                else -> stringResource(R.string.limit_left, formatMoney(limit.leftMinor, currency), formatMoney(limit.perDayMinor, currency))
            },
            style = MaterialTheme.typography.labelLarge, color = when { limit == null -> fin.receivable; limit.over -> fin.expense; else -> MaterialTheme.colorScheme.onSurface },
        )
    }
}

@Composable
fun CategoryLine(cat: CategoryTotalRow, totalMinor: Long, selected: Boolean = false, onClick: () -> Unit) {
    val pct = if (totalMinor > 0) ((-cat.total) * 100 / totalMinor).toInt() else 0
    Box(Modifier.background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)) {
        ListRow(
            title = cat.name ?: stringResource(R.string.uncategorized), subtitle = stringResource(R.string.percent, pct),
            leading = { CategoryBadge(cat.systemKey, cat.colorHex) },
            trailing = { MoneyText(-cat.total, cat.currency, style = LifeType.rowMoney) }, onClick = onClick,
        )
    }
}

/** Qarz ro'yxatidagi odam: bitta aniq summa. */
@Composable
fun PersonLine(p: PersonDebt, onClick: () -> Unit) {
    val fin = LocalFinanceColors.current
    val color = when { p.netMinor > 0 -> fin.receivable; p.netMinor < 0 -> fin.payable; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    ListRow(
        title = p.name, titleLines = 2, subtitle = personSubtitle(p), subtitleColor = if (p.overdue) fin.warning else MaterialTheme.colorScheme.onSurfaceVariant,
        leading = { PersonBadge(p.name, color) },
        trailing = { MoneyText(p.netMinor, p.currency, style = LifeType.rowMoney, color = color, showPlus = true) }, onClick = onClick,
    )
}
