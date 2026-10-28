package uz.lifeos.app.feature.debts

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.DatePickerButton
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.TextInputDialog
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.repo.DebtSummary
import uz.lifeos.app.data.repo.OverpaymentPolicy
import uz.lifeos.app.data.repo.PersonBalance
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtEventType
import uz.lifeos.engine.debt.DebtStatus
import uz.lifeos.engine.money.Currencies
import uz.lifeos.engine.money.MoneyFormat
import java.time.LocalDate

class DebtsVm(private val c: AppContainer) : ViewModel() {
    val summaries: StateFlow<List<DebtSummary>> = c.debts.observeSummaries().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val accounts: StateFlow<List<Account>> = c.ledger.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun balances(list: List<DebtSummary>): List<PersonBalance> = c.debts.personBalances(list)

    private fun run(onError: (Throwable) -> Unit, block: suspend () -> Unit) = viewModelScope.launch { try { block() } catch (e: Exception) { onError(e) } }

    fun create(person: String, dir: DebtDirection, amount: Long, currency: String, accountId: Long?, due: LocalDate?, note: String, onError: (Throwable) -> Unit) =
        run(onError) { c.debts.create(person, dir, amount, currency, accountId, c.clock.today(), due, note) }

    fun repay(id: Long, amount: Long, accountId: Long?, policy: OverpaymentPolicy, onError: (Throwable) -> Unit, onOk: () -> Unit) =
        run(onError) { c.debts.repay(id, amount, accountId, c.clock.today(), policy); onOk() }

    fun forgive(id: Long, note: String, onError: (Throwable) -> Unit) = run(onError) { c.debts.forgive(id, note) }
    fun adjust(id: Long, signed: Long, note: String, onError: (Throwable) -> Unit) = run(onError) { c.debts.adjust(id, signed, note) }
    fun setDue(id: Long, due: LocalDate?, onError: (Throwable) -> Unit) = run(onError) { c.debts.setDue(id, due) }
}

fun debtStatusLabel(ctx: Context, s: DebtStatus) = ctx.getString(
    when (s) {
        DebtStatus.OPEN -> R.string.ds_open
        DebtStatus.PARTIAL -> R.string.ds_partial
        DebtStatus.SETTLED -> R.string.ds_settled
        DebtStatus.OVERDUE -> R.string.ds_overdue
        DebtStatus.WRITTEN_OFF -> R.string.ds_written_off
    }
)

/** Qarzlar (S20): menga qarzdorlar / men qarzdorman / yopilgan. @see F10 */
@Composable
fun DebtsScreen(nav: NavController) {
    val c = LocalContainer.current
    val vm: DebtsVm = viewModel { DebtsVm(c) }
    val list by vm.summaries.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    val fin = LocalFinanceColors.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }

    val closed = setOf(DebtStatus.SETTLED, DebtStatus.WRITTEN_OFF)
    val shown = when (tab) {
        0 -> list.filter { it.direction == DebtDirection.LENT && it.status !in closed }
        1 -> list.filter { it.direction == DebtDirection.BORROWED && it.status !in closed }
        else -> list.filter { it.status in closed }
    }

    ScreenScaffold(title = stringResource(R.string.debts), onBack = { nav.popBackStack() }, actions = {
        TextButton(onClick = { adding = true }) { Text(stringResource(R.string.add)) }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.debts_owed_to_me)) })
                Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.debts_i_owe)) })
                Tab(tab == 2, { tab = 2 }, text = { Text(stringResource(R.string.debts_closed)) })
            }
            LazyColumn(Modifier.fillMaxSize()) {
                val balances = vm.balances(list)
                if (tab < 2 && balances.isNotEmpty()) {
                    item {
                        SectionCard(Modifier.padding(16.dp), title = stringResource(R.string.net_by_person)) {
                            balances.forEach { b ->
                                Row {
                                    Text(b.name, Modifier.weight(1f))
                                    MoneyText(b.netMinor, b.currency, color = if (b.netMinor > 0) fin.receivable else fin.payable, showPlus = true)
                                }
                            }
                            Text(stringResource(R.string.net_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (shown.isEmpty()) item { EmptyState(R.string.no_debts, R.string.add) { adding = true } }
                items(shown, key = { it.id }) { d ->
                    ListRow(
                        title = d.personName,
                        subtitle = debtStatusLabel(ctx, d.status) + (d.dueDate?.let { " · " + ctx.getString(R.string.due_on, it.toString()) } ?: ""),
                        trailing = { MoneyText(d.outstandingMinor, d.currency, color = if (d.direction == DebtDirection.LENT) fin.receivable else fin.payable) },
                        onClick = { nav.navigate(Routes.debt(d.id)) },
                    )
                }
            }
        }
    }

    if (adding) {
        var person by remember { mutableStateOf("") }
        var dir by remember { mutableStateOf(if (tab == 1) DebtDirection.BORROWED else DebtDirection.LENT) }
        var amount by remember { mutableStateOf("") }
        var noAccount by remember { mutableStateOf(false) }
        var account by remember { mutableStateOf(accounts.firstOrNull { !it.archived }) }
        var currency by remember { mutableStateOf(account?.currency ?: "UZS") }
        var due by remember { mutableStateOf<LocalDate?>(null) }
        var note by remember { mutableStateOf("") }
        val cur = if (noAccount) currency else account?.currency ?: currency
        val minor = parseAmountInput(amount, cur)
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.new_debt)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(person, { person = it }, label = { Text(stringResource(R.string.person)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ChoiceDropdown(stringResource(R.string.direction), DebtDirection.entries, dir,
                        { ctx.getString(if (it == DebtDirection.LENT) R.string.dir_lent else R.string.dir_borrowed) }, { dir = it })
                    AmountField(amount, { amount = it }, stringResource(R.string.amount) + " ($cur)")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(noAccount, { noAccount = it }); Text(stringResource(R.string.no_account_effect))
                    }
                    if (noAccount) ChoiceDropdown(stringResource(R.string.currency), Currencies.all.map { it.code }, currency, { it }, { currency = it })
                    else ChoiceDropdown(stringResource(R.string.account), accounts.filter { !it.archived }, account, { it.name + " · " + it.currency }, { account = it })
                    DatePickerButton(due, { due = it }, stringResource(R.string.due_date), allowClear = true)
                    OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = person.isNotBlank() && minor != null && minor > 0 && (noAccount || account != null), onClick = {
                    vm.create(person, dir, minor ?: 0L, cur, if (noAccount) null else account?.id, due, note) { e -> snack?.show(err(e)) }
                    adding = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Qarz tafsiloti (S21): hodisalar, to'lov, kechirish, tuzatish, eslatma yuborish (N10). */
@Composable
fun DebtDetailScreen(id: Long, onBack: () -> Unit) {
    val c = LocalContainer.current
    val vm: DebtsVm = viewModel { DebtsVm(c) }
    val list by vm.summaries.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val d = list.firstOrNull { it.id == id }
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    val fin = LocalFinanceColors.current
    var repayOpen by rememberSaveable { mutableStateOf(false) }
    var forgiveOpen by rememberSaveable { mutableStateOf(false) }
    var adjustOpen by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(title = d?.personName ?: stringResource(R.string.debts), onBack = onBack) { padding ->
        if (d == null) { Column(Modifier.padding(padding)) { EmptyState(R.string.err_not_found) }; return@ScreenScaffold }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard {
                    Text(ctx.getString(if (d.direction == DebtDirection.LENT) R.string.dir_lent else R.string.dir_borrowed) + " · " + debtStatusLabel(ctx, d.status),
                        style = MaterialTheme.typography.labelLarge)
                    Row { Text(stringResource(R.string.principal), Modifier.weight(1f)); MoneyText(d.principalMinor, d.currency) }
                    Row {
                        Text(stringResource(R.string.outstanding), Modifier.weight(1f))
                        MoneyText(d.outstandingMinor, d.currency, color = if (d.direction == DebtDirection.LENT) fin.receivable else fin.payable)
                    }
                    Text(stringResource(R.string.created_on, d.createdDate.toString()), style = MaterialTheme.typography.bodyMedium)
                    DatePickerButton(d.dueDate, { vm.setDue(d.id, it) { e -> snack?.show(err(e)) } }, stringResource(R.string.due_date), allowClear = true)
                    if (d.note.isNotBlank() && !d.note.startsWith("overpayment:")) Text(d.note, style = MaterialTheme.typography.bodyMedium)
                    if (d.outstandingMinor > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { repayOpen = true }) { Text(stringResource(R.string.repayment)) }
                            OutlinedButton(onClick = { forgiveOpen = true }) { Text(stringResource(R.string.forgive)) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { adjustOpen = true }) { Text(stringResource(R.string.adjust)) }
                        if (d.direction == DebtDirection.LENT && d.outstandingMinor > 0) {
                            TextButton(onClick = { shareReminder(ctx, d) }) { Text(stringResource(R.string.send_reminder)) }
                        }
                    }
                }
            }
            item { Text(stringResource(R.string.history), style = MaterialTheme.typography.titleMedium) }
            items(d.events.reversed(), key = { it.id }) { e ->
                val type = DebtEventType.valueOf(e.type)
                ListRow(
                    title = debtEventLabel(ctx, type),
                    subtitle = e.localDate + (if (e.note.isNotBlank()) " · " + e.note else ""),
                    trailing = { MoneyText(e.amountMinor, d.currency) },
                )
            }
        }
    }

    if (d != null && repayOpen) {
        var amount by remember { mutableStateOf(MoneyFormat.plain(d.outstandingMinor, d.currency)) }
        var noAccount by remember { mutableStateOf(false) }
        val eligible = accounts.filter { !it.archived && it.currency == d.currency }
        var account by remember { mutableStateOf(eligible.firstOrNull()) }
        var policy by remember { mutableStateOf(OverpaymentPolicy.REJECT) }
        val minor = parseAmountInput(amount, d.currency)
        AlertDialog(
            onDismissRequest = { repayOpen = false },
            title = { Text(stringResource(R.string.repayment)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountField(amount, { amount = it }, stringResource(R.string.amount) + " (${d.currency})")
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(noAccount, { noAccount = it }); Text(stringResource(R.string.no_account_effect)) }
                    if (!noAccount) ChoiceDropdown(stringResource(R.string.account), eligible, account, { it.name }, { account = it })
                    if (minor != null && minor > d.outstandingMinor) {
                        Text(stringResource(R.string.overpayment_q), color = fin.warning, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(policy == OverpaymentPolicy.CREATE_REVERSE_DEBT, { policy = if (it) OverpaymentPolicy.CREATE_REVERSE_DEBT else OverpaymentPolicy.REJECT })
                            Text(stringResource(R.string.overpayment_reverse))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = minor != null && minor > 0 && (noAccount || account != null), onClick = {
                    vm.repay(d.id, minor ?: 0L, if (noAccount) null else account?.id, policy, onError = { e -> snack?.show(err(e)) }) {
                        snack?.show(ctx.getString(R.string.saved))
                    }
                    repayOpen = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { repayOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (d != null && forgiveOpen) {
        TextInputDialog(stringResource(R.string.forgive), stringResource(R.string.reason), onDismiss = { forgiveOpen = false }) { note ->
            vm.forgive(d.id, note) { e -> snack?.show(err(e)) }; forgiveOpen = false
        }
    }
    if (d != null && adjustOpen) {
        var amount by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        val minor = parseAmountInput(amount, d.currency)
        AlertDialog(
            onDismissRequest = { adjustOpen = false },
            title = { Text(stringResource(R.string.adjust)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adjust_hint), style = MaterialTheme.typography.bodyMedium)
                    AmountField(amount, { amount = it }, stringResource(R.string.amount))
                    OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.reason)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = minor != null && minor != 0L && note.isNotBlank(), onClick = {
                    vm.adjust(d.id, minor ?: 0L, note) { e -> snack?.show(err(e)) }; adjustOpen = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { adjustOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun debtEventLabel(ctx: Context, t: DebtEventType) = ctx.getString(
    when (t) {
        DebtEventType.CREATE -> R.string.de_create
        DebtEventType.REPAYMENT -> R.string.de_repayment
        DebtEventType.INCREASE -> R.string.de_increase
        DebtEventType.WRITE_OFF -> R.string.de_write_off
        DebtEventType.FORGIVE -> R.string.de_forgive
        DebtEventType.INTEREST_ACCRUAL -> R.string.de_interest
        DebtEventType.ADJUST -> R.string.de_adjust
    }
)

/** Debt Collection Coach (N10): tayyor muloyim matn, tizim ulashish oynasi orqali (Telegram/SMS). */
private fun shareReminder(ctx: Context, d: DebtSummary) {
    val amount = MoneyFormat.format(d.outstandingMinor, d.currency, if (d.currency == "UZS") ctx.getString(R.string.currency_uzs_symbol) else d.currency)
    val text = if (d.dueDate != null) ctx.getString(R.string.coach_text_due, d.personName, amount, d.dueDate.toString())
    else ctx.getString(R.string.coach_text, d.personName, amount)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.send_reminder)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
