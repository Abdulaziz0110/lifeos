package uz.lifeos.app.feature.money

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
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
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.ScreenPadding
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.CategoryTotalRow
import uz.lifeos.app.data.db.CurrencyTotal
import uz.lifeos.app.data.db.TxListRow
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.domain.TxStatus
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.engine.money.Currencies
import java.time.YearMonth

data class MonthSummary(
    val month: YearMonth,
    val income: List<CurrencyTotal>,
    val expense: List<CurrencyTotal>,
    val categories: List<CategoryTotalRow>,
    val tx: List<TxListRow>,
    val prevExpense: List<CurrencyTotal>,
)

/**
 * Pul bosh sahifasi: hisoblar, oylik kirim/chiqim/sof (doimiy jadvallar ustida sana filtri — tamoyil A),
 * kategoriyalar, tranzaksiyalar. @see F11 @see F16
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoneyVm(private val c: AppContainer) : ViewModel() {
    val month = MutableStateFlow(YearMonth.from(c.clock.today()))
    val accounts: StateFlow<List<Account>> = c.ledger.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val summary: StateFlow<MonthSummary?> = month.flatMapLatest { m ->
        val from = m.atDay(1)
        val to = m.atEndOfMonth()
        val prev = m.minusMonths(1)
        combine(
            c.ledger.observeIncome(from, to),
            c.ledger.observeExpense(from, to),
            c.ledger.observeCategoryExpense(from, to),
            c.ledger.observeTxList(from, to),
            c.ledger.observeExpense(prev.atDay(1), prev.atEndOfMonth()),
        ) { inc, exp, cats, tx, prevExp -> MonthSummary(m, inc, exp, cats, tx, prevExp) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun shift(months: Long) { month.value = month.value.plusMonths(months) }

    fun createAccount(name: String, type: AccountType, currency: String, opening: Long, liquid: Boolean, last4: String?, onError: (Throwable) -> Unit, onOk: () -> Unit) =
        viewModelScope.launch {
            try { c.ledger.createAccount(name, type, currency, opening, liquid, last4); onOk() } catch (e: Exception) { onError(e) }
        }

    fun updateAccount(a: Account, name: String, liquid: Boolean, archived: Boolean, last4: String?, onError: (Throwable) -> Unit) = viewModelScope.launch {
        try { c.ledger.updateAccount(a.id, name, liquid, archived, last4) } catch (e: Exception) { onError(e) }
    }

    fun reconcile(accountId: Long, actual: Long, reason: String, onError: (Throwable) -> Unit, onOk: (Boolean) -> Unit) = viewModelScope.launch {
        try { onOk(c.ledger.reconcile(accountId, actual, reason) != null) } catch (e: Exception) { onError(e) }
    }

    fun void(id: Long, onError: (Throwable) -> Unit, onOk: () -> Unit) = viewModelScope.launch {
        try { c.ledger.void(id, "user"); onOk() } catch (e: Exception) { onError(e) }
    }

    fun unvoid(id: Long, onError: (Throwable) -> Unit) = viewModelScope.launch {
        try { c.ledger.unvoid(id) } catch (e: Exception) { onError(e) }
    }

    fun setDefaultAccount(id: Long) = viewModelScope.launch { c.settings.update { it.copy(defaultAccountId = id) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoneyScreen(nav: NavController) {
    val c = LocalContainer.current
    val vm: MoneyVm = viewModel { MoneyVm(c) }
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    val fin = LocalFinanceColors.current
    var newAccount by rememberSaveable { mutableStateOf(false) }
    var editAccount by remember { mutableStateOf<Account?>(null) }
    var openTx by remember { mutableStateOf<TxListRow?>(null) }
    val base = settings?.baseCurrency ?: "UZS"

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { nav.navigate(Routes.txEditor(TxType.EXPENSE.name)) }) { Text(stringResource(R.string.add_expense)) }
                FilledTonalButton(onClick = { nav.navigate(Routes.txEditor(TxType.INCOME.name)) }) { Text(stringResource(R.string.add_income)) }
                OutlinedButton(onClick = { nav.navigate(Routes.txEditor(TxType.TRANSFER.name)) }) { Text(stringResource(R.string.transfer)) }
                OutlinedButton(onClick = { nav.navigate(Routes.SALARY) }) { Text(stringResource(R.string.salary)) }
                OutlinedButton(onClick = { nav.navigate(Routes.DEBTS) }) { Text(stringResource(R.string.debts)) }
                OutlinedButton(onClick = { nav.navigate(Routes.PRESETS) }) { Text(stringResource(R.string.presets)) }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.accounts), action = {
                TextButton(onClick = { newAccount = true }) { Text(stringResource(R.string.add_account)) }
            }) {
                if (accounts.isEmpty()) EmptyState(R.string.no_accounts_hint)
                val active = accounts.filter { !it.archived }
                active.forEach { a ->
                    ListRow(
                        title = a.name + if (a.id == settings?.defaultAccountId) " ★" else "",
                        subtitle = accountTypeLabel(ctx, a.type) + (a.last4?.let { " •$it" } ?: "") + if (!a.liquid) " · " + ctx.getString(R.string.not_liquid) else "",
                        trailing = { MoneyText(a.balanceMinor, a.currency, colored = a.balanceMinor < 0) },
                        onClick = { editAccount = a },
                    )
                }
                val totals = active.filter { it.liquid }.groupBy { it.currency }.map { (cur, l) -> cur to l.sumOf { it.balanceMinor } }
                totals.forEach { (cur, sum) ->
                    Row { Text(stringResource(R.string.total_liquid, cur), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge); MoneyText(sum, cur) }
                }
                val archived = accounts.count { it.archived }
                if (archived > 0) Text(stringResource(R.string.archived_count, archived), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val s = summary
        if (s != null) {
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_month)) }
                        Text(s.month.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month)) }
                    }
                    val currencies = (s.income.map { it.currency } + s.expense.map { it.currency } + base).distinct()
                    currencies.forEach { cur ->
                        val inc = s.income.firstOrNull { it.currency == cur }?.total ?: 0L
                        val exp = s.expense.firstOrNull { it.currency == cur }?.total ?: 0L
                        if (cur != base && inc == 0L && exp == 0L) return@forEach
                        Row { Text(stringResource(R.string.income), Modifier.weight(1f)); MoneyText(inc, cur, color = fin.income, showPlus = true) }
                        Row { Text(stringResource(R.string.expense), Modifier.weight(1f)); MoneyText(-exp, cur, color = fin.expense) }
                        Row { Text(stringResource(R.string.net), Modifier.weight(1f)); MoneyText(inc - exp, cur, colored = true, showPlus = true) }
                        val prev = s.prevExpense.firstOrNull { it.currency == cur }?.total ?: 0L
                        if (prev > 0) {
                            val pct = (exp - prev) * 100 / prev
                            Text(stringResource(R.string.vs_prev_month, (if (pct > 0) "+" else "") + pct + "%"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(stringResource(R.string.debts_not_in_report), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (s.categories.isNotEmpty()) {
                item {
                    SectionCard(title = stringResource(R.string.by_category)) {
                        val max = s.categories.maxOf { kotlin.math.abs(it.total) }.coerceAtLeast(1L)
                        s.categories.take(10).forEach { row ->
                            Column {
                                Row {
                                    Text(row.name ?: stringResource(R.string.uncategorized), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    MoneyText(-row.total, row.currency)
                                }
                                Box(Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                    Box(Modifier.fillMaxWidth((kotlin.math.abs(row.total).toFloat() / max).coerceIn(0f, 1f)).fillMaxHeight().background(fin.expense))
                                }
                            }
                        }
                    }
                }
            }
            item { Text(stringResource(R.string.transactions), style = MaterialTheme.typography.titleMedium) }
            if (s.tx.isEmpty()) item { EmptyState(R.string.no_transactions) }
            items(s.tx, key = { it.id }) { t -> TxRow(t, onClick = { openTx = t }) }
        }
    }

    if (newAccount) AccountDialog(onDismiss = { newAccount = false }) { name, type, cur, opening, liquid, last4 ->
        vm.createAccount(name, type, cur, opening, liquid, last4, onError = { e -> snack?.show(err(e)) }) { newAccount = false }
    }

    editAccount?.let { a ->
        AccountEditDialog(
            a, isDefault = a.id == settings?.defaultAccountId,
            onDismiss = { editAccount = null },
            onSave = { name, liquid, archived, last4 -> vm.updateAccount(a, name, liquid, archived, last4) { e -> snack?.show(err(e)) }; editAccount = null },
            onReconcile = { actual, reason ->
                vm.reconcile(a.id, actual, reason, onError = { e -> snack?.show(err(e)) }) { changed ->
                    snack?.show(ctx.getString(if (changed) R.string.reconciled else R.string.reconcile_no_diff))
                }
                editAccount = null
            },
            onMakeDefault = { vm.setDefaultAccount(a.id); editAccount = null },
        )
    }

    openTx?.let { t ->
        AlertDialog(
            onDismissRequest = { openTx = null },
            title = { Text(txTypeLabel(ctx, TxType.of(t.type))) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (t.firstAmount != null && t.currency != null) MoneyText(t.firstAmount, t.currency, colored = true, showPlus = true)
                    Text(t.localDate)
                    t.categoryName?.let { Text(it) }
                    t.accounts?.let { Text(it) }
                    if (t.note.isNotBlank()) Text(t.note)
                    if (t.status == TxStatus.VOIDED.name) Text(stringResource(R.string.voided), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                if (t.status == TxStatus.POSTED.name && !t.type.startsWith("DEBT_")) {
                    TextButton(onClick = {
                        vm.void(t.id, onError = { e -> snack?.show(err(e)) }) {
                            snack?.show(ctx.getString(R.string.tx_voided), ctx.getString(R.string.undo)) { vm.unvoid(t.id) { e -> snack?.show(err(e)) } }
                        }
                        openTx = null
                    }) { Text(stringResource(R.string.void_tx)) }
                } else if (t.status == TxStatus.VOIDED.name) {
                    TextButton(onClick = { vm.unvoid(t.id) { e -> snack?.show(err(e)) }; openTx = null }) { Text(stringResource(R.string.restore)) }
                }
            },
            dismissButton = { TextButton(onClick = { openTx = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun TxRow(t: TxListRow, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val voided = t.status == TxStatus.VOIDED.name
    ListRow(
        title = (t.categoryName ?: txTypeLabel(ctx, TxType.of(t.type))) + if (t.note.isNotBlank()) " · ${t.note}" else "",
        subtitle = t.localDate + (t.accounts?.let { " · $it" } ?: "") + if (voided) " · " + ctx.getString(R.string.voided) else "",
        trailing = {
            if (t.firstAmount != null && t.currency != null) {
                val shown = if (TxType.of(t.type) == TxType.TRANSFER) kotlin.math.abs(t.firstAmount) else t.firstAmount
                MoneyText(shown, t.currency, colored = !voided && TxType.of(t.type) != TxType.TRANSFER, showPlus = true,
                    style = uz.lifeos.app.core.ui.LifeType.amount.copy(textDecoration = if (voided) TextDecoration.LineThrough else null))
            }
        },
        onClick = onClick,
    )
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

fun accountTypeLabel(ctx: Context, t: AccountType): String = ctx.getString(
    when (t) {
        AccountType.CASH -> R.string.acc_cash
        AccountType.CARD -> R.string.acc_card
        AccountType.BANK -> R.string.acc_bank
        AccountType.SAVINGS -> R.string.acc_savings
        AccountType.OTHER -> R.string.acc_other
    }
)

@Composable
fun AccountDialog(onDismiss: () -> Unit, onSave: (String, AccountType, String, Long, Boolean, String?) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.CASH) }
    var currency by remember { mutableStateOf("UZS") }
    var opening by remember { mutableStateOf("") }
    var liquid by remember { mutableStateOf(true) }
    var last4 by remember { mutableStateOf("") }
    val openingMinor = if (opening.isBlank()) 0L else parseAmountInput(opening, currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_account)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoiceDropdown(stringResource(R.string.type), AccountType.entries, type, { accountTypeLabel(ctx, it) }, { type = it })
                ChoiceDropdown(stringResource(R.string.currency), Currencies.all.map { it.code }, currency, { it }, { currency = it })
                AmountField(opening, { opening = it }, stringResource(R.string.opening_balance), isError = openingMinor == null)
                if (type == AccountType.CARD) {
                    OutlinedTextField(last4, { if (it.length <= 4 && it.all(Char::isDigit)) last4 = it }, label = { Text(stringResource(R.string.last4)) },
                        supportingText = { Text(stringResource(R.string.last4_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(liquid, { liquid = it }); Text(stringResource(R.string.liquid))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && openingMinor != null, onClick = {
                onSave(name, type, currency, openingMinor ?: 0L, liquid, last4.takeIf { it.length == 4 })
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AccountEditDialog(
    a: Account,
    isDefault: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Boolean, Boolean, String?) -> Unit,
    onReconcile: (Long, String) -> Unit,
    onMakeDefault: () -> Unit,
) {
    var name by remember { mutableStateOf(a.name) }
    var liquid by remember { mutableStateOf(a.liquid) }
    var archived by remember { mutableStateOf(a.archived) }
    var actual by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val actualMinor = parseAmountInput(actual, a.currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(a.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row { Text(stringResource(R.string.balance), Modifier.weight(1f)); MoneyText(a.balanceMinor, a.currency) }
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(liquid, { liquid = it }); Text(stringResource(R.string.liquid)) }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(archived, { archived = it }); Text(stringResource(R.string.archive)) }
                if (archived && a.balanceMinor != 0L) Text(stringResource(R.string.archive_nonzero_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { onSave(name, liquid, archived, a.last4) }) { Text(stringResource(R.string.save)) }
                if (!isDefault) TextButton(onClick = onMakeDefault) { Text(stringResource(R.string.make_default)) }
                Text(stringResource(R.string.reconcile_title), style = MaterialTheme.typography.titleMedium)
                AmountField(actual, { actual = it }, stringResource(R.string.actual_balance))
                if (actualMinor != null) {
                    Row { Text(stringResource(R.string.difference), Modifier.weight(1f)); MoneyText(actualMinor - a.balanceMinor, a.currency, colored = true, showPlus = true) }
                }
                OutlinedTextField(reason, { reason = it }, label = { Text(stringResource(R.string.reason)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(enabled = actualMinor != null && reason.isNotBlank(), onClick = { onReconcile(actualMinor ?: 0L, reason) }) {
                    Text(stringResource(R.string.reconcile_apply))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
