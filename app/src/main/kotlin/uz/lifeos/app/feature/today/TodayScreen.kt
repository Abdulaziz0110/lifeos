package uz.lifeos.app.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.ScreenPadding
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.AllowanceAccrualEntity
import uz.lifeos.app.data.db.TaskEntity
import uz.lifeos.app.data.repo.HabitView
import uz.lifeos.app.data.repo.RunningActivity
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Activity
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.app.feature.time.ResolveStopHost
import uz.lifeos.app.feature.time.rememberStopHandler
import uz.lifeos.engine.cashflow.CashflowEngine
import uz.lifeos.engine.cashflow.FutureFlow
import uz.lifeos.engine.cashflow.SafeToSpend
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtStatus
import uz.lifeos.engine.salary.PeriodStatus

enum class RadarKind { DEBT_OVERDUE, SALARY_DUE, SALARY_OVERDUE, TIMER_LONG }

data class RadarItem(val kind: RadarKind, val label: String, val count: Int = 1)

data class TodayState(
    val currency: String = "UZS",
    val liquidMinor: Long = 0L,
    val safe: SafeToSpend? = null,
    val runwayEmpty: String? = null,
    val incomeToday: Long = 0L,
    val expenseToday: Long = 0L,
    val favorites: List<Activity> = emptyList(),
    val radar: List<RadarItem> = emptyList(),
    val allowancePending: List<AllowanceAccrualEntity> = emptyList(),
    val hasAccounts: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayVm(private val c: AppContainer) : ViewModel() {
    private val today = c.clock.today()

    val running: StateFlow<RunningActivity?> = c.time.observeRunning().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val tasks: StateFlow<List<TaskEntity>> = c.plan.observeTodayTasks(5).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val habits: StateFlow<List<HabitView>> = c.plan.observeHabitViews().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val tick = merge(flowOf(Unit), c.events.events)

    val state: StateFlow<TodayState> = combine(
        c.ledger.observeAccounts(),
        c.debts.observeSummaries(),
        c.salary.observePeriodViews(),
        c.settings.settings,
        c.ledger.observeIncome(today, today),
    ) { accounts, debts, periods, settings, income ->
        Inputs(accounts, debts, periods, settings, income)
    }.combine(c.ledger.observeExpense(today, today)) { i, exp -> i to exp }
        .combine(c.time.observeActivities()) { p, acts -> Triple(p.first, p.second, acts) }
        .combine(c.salary.observeAccruals(today, today)) { t, acc -> t to acc }
        .combine(tick.onStart { emit(Unit) }) { v, _ -> v }
        .mapLatest { (t, accruals) ->
            val (i, exp, acts) = t
            val cur = i.settings.baseCurrency
            val liquid = i.accounts.filter { it.liquid && !it.archived && it.currency == cur }.sumOf { it.balanceMinor }
            val nextIncome = c.salary.nextExpectedIncomeDate()
            val obligations = i.debts.filter { it.direction == DebtDirection.BORROWED && it.currency == cur && it.outstandingMinor > 0 }
                .map { FutureFlow(it.dueDate ?: today, -it.outstandingMinor) }
            val safe = CashflowEngine.safeToSpend(liquid, today, nextIncome, obligations, i.settings.reserveMinor)
            val daily = c.ledger.dailyExpenses(cur, 30)
            val avg = if (daily.count { it > 0 } >= 14) daily.sorted()[daily.size / 2] else null
            val runway = avg?.let {
                val pts = CashflowEngine.runway(liquid, today, 60, obligations, it)
                CashflowEngine.firstNegative(pts)?.toString()
            }
            val radar = ArrayList<RadarItem>()
            val overdue = i.debts.filter { it.status == DebtStatus.OVERDUE && it.direction == DebtDirection.LENT }
            if (overdue.isNotEmpty()) radar.add(RadarItem(RadarKind.DEBT_OVERDUE, overdue.first().personName, overdue.size))
            i.periods.firstOrNull { it.summary.status == PeriodStatus.OVERDUE }?.let { radar.add(RadarItem(RadarKind.SALARY_OVERDUE, it.employer.name)) }
                ?: i.periods.firstOrNull { it.summary.status == PeriodStatus.DUE }?.let { radar.add(RadarItem(RadarKind.SALARY_DUE, it.employer.name)) }
            c.time.running()?.let { r ->
                val act = acts.firstOrNull { it.id == r.activityId }
                if (act != null && System.currentTimeMillis() - r.startMs > act.maxExpectedMinutes * 60_000L) radar.add(RadarItem(RadarKind.TIMER_LONG, act.name))
            }
            TodayState(
                currency = cur, liquidMinor = liquid, safe = safe, runwayEmpty = runway,
                incomeToday = i.income.firstOrNull { it.currency == cur }?.total ?: 0L,
                expenseToday = exp.firstOrNull { it.currency == cur }?.total ?: 0L,
                favorites = acts.filter { it.favorite }.take(6), radar = radar,
                allowancePending = accruals.filter { it.status == "PENDING" },
                hasAccounts = i.accounts.any { !it.archived },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayState())

    private data class Inputs(
        val accounts: List<uz.lifeos.app.domain.Account>,
        val debts: List<uz.lifeos.app.data.repo.DebtSummary>,
        val periods: List<uz.lifeos.app.data.repo.PeriodView>,
        val settings: uz.lifeos.app.data.repo.AppSettings,
        val income: List<uz.lifeos.app.data.db.CurrencyTotal>,
    )

    fun start(activityId: Long, onError: (Throwable) -> Unit) = viewModelScope.launch {
        try { c.time.start(activityId, "UI") } catch (e: Exception) { onError(e) }
    }

    fun pause() = viewModelScope.launch { c.time.pauseOrResume("UI") }

    fun toggleTask(t: TaskEntity, done: Boolean) = viewModelScope.launch { c.plan.setDone(t.id, done) }

    fun toggleHabit(h: HabitView) = viewModelScope.launch { c.plan.setHabitToday(h.habit.id, if (h.doneToday) null else "DONE") }

    fun confirmAllowance(a: AllowanceAccrualEntity, ok: Boolean) = viewModelScope.launch {
        c.salary.setAccrualStatus(a.ruleId, java.time.LocalDate.parse(a.localDate), ok)
    }
}

@Composable
fun TodayScreen(nav: NavController) {
    val c = LocalContainer.current
    val vm: TodayVm = viewModel { TodayVm(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val stopHandler = rememberStopHandler()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeroCard(state, onAddAccount = { nav.navigate(Routes.MONEY) }) }
        item {
            ActivityPanel(
                running = running, favorites = state.favorites,
                onStart = { id -> vm.start(id) { e -> snack?.show(err(e)) } },
                onStop = { stopHandler.stop(null) },
                onPause = { vm.pause() },
            )
        }
        if (state.radar.isNotEmpty() || state.allowancePending.isNotEmpty()) {
            item { RadarCard(state, nav, onAllowance = vm::confirmAllowance) }
        }
        item {
            SectionCard(title = stringResource(R.string.today_money)) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.income), style = MaterialTheme.typography.labelSmall)
                        MoneyText(state.incomeToday, state.currency, color = LocalFinanceColors.current.income, showPlus = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.expense), style = MaterialTheme.typography.labelSmall)
                        MoneyText(-state.expenseToday, state.currency, color = LocalFinanceColors.current.expense)
                    }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.today_tasks), action = {
                TextButton(onClick = { nav.navigate(Routes.PLAN) }) { Text(stringResource(R.string.all)) }
            }) {
                if (tasks.isEmpty()) Text(stringResource(R.string.today_no_tasks), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                tasks.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = t.status == "DONE", onCheckedChange = { vm.toggleTask(t, it) })
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (t.dueLocalDate != null && t.dueLocalDate < java.time.LocalDate.now().toString()) {
                            Text(stringResource(R.string.overdue), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        if (habits.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.habits)) {
                    habits.forEach { h ->
                        FilterChip(
                            selected = h.doneToday, onClick = { vm.toggleHabit(h) },
                            label = { Text(stringResource(R.string.habit_chip, h.habit.name, h.streak)) },
                        )
                    }
                }
            }
        }
    }
    ResolveStopHost(stopHandler)
}

@Composable
private fun HeroCard(s: TodayState, onAddAccount: () -> Unit) {
    val fin = LocalFinanceColors.current
    SectionCard {
        Text(stringResource(R.string.safe_to_spend), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val safe = s.safe
        if (!s.hasAccounts) {
            Text(stringResource(R.string.no_accounts_hint), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAddAccount) { Text(stringResource(R.string.add_account)) }
            return@SectionCard
        }
        if (safe != null) {
            MoneyText(safe.perDayMinor, s.currency, style = LifeType.displayMoney,
                color = if (safe.deficitMinor > 0) fin.expense else MaterialTheme.colorScheme.onSurface)
            Text(
                if (safe.horizonAssumed) stringResource(R.string.safe_horizon_30)
                else stringResource(R.string.safe_until_income, safe.daysUntilIncome.toInt()),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (safe.deficitMinor > 0) {
                Text(stringResource(R.string.safe_deficit, formatMoney(safe.deficitMinor, s.currency)), color = fin.expense, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.liquid_balance), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            MoneyText(s.liquidMinor, s.currency)
        }
        s.runwayEmpty?.let {
            Text(stringResource(R.string.runway_empty, it), style = MaterialTheme.typography.bodyMedium, color = fin.warning)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ActivityPanel(
    running: RunningActivity?,
    favorites: List<Activity>,
    onStart: (Long) -> Unit,
    onStop: () -> Unit,
    onPause: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running?.session?.startMs, running?.isPaused) {
        while (running != null && !running.isPaused) { now = System.currentTimeMillis(); delay(1000) }
        now = System.currentTimeMillis()
    }
    SectionCard(title = stringResource(R.string.current_activity)) {
        if (running != null) {
            Text(running.activity.name, style = MaterialTheme.typography.titleMedium)
            val ms = TimeRepository.effectiveMs(running.session, now)
            Text(formatHms(ms), style = LifeType.bigTimer, color = if (running.isPaused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            if (running.isPaused) Text(stringResource(R.string.time_paused), style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStop) { Text(stringResource(R.string.action_stop)) }
                OutlinedButton(onClick = onPause) { Text(stringResource(if (running.isPaused) R.string.action_resume else R.string.action_pause)) }
            }
        } else {
            Text(stringResource(R.string.no_activity_running), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val others = favorites.filter { it.id != running?.activity?.id }
        if (others.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                others.forEach { a ->
                    FilledTonalButton(onClick = { onStart(a.id) }) { Text(a.name) }
                }
            }
        }
    }
}

fun formatHms(ms: Long): String {
    val s = ms / 1000
    return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
}

@Composable
private fun RadarCard(s: TodayState, nav: NavController, onAllowance: (AllowanceAccrualEntity, Boolean) -> Unit) {
    val fin = LocalFinanceColors.current
    SectionCard(title = stringResource(R.string.radar)) {
        s.allowancePending.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.allowance_today_q), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                AssistChip(onClick = { onAllowance(a, true) }, label = { Text(stringResource(R.string.yes)) })
                Spacer(Modifier.width(6.dp))
                AssistChip(onClick = { onAllowance(a, false) }, label = { Text(stringResource(R.string.no)) })
            }
        }
        s.radar.forEach { r ->
            val (text, route) = when (r.kind) {
                RadarKind.DEBT_OVERDUE -> stringResource(R.string.radar_debt_overdue, r.label, r.count) to Routes.DEBTS
                RadarKind.SALARY_DUE -> stringResource(R.string.radar_salary_due, r.label) to Routes.SALARY
                RadarKind.SALARY_OVERDUE -> stringResource(R.string.radar_salary_overdue, r.label) to Routes.SALARY
                RadarKind.TIMER_LONG -> stringResource(R.string.radar_timer_long, r.label) to Routes.TIME
            }
            TextButton(onClick = { nav.navigate(route) }, modifier = Modifier.fillMaxWidth()) {
                Text("• $text", color = if (r.kind == RadarKind.TIMER_LONG) fin.warning else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
