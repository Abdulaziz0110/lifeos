package uz.lifeos.app.feature.debts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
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
import uz.lifeos.app.core.ui.Cover
import uz.lifeos.app.core.ui.CoverBar
import uz.lifeos.app.core.ui.CoverLabel
import uz.lifeos.app.core.ui.DateDialog
import uz.lifeos.app.core.ui.DateText
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.FitText
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.core.ui.MoneyText
import uz.lifeos.app.core.ui.PlainButton
import uz.lifeos.app.core.ui.RuleLine
import uz.lifeos.app.core.ui.SegmentBar
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.repo.PersonDebt
import uz.lifeos.app.data.repo.PersonEntry
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.feature.entry.EntryMode
import uz.lifeos.app.feature.home.PersonLine
import uz.lifeos.app.feature.home.RowRule
import uz.lifeos.app.feature.home.Sheet
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtEventType
import uz.lifeos.engine.money.MoneyFormat

data class DebtsState(val loaded: Boolean = false, val currency: String = "UZS", val persons: List<PersonDebt> = emptyList())

class DebtsVm(c: AppContainer) : ViewModel() {
    val state: StateFlow<DebtsState> = combine(c.debts.observePersons(), c.settings.settings) { p, s -> DebtsState(true, s.baseCurrency, p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebtsState())
}

private enum class Filter { ALL, ME, I, CLOSED }

/** Qarzlar: har odamga bitta summa. Yuqorida umumiy haqqim va qarzim. */
@Composable
fun DebtsScreen(nav: NavController, initialFilter: String) {
    val c = LocalContainer.current
    val vm: DebtsVm = viewModel { DebtsVm(c) }
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val fin = LocalFinanceColors.current
    val d = LocalDaftar.current
    var filter by rememberSaveable(initialFilter) { mutableStateOf(when (initialFilter) { "me" -> Filter.ME; "i" -> Filter.I; else -> Filter.ALL }) }
    var query by rememberSaveable { mutableStateOf("") }
    val own = s.persons.filter { it.currency == s.currency }
    val shown = s.persons.filter {
        when (filter) { Filter.ALL -> it.netMinor != 0L; Filter.ME -> it.netMinor > 0; Filter.I -> it.netMinor < 0; Filter.CLOSED -> it.netMinor == 0L } &&
            (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true))
    }

    Column(Modifier.fillMaxSize()) {
        Cover {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.debts), style = MaterialTheme.typography.titleLarge, color = d.onCover)
            }
            CoverLabel {
                Row {
                    Total(stringResource(R.string.owed_to_me), own.filter { it.netMinor > 0 }.sumOf { it.netMinor }, s.currency, fin.receivable, Modifier.weight(1f)) { filter = Filter.ME }
                    Spacer(Modifier.width(12.dp))
                    Total(stringResource(R.string.i_owe), -own.filter { it.netMinor < 0 }.sumOf { it.netMinor }, s.currency, fin.payable, Modifier.weight(1f)) { filter = Filter.I }
                }
            }
            Spacer(Modifier.height(12.dp))
            SegmentBar(Filter.entries, filter, {
                ctx.getString(when (it) { Filter.ALL -> R.string.all; Filter.ME -> R.string.owed_to_me; Filter.I -> R.string.i_owe; Filter.CLOSED -> R.string.debts_closed })
            }, { filter = it }, onCover = true)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)) {
            if (s.persons.size > 7) item(key = "search") {
                OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.search_person)) }, singleLine = true,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, modifier = Modifier.size(20.dp)) },
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            }
            if (s.loaded && shown.isEmpty()) item(key = "empty") {
                EmptyState(when {
                    query.isNotBlank() -> R.string.person_not_found
                    filter == Filter.ME -> R.string.nobody_owes_me
                    filter == Filter.I -> R.string.i_owe_nobody
                    filter == Filter.CLOSED -> R.string.no_closed
                    else -> R.string.no_debts
                })
            }
            if (shown.isNotEmpty()) item(key = "list") {
                Sheet { shown.forEachIndexed { i, p -> if (i > 0) RowRule(); PersonLine(p) { nav.navigate(Routes.person(p.personId)) } } }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(stringResource(R.string.em_gave), { nav.navigate(Routes.entry(EntryMode.GAVE)) }, Modifier.weight(1f), R.drawable.ic_out, container = Color(0xFFBF3027))
            MainButton(stringResource(R.string.em_took), { nav.navigate(Routes.entry(EntryMode.TOOK)) }, Modifier.weight(1f), R.drawable.ic_in)
        }
    }
}

@Composable
private fun Total(title: String, minor: Long, currency: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = LocalDaftar.current.labelSoft)
        FitText(formatMoney(minor, currency), LifeType.headMoney, if (minor == 0L) LocalDaftar.current.labelSoft else color)
    }
}

@Composable
fun personSubtitle(p: PersonDebt): String {
    val ctx = LocalContext.current
    return when {
        p.netMinor == 0L -> ctx.getString(R.string.settled)
        p.overdue && p.due != null -> ctx.getString(R.string.overdue_since, DateText.exact(ctx, p.due))
        p.due != null -> ctx.getString(R.string.due_until, DateText.exact(ctx, p.due))
        p.netMinor > 0 -> ctx.getString(R.string.must_give_me)
        else -> ctx.getString(R.string.must_give)
    }
}

/** Odam sahifasi: qoldiq, qaytarish va hamma yozuvlar (daftar varag'i). */
@Composable
fun PersonScreen(personId: Long, nav: NavController) {
    val c = LocalContainer.current
    val flow = remember(personId) { c.debts.observePerson(personId) }
    val all by flow.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val fin = LocalFinanceColors.current
    val d = LocalDaftar.current
    var currency by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var forgive by rememberSaveable { mutableStateOf(false) }
    var dueOpen by rememberSaveable { mutableStateOf(false) }
    var remove by remember { mutableStateOf<PersonEntry?>(null) }
    val list = all
    val p = list?.firstOrNull { it.currency == currency } ?: list?.firstOrNull { it.netMinor != 0L } ?: list?.firstOrNull()

    fun act(block: suspend () -> Unit) { scope.launch { try { block() } catch (e: Exception) { snack?.show(err(e)) } } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxWidth().background(d.cover).statusBarsPadding().padding(bottom = 16.dp)) {
            CoverBar(p?.name ?: "", { nav.popBackStack() }, {
                val phone = p?.phone
                if (phone != null) IconButton(onClick = { dial(ctx, phone) }) { Icon(painterResource(R.drawable.ic_phone), stringResource(R.string.call), modifier = Modifier.size(22.dp)) }
                if (p != null) Box {
                    IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_actions), modifier = Modifier.size(24.dp)) }
                    DropdownMenu(menu, { menu = false }) {
                        MenuRow(R.string.person_edit, R.drawable.ic_edit) { menu = false; edit = true }
                        if (p.netMinor != 0L) {
                            MenuRow(R.string.due_date, R.drawable.ic_calendar) { menu = false; dueOpen = true }
                            MenuRow(R.string.forgive, R.drawable.ic_check) { menu = false; forgive = true }
                        }
                    }
                }
            }, Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            if (p != null) Column(Modifier.padding(horizontal = 16.dp)) {
                if (list != null && list.size > 1) {
                    SegmentBar(list.map { it.currency }, p.currency, { it }, { currency = it }, onCover = true)
                    Spacer(Modifier.height(10.dp))
                }
                val color = when { p.netMinor > 0 -> fin.receivable; p.netMinor < 0 -> fin.payable; else -> d.labelSoft }
                CoverLabel {
                    Text(personSubtitle(p), style = MaterialTheme.typography.labelLarge, color = if (p.overdue) fin.warning else d.labelSoft)
                    FitText(formatMoney(Math.abs(p.netMinor), p.currency), LifeType.displayMoney, color)
                }
            }
        }
        if (p == null) { if (list != null) EmptyState(R.string.err_not_found); return@Column }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 14.dp)) {
            if (p.netMinor != 0L) item(key = "main") {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val me = p.netMinor > 0
                    MainButton(stringResource(if (me) R.string.em_paid_me else R.string.em_i_paid),
                        { nav.navigate(Routes.entry(if (me) EntryMode.PAID_ME else EntryMode.I_PAID, p.name)) }, Modifier.weight(1f), if (me) R.drawable.ic_in else R.drawable.ic_out)
                    if (me) PlainButton(stringResource(R.string.send_reminder), { shareReminder(ctx, p) }, Modifier.weight(1f), R.drawable.ic_chat)
                }
            }
            item(key = "ledger") {
                Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .drawBehind { val x = 92.dp.toPx(); drawLine(d.margin, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx()) }) {
                    p.entries.forEachIndexed { i, e -> if (i > 0) RuleLine(); EntryRow(e, p.currency) { remove = e } }
                }
            }
        }
        Row(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(stringResource(R.string.em_gave), { nav.navigate(Routes.entry(EntryMode.GAVE, p.name)) }, Modifier.weight(1f), R.drawable.ic_out, container = Color(0xFFBF3027))
            MainButton(stringResource(R.string.em_took), { nav.navigate(Routes.entry(EntryMode.TOOK, p.name)) }, Modifier.weight(1f), R.drawable.ic_in)
        }
    }

    if (p == null) return
    if (edit) PersonDialog(p, onDismiss = { edit = false }) { name, phone -> edit = false; act { c.debts.updatePerson(personId, name, phone) } }
    if (dueOpen) DateDialog(p.due, onDismiss = { dueOpen = false }, allowClear = true) { dueOpen = false; act { c.debts.setDue(personId, p.currency, it) } }
    if (forgive) Ask(stringResource(R.string.forgive_q, formatMoney(Math.abs(p.netMinor), p.currency)), stringResource(R.string.forgive), { forgive = false }) {
        forgive = false
        act {
            val ids = c.debts.forgive(personId, p.currency, "")
            snack?.show(ctx.getString(R.string.saved), ctx.getString(R.string.undo)) { c.appScope.launch { c.debts.setVoided(ids, true) } }
        }
    }
    remove?.let { e ->
        Ask(entryTitle(ctx, e) + "  " + formatMoney(Math.abs(e.signedMinor), p.currency) + "\n" + stringResource(if (e.touchesMoney) R.string.delete_entry_money_q else R.string.delete_entry_q),
            stringResource(R.string.delete), { remove = null }) {
            remove = null
            act {
                c.debts.setVoided(e.eventIds, true)
                snack?.show(ctx.getString(R.string.deleted), ctx.getString(R.string.undo)) { c.appScope.launch { c.debts.setVoided(e.eventIds, false) } }
                if (p.entries.size == 1 && list?.size == 1) nav.popBackStack()
            }
        }
    }
}

@Composable
private fun MenuRow(text: Int, icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(text), style = MaterialTheme.typography.bodyLarge) }, onClick = onClick,
        leadingIcon = { Icon(painterResource(icon), null, modifier = Modifier.size(20.dp)) })
}

/** Daftar qatori: chapda sana, qizil hoshiyadan keyin nima bo'lgani va summa. */
@Composable
private fun EntryRow(e: PersonEntry, currency: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val fin = LocalFinanceColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(DateText.day(ctx, e.date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(92.dp).padding(start = 10.dp, end = 2.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(entryTitle(ctx, e), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            val sub = listOfNotNull(e.note.takeIf { it.isNotBlank() }, e.due?.let { ctx.getString(R.string.due_until, DateText.exact(ctx, it)) }).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        MoneyText(e.signedMinor, currency, Modifier.padding(start = 6.dp, end = 12.dp), style = LifeType.rowMoney, showPlus = true, color = when { e.type != DebtEventType.CREATE -> MaterialTheme.colorScheme.onSurface; e.signedMinor >= 0 -> fin.receivable; else -> fin.payable })
    }
}

fun entryTitle(ctx: Context, e: PersonEntry): String = ctx.getString(
    when (e.type) {
        DebtEventType.CREATE, DebtEventType.INCREASE -> if (e.direction == DebtDirection.LENT) R.string.er_gave else R.string.er_took
        DebtEventType.REPAYMENT -> if (e.direction == DebtDirection.LENT) R.string.er_paid_me else R.string.er_i_paid
        DebtEventType.FORGIVE, DebtEventType.WRITE_OFF -> R.string.er_forgiven
        DebtEventType.INTEREST_ACCRUAL, DebtEventType.ADJUST -> R.string.er_fixed
    }
)

@Composable
private fun Ask(text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurface) } })
}

@Composable
private fun PersonDialog(p: PersonDebt, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(p.name) }
    var phone by rememberSaveable { mutableStateOf(p.phone ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.person_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text(stringResource(R.string.phone)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, phone) }) { Text(stringResource(R.string.save), color = LocalFinanceColors.current.receivable) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurface) } },
    )
}

private fun dial(ctx: Context, phone: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))) } catch (e: ActivityNotFoundException) { }
}

/** Muloyim eslatma matni, Telegram yoki SMS orqali yuboriladi. */
private fun shareReminder(ctx: Context, p: PersonDebt) {
    val amount = MoneyFormat.format(Math.abs(p.netMinor), p.currency, if (p.currency == "UZS") ctx.getString(R.string.currency_uzs_symbol) else p.currency)
    val text = if (p.due != null) ctx.getString(R.string.coach_text_due, p.name, amount, DateText.exact(ctx, p.due)) else ctx.getString(R.string.coach_text, p.name, amount)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.send_reminder)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
