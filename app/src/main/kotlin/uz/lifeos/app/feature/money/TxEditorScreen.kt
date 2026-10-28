package uz.lifeos.app.feature.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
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
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.domain.Category
import uz.lifeos.app.domain.CategoryKind
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.feature.root.LocalContainer
import java.time.LocalDate

class TxEditorVm(private val c: AppContainer) : ViewModel() {
    val accounts: StateFlow<List<Account>> = c.ledger.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val categories: StateFlow<List<Category>> = c.ledger.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    suspend fun isDuplicate(accountId: Long, signed: Long) = c.ledger.looksDuplicate(accountId, signed)

    fun save(
        type: TxType, from: Account, to: Account?, amount: Long, amountTo: Long?, fee: Long, categoryId: Long?,
        date: LocalDate, note: String, onError: (Throwable) -> Unit, onOk: (Long) -> Unit,
    ) = viewModelScope.launch {
        try {
            val id = if (type == TxType.TRANSFER) {
                c.ledger.transfer(from.id, (to ?: throw uz.lifeos.app.domain.AppError.Validation("transfer_same_account")).id, amount, amountTo ?: amount, fee, date, note)
            } else c.ledger.record(type, from.id, amount, categoryId, date, note)
            onOk(id)
        } catch (e: Exception) { onError(e) }
    }

    fun void(id: Long) = viewModelScope.launch { c.ledger.void(id, "undo") }
}

/** Tranzaksiya muharriri (S10/S11). Summa maydoni ifodalarni qabul qiladi: `25000+3000`. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TxEditorScreen(initialType: String, onDone: () -> Unit) {
    val c = LocalContainer.current
    val vm: TxEditorVm = viewModel { TxEditorVm(c) }
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val types = listOf(TxType.EXPENSE, TxType.INCOME, TxType.TRANSFER, TxType.REFUND)

    var type by rememberSaveable { mutableStateOf(TxType.of(initialType).takeIf { it in types } ?: TxType.EXPENSE) }
    var fromId by rememberSaveable { mutableStateOf(0L) }
    var toId by rememberSaveable { mutableStateOf(0L) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var amountToText by rememberSaveable { mutableStateOf("") }
    var feeText by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf(0L) }
    var dateStr by rememberSaveable { mutableStateOf(c.clock.today().toString()) }
    var note by rememberSaveable { mutableStateOf("") }
    var dupConfirm by rememberSaveable { mutableStateOf(false) }

    val active = accounts.filter { !it.archived }
    LaunchedEffect(active, settings) {
        if (fromId == 0L && active.isNotEmpty()) fromId = (active.firstOrNull { it.id == settings?.defaultAccountId } ?: active.first()).id
    }
    val from = active.firstOrNull { it.id == fromId }
    val to = active.firstOrNull { it.id == toId }
    val currency = from?.currency ?: "UZS"
    val amount = parseAmountInput(amountText, currency)
    val crossCurrency = type == TxType.TRANSFER && to != null && from != null && to.currency != from.currency
    val amountTo = if (crossCurrency) parseAmountInput(amountToText, to?.currency ?: currency) else amount
    val fee = if (feeText.isBlank()) 0L else parseAmountInput(feeText, currency)
    val kind = if (type == TxType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
    val cats = categories.filter { it.kind == kind && it.systemKey != "adjustment" }
    val valid = from != null && amount != null && amount > 0 &&
        (type != TxType.TRANSFER || (to != null && to.id != from.id && amountTo != null && amountTo > 0 && fee != null))

    fun doSave() {
        val f = from ?: return
        val a = amount ?: return
        vm.save(type, f, to, a, amountTo, fee ?: 0L, categoryId.takeIf { it > 0 && type != TxType.TRANSFER }, LocalDate.parse(dateStr), note,
            onError = { e -> snack?.show(err(e)) }) { id ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            snack?.show(ctx.getString(R.string.saved), ctx.getString(R.string.undo)) { c.appScope.launch { c.ledger.void(id, "undo") } }
            onDone()
        }
    }

    ScreenScaffold(title = stringResource(R.string.new_transaction), onBack = onDone) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                types.forEachIndexed { i, t ->
                    SegmentedButton(selected = type == t, onClick = { type = t }, shape = SegmentedButtonDefaults.itemShape(i, types.size)) {
                        Text(txTypeLabel(ctx, t), maxLines = 1)
                    }
                }
            }
            if (active.isEmpty()) {
                Text(stringResource(R.string.no_accounts_hint), color = MaterialTheme.colorScheme.error)
            }
            AmountField(amountText, { amountText = it }, stringResource(R.string.amount) + " ($currency)",
                isError = amountText.isNotBlank() && (amount == null || amount <= 0),
                supporting = amount?.let { formatMoney(it, currency) })
            ChoiceDropdown(stringResource(if (type == TxType.TRANSFER) R.string.from_account else R.string.account), active, from,
                { it.name + " · " + formatMoneyPlain(it.balanceMinor, it.currency) }, { fromId = it.id })
            if (type == TxType.TRANSFER) {
                ChoiceDropdown(stringResource(R.string.to_account), active.filter { it.id != fromId }, to, { it.name + " · " + it.currency }, { toId = it.id })
                if (crossCurrency) {
                    AmountField(amountToText, { amountToText = it }, stringResource(R.string.amount_received) + " (${to?.currency ?: ""})", isError = amountToText.isNotBlank() && amountTo == null)
                }
                AmountField(feeText, { feeText = it }, stringResource(R.string.fee), isError = fee == null)
            } else {
                Text(stringResource(R.string.category), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.forEach { cat ->
                        FilterChip(selected = categoryId == cat.id, onClick = { categoryId = if (categoryId == cat.id) 0L else cat.id }, label = { Text(cat.name) })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val today = c.clock.today()
                FilterChip(selected = dateStr == today.toString(), onClick = { dateStr = today.toString() }, label = { Text(stringResource(R.string.today)) })
                FilterChip(selected = dateStr == today.minusDays(1).toString(), onClick = { dateStr = today.minusDays(1).toString() }, label = { Text(stringResource(R.string.yesterday)) })
            }
            DatePickerButton(LocalDate.parse(dateStr), { d -> d?.let { dateStr = it.toString() } }, stringResource(R.string.date))
            OutlinedTextField(note, { note = it.take(500) }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = valid,
                onClick = {
                    val f = from ?: return@Button
                    val a = amount ?: return@Button
                    if (type != TxType.TRANSFER) {
                        val signed = if (type == TxType.EXPENSE) -a else a
                        scope.launch {
                            if (vm.isDuplicate(f.id, signed)) dupConfirm = true else doSave()
                        }
                    } else doSave()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }
        }
    }

    if (dupConfirm) {
        AlertDialog(
            onDismissRequest = { dupConfirm = false },
            text = { Text(stringResource(R.string.duplicate_warning)) },
            confirmButton = { TextButton(onClick = { dupConfirm = false; doSave() }) { Text(stringResource(R.string.save_anyway)) } },
            dismissButton = { TextButton(onClick = { dupConfirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun formatMoneyPlain(minor: Long, currency: String): String =
    uz.lifeos.engine.money.MoneyFormat.format(minor, currency, currency)
