package uz.lifeos.app.feature.money

import uz.lifeos.app.feature.home.Sheet
import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import uz.lifeos.app.core.ui.CoverAction
import uz.lifeos.app.feature.spend.txTypeLabel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.PresetEntity
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Category
import uz.lifeos.app.domain.CategoryKind
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.feature.root.LocalContainer

/** Smart Action Presets (F02): widget va bir teginishli yozish uchun. */
class PresetsVm(private val c: AppContainer) : ViewModel() {
    val presets: StateFlow<List<PresetEntity>> = c.db.meta().observePresets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val accounts: StateFlow<List<Account>> = c.ledger.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val categories: StateFlow<List<Category>> = c.ledger.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, type: TxType, amount: Long, account: Account, categoryId: Long?, onError: (Throwable) -> Unit) = viewModelScope.launch {
        try {
            if (name.isBlank()) throw AppError.Validation("name_empty")
            if (amount <= 0) throw AppError.Validation("amount_positive")
            c.db.meta().insertPreset(PresetEntity(name = name.trim(), type = type.name, amountMinor = amount, currency = account.currency,
                accountId = account.id, categoryId = categoryId, sortOrder = presets.value.size))
            c.events.publish(uz.lifeos.app.data.repo.DomainEvent.TransactionsChanged)
        } catch (e: Exception) { onError(e) }
    }

    fun delete(id: Long) = viewModelScope.launch { c.db.meta().deletePreset(id) }

    fun run(p: PresetEntity, onError: (Throwable) -> Unit, onOk: (Long) -> Unit) = viewModelScope.launch {
        try {
            val type = if (p.type == TxType.INCOME.name) TxType.INCOME else TxType.EXPENSE
            onOk(c.ledger.record(type, p.accountId, p.amountMinor, p.categoryId, note = p.name))
        } catch (e: Exception) { onError(e) }
    }

    fun void(id: Long) = viewModelScope.launch { c.ledger.void(id, "undo") }
}

@Composable
fun PresetsScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val vm: PresetsVm = viewModel { PresetsVm(c) }
    val presets by vm.presets.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    var adding by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(title = stringResource(R.string.presets), onBack = onBack, actions = { CoverAction(stringResource(R.string.add)) { adding = true } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(stringResource(R.string.presets_hint), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            if (presets.isEmpty()) item { EmptyState(R.string.no_presets, R.string.add) { adding = true } }
            if (presets.isNotEmpty()) item { Sheet { presets.forEachIndexed { i, p ->
                if (i > 0) uz.lifeos.app.core.ui.RuleLine()
                ListRow(
                    title = p.name,
                    subtitle = accounts.firstOrNull { it.id == p.accountId }?.name,
                    trailing = {
                        MoneyText(if (p.type == TxType.EXPENSE.name) -p.amountMinor else p.amountMinor, p.currency, colored = true)
                        IconButton(onClick = { vm.delete(p.id) }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                    },
                    onClick = {
                        vm.run(p, onError = { e -> snack?.show(err(e)) }) { id ->
                            snack?.show(ctx.getString(R.string.recorded_title, p.name), ctx.getString(R.string.undo)) { vm.void(id) }
                        }
                    },
                )
            } } }
        }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(TxType.EXPENSE) }
        var amountText by remember { mutableStateOf("") }
        var account by remember { mutableStateOf(accounts.firstOrNull { !it.archived }) }
        var category by remember { mutableStateOf<Category?>(null) }
        val amount = parseAmountInput(amountText, account?.currency ?: "UZS")
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.new_preset)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ChoiceDropdown(stringResource(R.string.type), listOf(TxType.EXPENSE, TxType.INCOME), type, { txTypeLabel(ctx, it) }, { type = it; category = null })
                    AmountField(amountText, { amountText = it }, stringResource(R.string.amount))
                    ChoiceDropdown(stringResource(R.string.account), accounts.filter { !it.archived }, account, { it.name }, { account = it })
                    val kind = if (type == TxType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                    ChoiceDropdown(stringResource(R.string.category), categories.filter { it.kind == kind }, category, { it.name }, { category = it })
                }
            },
            confirmButton = {
                FilledTonalButton(enabled = name.isNotBlank() && amount != null && account != null, onClick = {
                    val a = account ?: return@FilledTonalButton
                    vm.add(name, type, amount ?: 0L, a, category?.id) { e -> snack?.show(err(e)) }
                    adding = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
