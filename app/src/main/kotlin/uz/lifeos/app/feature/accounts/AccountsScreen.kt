package uz.lifeos.app.feature.accounts

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.CoverAction
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.domain.Account
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.feature.entry.EntryMode
import uz.lifeos.app.feature.home.RowRule
import uz.lifeos.app.feature.home.Sheet
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.engine.money.Currencies

@DrawableRes
fun accountIcon(t: AccountType): Int = when (t) {
    AccountType.CASH -> R.drawable.ic_wallet
    AccountType.CARD -> R.drawable.ic_card
    AccountType.BANK -> R.drawable.ic_bank
    AccountType.SAVINGS -> R.drawable.ic_savings
    AccountType.OTHER -> R.drawable.ic_coins
}

fun accountTypeLabel(ctx: Context, t: AccountType): String = ctx.getString(
    when (t) {
        AccountType.CASH -> R.string.acc_cash
        AccountType.CARD -> R.string.acc_card
        AccountType.BANK -> R.string.acc_bank
        AccountType.SAVINGS -> R.string.acc_savings
        AccountType.OTHER -> R.string.acc_other
    }
)

/** Pullarim: naqd, karta va boshqalar. */
@Composable
fun AccountsScreen(nav: NavController) {
    val c = LocalContainer.current
    val accounts by remember { c.ledger.observeAccounts() }.collectAsStateWithLifecycle(null)
    val settings by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    var adding by rememberSaveable { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Account?>(null) }
    var actual by remember { mutableStateOf<Account?>(null) }
    fun act(block: suspend () -> Unit) { c.appScope.launch { try { block() } catch (e: Exception) { snack?.show(err(e)) } } }

    ScreenScaffold(stringResource(R.string.accounts), { nav.popBackStack() }, { CoverAction(stringResource(R.string.add)) { adding = true } }) {
        val list = accounts
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 16.dp)) {
            if (list != null && list.isEmpty()) item { EmptyState(R.string.no_accounts_hint, R.string.add_account) { adding = true } }
            if (!list.isNullOrEmpty()) item {
                Sheet {
                    list.forEachIndexed { i, a ->
                        if (i > 0) RowRule()
                        ListRow(
                            title = a.name,
                            subtitle = listOfNotNull(accountTypeLabel(ctx, a.type).takeIf { it != a.name }, a.last4?.let { "•$it" }, ctx.getString(R.string.main_account).takeIf { a.id == settings.defaultAccountId },
                                ctx.getString(R.string.not_counted).takeIf { !a.liquid }, ctx.getString(R.string.hidden).takeIf { a.archived }).joinToString(" · "),
                            leading = { Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(painterResource(accountIcon(a.type)), null, tint = LocalFinanceColors.current.receivable, modifier = Modifier.size(28.dp)) } },
                            trailing = { MoneyText(a.balanceMinor, a.currency, style = LifeType.rowMoney, colored = a.balanceMinor < 0) }, onClick = { edit = a },
                        )
                    }
                }
            }
            if ((list?.count { !it.archived } ?: 0) > 1) item {
                MainButton(stringResource(R.string.em_transfer), { nav.navigate(Routes.entry(EntryMode.TRANSFER)) }, Modifier.padding(16.dp).fillMaxWidth(), R.drawable.ic_transfer)
            }
        }
    }

    if (adding) AccountDialog(onDismiss = { adding = false }) { name, type, cur, opening, liquid, last4 ->
        adding = false
        act { c.ledger.createAccount(name, type, cur, opening, liquid, last4) }
    }
    edit?.let { a ->
        AccountEditDialog(a, a.id == settings.defaultAccountId, onDismiss = { edit = null },
            onActual = { edit = null; actual = a },
            onSave = { name, liquid, archived, main ->
                edit = null
                act {
                    c.ledger.updateAccount(a.id, name, liquid, archived, a.last4)
                    if (main && !archived) c.settings.update { it.copy(defaultAccountId = a.id) }
                }
            })
    }
    actual?.let { a -> ActualMoneyDialog(a, onDismiss = { actual = null }) }
}

/** Haqiqiy pulni kiritish: cho'ntakni sanab chiqib yoziladi, farqini ilova o'zi topadi. */
@Composable
fun ActualMoneyDialog(a: Account, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val fin = LocalFinanceColors.current
    var text by rememberSaveable { mutableStateOf("") }
    var lost by rememberSaveable { mutableStateOf(true) }
    val v = parseAmountInput(text, a.currency)
    val diff = v?.let { it - a.balanceMinor }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(a.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row { Text(stringResource(R.string.in_app), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); MoneyText(a.balanceMinor, a.currency) }
                AmountField(text, { text = it }, stringResource(R.string.really_have), supporting = v?.let { formatMoney(it, a.currency) })
                if (diff != null && diff != 0L) {
                    Row { Text(stringResource(R.string.difference), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); MoneyText(diff, a.currency, colored = true, showPlus = true) }
                    if (diff < 0) SwitchLine(stringResource(R.string.diff_is_spend), lost) { lost = it }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = v != null && v >= 0, onClick = {
                val value = v ?: return@TextButton
                c.appScope.launch {
                    try {
                        val id = c.ledger.setActual(a.id, value, lost, ctx.getString(R.string.diff_note))
                        if (id == null) snack?.show(ctx.getString(R.string.no_diff))
                        else snack?.show(ctx.getString(R.string.saved), ctx.getString(R.string.undo)) { c.appScope.launch { c.ledger.void(id, "undo") } }
                    } catch (e: Exception) { snack?.show(err(e)) }
                }
                onDismiss()
            }) { Text(stringResource(R.string.save), color = fin.receivable) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurface) } },
    )
}

@Composable
fun SwitchLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked, onChange)
    }
}

@Composable
private fun AccountDialog(onDismiss: () -> Unit, onSave: (String, AccountType, String, Long, Boolean, String?) -> Unit) {
    val ctx = LocalContext.current
    var type by rememberSaveable { mutableStateOf(AccountType.CARD) }
    var name by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf("UZS") }
    var opening by rememberSaveable { mutableStateOf("") }
    var liquid by rememberSaveable { mutableStateOf(true) }
    val openingMinor = if (opening.isBlank()) 0L else parseAmountInput(opening, currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_account)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceDropdown(stringResource(R.string.type), AccountType.entries, type, { accountTypeLabel(ctx, it) }, { type = it; liquid = it != AccountType.SAVINGS })
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, placeholder = { Text(accountTypeLabel(ctx, type)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(opening, { opening = it }, stringResource(R.string.how_much_now), isError = openingMinor == null)
                ChoiceDropdown(stringResource(R.string.currency), Currencies.all.map { it.code }, currency, { it }, { currency = it })
                SwitchLine(stringResource(R.string.count_in_pocket), liquid) { liquid = it }
            }
        },
        confirmButton = {
            TextButton(enabled = openingMinor != null, onClick = { onSave(name.ifBlank { accountTypeLabel(ctx, type) }, type, currency, openingMinor ?: 0L, liquid, null) }) {
                Text(stringResource(R.string.save), color = LocalFinanceColors.current.receivable)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurface) } },
    )
}

@Composable
private fun AccountEditDialog(a: Account, isMain: Boolean, onDismiss: () -> Unit, onActual: () -> Unit, onSave: (String, Boolean, Boolean, Boolean) -> Unit) {
    var name by rememberSaveable { mutableStateOf(a.name) }
    var liquid by rememberSaveable { mutableStateOf(a.liquid) }
    var archived by rememberSaveable { mutableStateOf(a.archived) }
    var main by rememberSaveable { mutableStateOf(isMain) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(a.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MainButton(stringResource(R.string.enter_actual), onActual, Modifier.fillMaxWidth(), R.drawable.ic_coins)
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SwitchLine(stringResource(R.string.count_in_pocket), liquid) { liquid = it }
                if (!isMain) SwitchLine(stringResource(R.string.make_default), main) { main = it }
                SwitchLine(stringResource(R.string.hide_account), archived) { archived = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, liquid, archived, main) }) { Text(stringResource(R.string.save), color = LocalFinanceColors.current.receivable) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurface) } },
    )
}
