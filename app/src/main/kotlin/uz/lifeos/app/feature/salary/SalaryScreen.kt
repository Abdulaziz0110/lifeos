package uz.lifeos.app.feature.salary

import uz.lifeos.app.core.ui.CoverAction
import uz.lifeos.app.core.ui.PlainButton
import uz.lifeos.app.core.ui.MainButton
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.DatePickerButton
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.TextInputDialog
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.AllowanceAccrualEntity
import uz.lifeos.app.data.db.AllowanceRuleEntity
import uz.lifeos.app.data.db.EmployerEntity
import uz.lifeos.app.data.repo.PeriodView
import uz.lifeos.app.data.repo.SalaryResult
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.engine.money.Currencies
import uz.lifeos.engine.salary.AllowanceMode
import uz.lifeos.engine.salary.PayDayRule
import uz.lifeos.engine.salary.PaymentKind
import uz.lifeos.engine.salary.PeriodStatus
import java.time.LocalDate

class SalaryVm(private val c: AppContainer) : ViewModel() {
    private val today = c.clock.today()
    val employers: StateFlow<List<EmployerEntity>> = c.salary.observeEmployers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val periods: StateFlow<List<PeriodView>> = c.salary.observePeriodViews().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val accounts: StateFlow<List<Account>> = c.ledger.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val rules: StateFlow<List<AllowanceRuleEntity>> = c.salary.observeAllowanceRules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val accruals: StateFlow<List<AllowanceAccrualEntity>> = c.salary.observeAccruals(today.minusDays(40), today).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun run(onError: (Throwable) -> Unit, block: suspend () -> Unit) = viewModelScope.launch {
        try { block() } catch (e: Exception) { onError(e) }
    }

    fun setup(name: String, currency: String, base: Long, payDay: Int, rule: PayDayRule, from: LocalDate, accountId: Long?, onError: (Throwable) -> Unit) =
        run(onError) { c.salary.setup(name, currency, base, payDay, rule, from, accountId) }

    fun addContract(employerId: Long, base: Long, payDay: Int, rule: PayDayRule, from: LocalDate, onError: (Throwable) -> Unit) =
        run(onError) { c.salary.addContract(employerId, base, payDay, rule, from) }

    fun confirmFull(periodId: Long, accountId: Long, onError: (Throwable) -> Unit, onResult: (SalaryResult) -> Unit) =
        run(onError) { onResult(c.salary.confirmFull(periodId, accountId)) }

    fun addPayment(periodId: Long, kind: PaymentKind, amount: Long, accountId: Long, onError: (Throwable) -> Unit) =
        run(onError) { c.salary.addPayment(periodId, kind, amount, accountId) }

    fun skip(periodId: Long, skipped: Boolean, reason: String?, onError: (Throwable) -> Unit) = run(onError) { c.salary.setSkipped(periodId, skipped, reason) }

    fun saveRule(rule: AllowanceRuleEntity, onError: (Throwable) -> Unit) = run(onError) {
        c.salary.saveAllowanceRule(rule)
        c.salary.generateAccruals { c.time.workMinutes(it) }
    }

    fun setAccrual(a: AllowanceAccrualEntity, ok: Boolean, onError: (Throwable) -> Unit) = run(onError) { c.salary.setAccrualStatus(a.ruleId, LocalDate.parse(a.localDate), ok) }

    fun payout(ruleId: Long, accountId: Long, onError: (Throwable) -> Unit, onDone: (Boolean) -> Unit) = run(onError) { onDone(c.salary.payoutAllowance(ruleId, accountId) != null) }
}

/** Maosh markazi (S18) + yo'lkira (S19). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalaryScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val vm: SalaryVm = viewModel { SalaryVm(c) }
    val employers by vm.employers.collectAsStateWithLifecycle()
    val periods by vm.periods.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val accruals by vm.accruals.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    val onError: (Throwable) -> Unit = { e -> snack?.show(err(e)) }

    var setupOpen by rememberSaveable { mutableStateOf(false) }
    var changeFor by remember { mutableStateOf<EmployerEntity?>(null) }
    var payFor by remember { mutableStateOf<PeriodView?>(null) }
    var skipFor by remember { mutableStateOf<PeriodView?>(null) }
    var ruleOpen by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(title = stringResource(R.string.salary), onBack = onBack, actions = { CoverAction(stringResource(R.string.add_employer)) { setupOpen = true } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (employers.isEmpty()) {
                item {
                    SectionCard(title = stringResource(R.string.salary_setup_title)) {
                        Text(stringResource(R.string.salary_setup_text), style = MaterialTheme.typography.bodyMedium)
                        MainButton(stringResource(R.string.salary_setup_button), { setupOpen = true }, Modifier.fillMaxWidth())
                    }
                }
            }
            employers.forEach { emp ->
                val empPeriods = periods.filter { it.employer.id == emp.id }
                val today = c.clock.today().toString()
                val current = empPeriods.filter { it.period.dueLocalDate.substring(0, 7) <= today.substring(0, 7) }.maxByOrNull { it.period.periodKey }
                item(key = "emp-${emp.id}") {
                    SectionCard(title = emp.name, action = { TextButton(onClick = { changeFor = emp }) { Text(stringResource(R.string.change_salary)) } }) {
                        if (current != null) PeriodCard(current, ctx, onFull = {
                            val acc = accounts.firstOrNull { it.id == emp.defaultAccountId && !it.archived } ?: accounts.firstOrNull { it.currency == emp.currency && !it.archived }
                            if (acc == null) snack?.show(ctx.getString(R.string.err_currency_mismatch))
                            else vm.confirmFull(current.period.id, acc.id, onError) { r ->
                                snack?.show(ctx.getString(when (r) {
                                    is SalaryResult.Recorded -> R.string.salary_recorded
                                    SalaryResult.AlreadyRecorded -> R.string.salary_already
                                    SalaryResult.NothingOutstanding -> R.string.salary_nothing
                                }))
                            }
                        }, onPay = { payFor = current }, onSkip = {
                            if (current.period.skipped) vm.skip(current.period.id, false, null, onError) else skipFor = current
                        })
                    }
                }
                item(key = "hist-${emp.id}") { Text(stringResource(R.string.periods_history), style = MaterialTheme.typography.titleMedium) }
                items(empPeriods, key = { "p-${it.period.id}" }) { pv ->
                    ListRow(
                        title = uz.lifeos.app.core.ui.DateText.month(ctx, java.time.YearMonth.parse(pv.period.periodKey)) + " · " + statusLabel(ctx, pv.summary.status),
                        subtitle = stringResource(R.string.period_line, uz.lifeos.app.core.ui.DateText.day(ctx, pv.period.dueLocalDate)),
                        trailing = {
                            Column(horizontalAlignment = Alignment.End) {
                                MoneyText(pv.summary.receivedMinor, emp.currency, color = LocalFinanceColors.current.income)
                                MoneyText(pv.summary.expectedMinor, emp.currency, color = LocalFinanceColors.current.expected, style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        onClick = { payFor = pv },
                    )
                }
            }
            item {
                SectionCard(title = stringResource(R.string.allowance), action = { TextButton(onClick = { ruleOpen = true }) { Text(stringResource(if (rules.isEmpty()) R.string.add else R.string.edit)) } }) {
                    if (rules.isEmpty()) Text(stringResource(R.string.allowance_hint), style = MaterialTheme.typography.bodyMedium)
                    rules.forEach { r ->
                        val list = accruals.filter { it.ruleId == r.id }
                        val confirmed = list.filter { it.status == "CONFIRMED" }
                        Text(r.name + " · " + allowanceModeLabel(ctx, AllowanceMode.valueOf(r.mode)), style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.allowance_unpaid, confirmed.size), modifier = Modifier.weight(1f))
                            MoneyText(confirmed.sumOf { it.amountMinor }, r.currency)
                        }
                        if (confirmed.isNotEmpty()) {
                            MainButton(stringResource(R.string.allowance_mark_paid), {
                                val acc = accounts.firstOrNull { it.id == r.accountId && !it.archived } ?: accounts.firstOrNull { it.currency == r.currency && !it.archived }
                                if (acc == null) snack?.show(ctx.getString(R.string.err_currency_mismatch))
                                else vm.payout(r.id, acc.id, onError) { ok -> if (ok) snack?.show(ctx.getString(R.string.allowance_paid)) }
                            }, Modifier.fillMaxWidth())
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            list.take(14).forEach { a ->
                                AssistChip(onClick = {
                                    if (a.status == "PENDING" || a.status == "SKIPPED") vm.setAccrual(a, true, onError)
                                    else if (a.status == "CONFIRMED") vm.setAccrual(a, false, onError)
                                }, label = { Text(uz.lifeos.app.core.ui.DateText.day(ctx, a.localDate) + " " + accrualMark(a.status)) })
                            }
                        }
                    }
                }
            }
        }
    }

    if (setupOpen) SetupDialog(accounts, onDismiss = { setupOpen = false }) { name, cur, base, day, rule, from, acc ->
        vm.setup(name, cur, base, day, rule, from, acc, onError); setupOpen = false
    }
    changeFor?.let { emp ->
        ContractDialog(emp, onDismiss = { changeFor = null }) { base, day, rule, from ->
            vm.addContract(emp.id, base, day, rule, from, onError); changeFor = null
        }
    }
    payFor?.let { pv ->
        PaymentDialog(pv, accounts.filter { it.currency == pv.employer.currency && !it.archived }, onDismiss = { payFor = null }) { kind, amount, acc ->
            vm.addPayment(pv.period.id, kind, amount, acc, onError); payFor = null
        }
    }
    skipFor?.let { pv ->
        TextInputDialog(title = stringResource(R.string.skip_period), label = stringResource(R.string.reason), onDismiss = { skipFor = null }) { reason ->
            vm.skip(pv.period.id, true, reason, onError); skipFor = null
        }
    }
    if (ruleOpen) AllowanceRuleDialog(rules.firstOrNull(), accounts, onDismiss = { ruleOpen = false }) { r -> vm.saveRule(r, onError); ruleOpen = false }
}

@Composable
private fun PeriodCard(pv: PeriodView, ctx: Context, onFull: () -> Unit, onPay: () -> Unit, onSkip: () -> Unit) {
    val fin = LocalFinanceColors.current
    val cur = pv.employer.currency
    Text(uz.lifeos.app.core.ui.DateText.month(ctx, java.time.YearMonth.parse(pv.period.periodKey)) + " · " + statusLabel(ctx, pv.summary.status), style = MaterialTheme.typography.labelLarge,
        color = if (pv.summary.status == PeriodStatus.OVERDUE) fin.warning else MaterialTheme.colorScheme.onSurfaceVariant)
    Row { Text(stringResource(R.string.expected), Modifier.weight(1f)); MoneyText(pv.summary.expectedMinor, cur, color = fin.expected) }
    Row { Text(stringResource(R.string.received), Modifier.weight(1f)); MoneyText(pv.summary.receivedMinor, cur, color = fin.income) }
    Row { Text(stringResource(R.string.outstanding), Modifier.weight(1f)); MoneyText(pv.summary.outstandingMinor, cur) }
    if (pv.summary.bonusMinor > 0) Row { Text(stringResource(R.string.bonus), Modifier.weight(1f)); MoneyText(pv.summary.bonusMinor, cur, color = fin.income) }
    Text(stringResource(R.string.pay_day_on, uz.lifeos.app.core.ui.DateText.day(ctx, pv.period.dueLocalDate)), style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.expected_not_in_balance), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pv.summary.outstandingMinor > 0 && !pv.period.skipped) MainButton(stringResource(R.string.salary_yes_full), onFull, Modifier.weight(1f))
        PlainButton(stringResource(R.string.add_payment), onPay, Modifier.weight(1f))
    }
    TextButton(onClick = onSkip) { Text(stringResource(if (pv.period.skipped) R.string.unskip_period else R.string.skip_period)) }
}

fun statusLabel(ctx: Context, s: PeriodStatus) = ctx.getString(
    when (s) {
        PeriodStatus.SCHEDULED -> R.string.st_scheduled
        PeriodStatus.DUE -> R.string.st_due
        PeriodStatus.PARTIAL -> R.string.st_partial
        PeriodStatus.RECEIVED -> R.string.st_received
        PeriodStatus.OVERDUE -> R.string.st_overdue
        PeriodStatus.SKIPPED -> R.string.st_skipped
    }
)

private fun accrualMark(status: String) = when (status) {
    "CONFIRMED" -> "✓"; "PAID" -> "✓✓"; "SKIPPED" -> "✕"; else -> "?"
}

fun allowanceModeLabel(ctx: Context, m: AllowanceMode) = ctx.getString(
    when (m) {
        AllowanceMode.EVERY_WORKDAY -> R.string.al_every_workday
        AllowanceMode.WEEKDAYS -> R.string.al_weekdays
        AllowanceMode.MANUAL -> R.string.al_manual
        AllowanceMode.WORK_SESSION -> R.string.al_work_session
    }
)

private fun payDayRuleLabel(ctx: Context, r: PayDayRule) = ctx.getString(
    when (r) {
        PayDayRule.CLAMP_TO_MONTH_END -> R.string.pdr_clamp
        PayDayRule.PREV_BUSINESS_DAY -> R.string.pdr_prev_business
    }
)

@Composable
private fun SetupDialog(accounts: List<Account>, onDismiss: () -> Unit, onSave: (String, String, Long, Int, PayDayRule, LocalDate, Long?) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("UZS") }
    var base by remember { mutableStateOf("") }
    var day by remember { mutableStateOf("10") }
    var rule by remember { mutableStateOf(PayDayRule.CLAMP_TO_MONTH_END) }
    var from by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var account by remember { mutableStateOf(accounts.firstOrNull { !it.archived && it.currency == "UZS" }) }
    val baseMinor = parseAmountInput(base, currency)
    val dayInt = day.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.salary_setup_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.employer)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoiceDropdown(stringResource(R.string.currency), Currencies.all.map { it.code }, currency, { it }, { currency = it; account = accounts.firstOrNull { a -> a.currency == it && !a.archived } })
                AmountField(base, { base = it }, stringResource(R.string.monthly_salary))
                OutlinedTextField(day, { if (it.length <= 2) day = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.pay_day)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoiceDropdown(stringResource(R.string.pay_day_rule), PayDayRule.entries, rule, { payDayRuleLabel(ctx, it) }, { rule = it })
                DatePickerButton(from, { it?.let { d -> from = d } }, stringResource(R.string.effective_from))
                ChoiceDropdown(stringResource(R.string.account), accounts.filter { it.currency == currency && !it.archived }, account, { it.name }, { account = it })
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && baseMinor != null && baseMinor > 0 && dayInt != null && dayInt in 1..31, onClick = {
                onSave(name, currency, baseMinor ?: 0L, dayInt ?: 1, rule, from, account?.id)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ContractDialog(emp: EmployerEntity, onDismiss: () -> Unit, onSave: (Long, Int, PayDayRule, LocalDate) -> Unit) {
    val ctx = LocalContext.current
    var base by remember { mutableStateOf("") }
    var day by remember { mutableStateOf("10") }
    var rule by remember { mutableStateOf(PayDayRule.CLAMP_TO_MONTH_END) }
    var from by remember { mutableStateOf(LocalDate.now().plusMonths(1).withDayOfMonth(1)) }
    val baseMinor = parseAmountInput(base, emp.currency)
    val dayInt = day.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_salary)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.contract_hint), style = MaterialTheme.typography.bodyMedium)
                AmountField(base, { base = it }, stringResource(R.string.monthly_salary))
                OutlinedTextField(day, { if (it.length <= 2) day = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.pay_day)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoiceDropdown(stringResource(R.string.pay_day_rule), PayDayRule.entries, rule, { payDayRuleLabel(ctx, it) }, { rule = it })
                DatePickerButton(from, { it?.let { d -> from = d } }, stringResource(R.string.effective_from))
            }
        },
        confirmButton = {
            TextButton(enabled = baseMinor != null && baseMinor > 0 && dayInt != null && dayInt in 1..31, onClick = {
                onSave(baseMinor ?: 0L, dayInt ?: 1, rule, from)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PaymentDialog(pv: PeriodView, accounts: List<Account>, onDismiss: () -> Unit, onSave: (PaymentKind, Long, Long) -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(PaymentKind.PARTIAL) }
    var amount by remember { mutableStateOf("") }
    var account by remember { mutableStateOf(accounts.firstOrNull { it.id == pv.employer.defaultAccountId } ?: accounts.firstOrNull()) }
    val minor = parseAmountInput(amount, pv.employer.currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_payment) + " · " + pv.period.periodKey) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pv.payments.forEach { p ->
                    Text(paymentKindLabel(ctx, PaymentKind.valueOf(p.kind)) + (if (p.voided) " (" + ctx.getString(R.string.voided) + ")" else ""),
                        style = MaterialTheme.typography.bodyMedium)
                    MoneyText(p.amountMinor, pv.employer.currency)
                }
                ChoiceDropdown(stringResource(R.string.type), listOf(PaymentKind.PARTIAL, PaymentKind.ADVANCE, PaymentKind.REGULAR, PaymentKind.BONUS), kind,
                    { paymentKindLabel(ctx, it) }, { kind = it })
                AmountField(amount, { amount = it }, stringResource(R.string.amount))
                ChoiceDropdown(stringResource(R.string.account), accounts, account, { it.name }, { account = it })
                if (accounts.isEmpty()) Text(stringResource(R.string.err_currency_mismatch), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0 && account != null, onClick = {
                val a = account ?: return@TextButton
                onSave(kind, minor ?: 0L, a.id)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun paymentKindLabel(ctx: Context, k: PaymentKind) = ctx.getString(
    when (k) {
        PaymentKind.REGULAR -> R.string.pk_regular
        PaymentKind.ADVANCE -> R.string.pk_advance
        PaymentKind.PARTIAL -> R.string.pk_partial
        PaymentKind.BONUS -> R.string.pk_bonus
        PaymentKind.CORRECTION -> R.string.pk_correction
    }
)

@Composable
private fun AllowanceRuleDialog(existing: AllowanceRuleEntity?, accounts: List<Account>, onDismiss: () -> Unit, onSave: (AllowanceRuleEntity) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(existing?.name ?: ctx.getString(R.string.cat_allowance)) }
    var amount by remember { mutableStateOf(existing?.let { uz.lifeos.engine.money.MoneyFormat.plain(it.amountMinor, it.currency) } ?: "") }
    var mode by remember { mutableStateOf(existing?.let { AllowanceMode.valueOf(it.mode) } ?: AllowanceMode.EVERY_WORKDAY) }
    var minMinutes by remember { mutableStateOf((existing?.minMinutes ?: 120).toString()) }
    var account by remember { mutableStateOf(accounts.firstOrNull { it.id == existing?.accountId } ?: accounts.firstOrNull { !it.archived && it.currency == "UZS" }) }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    val currency = account?.currency ?: "UZS"
    val minor = parseAmountInput(amount, currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.allowance)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(amount, { amount = it }, stringResource(R.string.amount_per_day))
                ChoiceDropdown(stringResource(R.string.mode), AllowanceMode.entries.filter { it != AllowanceMode.WEEKDAYS }, mode, { allowanceModeLabel(ctx, it) }, { mode = it })
                if (mode == AllowanceMode.WORK_SESSION) {
                    OutlinedTextField(minMinutes, { minMinutes = it.filter(Char::isDigit).take(4) }, label = { Text(stringResource(R.string.min_work_minutes)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                ChoiceDropdown(stringResource(R.string.account), accounts.filter { !it.archived }, account, { it.name }, { account = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(active, { active = it }); Text(stringResource(R.string.active))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0 && name.isNotBlank(), onClick = {
                onSave(AllowanceRuleEntity(id = existing?.id ?: 0L, name = name.trim(), amountMinor = minor ?: 0L, currency = currency, mode = mode.name,
                    minMinutes = minMinutes.toIntOrNull() ?: 120, accountId = account?.id, active = active))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
