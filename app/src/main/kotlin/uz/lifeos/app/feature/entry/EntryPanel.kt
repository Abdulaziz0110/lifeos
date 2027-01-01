package uz.lifeos.app.feature.entry

import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountKeys
import uz.lifeos.app.core.ui.CategoryBadge
import uz.lifeos.app.core.ui.CoverLabel
import uz.lifeos.app.core.ui.DateText
import uz.lifeos.app.core.ui.FitText
import uz.lifeos.app.core.ui.Keypad
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.PickChip
import uz.lifeos.app.core.ui.SegmentBar
import uz.lifeos.app.core.ui.TextInputDialog
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.data.repo.PersonDebt
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Category
import uz.lifeos.app.domain.CategoryKind
import uz.lifeos.app.domain.TxType
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.money.MoneyFormat
import java.time.LocalDate

/** Nima yozilyapti. Qarzning to'rt holati oddiy gap bilan aytiladi. */
enum class EntryMode { SPEND, INCOME, GAVE, TOOK, PAID_ME, I_PAID, TRANSFER }

private enum class Group { SPEND, INCOME, DEBT, TRANSFER }

private val EntryMode.group: Group
    get() = when (this) {
        EntryMode.SPEND -> Group.SPEND
        EntryMode.INCOME -> Group.INCOME
        EntryMode.TRANSFER -> Group.TRANSFER
        else -> Group.DEBT
    }

fun entryModeLabel(ctx: Context, m: EntryMode) = ctx.getString(
    when (m) {
        EntryMode.SPEND -> R.string.em_spend
        EntryMode.INCOME -> R.string.em_income
        EntryMode.GAVE -> R.string.em_gave
        EntryMode.TOOK -> R.string.em_took
        EntryMode.PAID_ME -> R.string.em_paid_me
        EntryMode.I_PAID -> R.string.em_i_paid
        EntryMode.TRANSFER -> R.string.em_transfer
    }
)

/** Saqlangandan keyin: xabar va qaytarish amali. */
data class EntryDone(val message: String, val undo: suspend () -> Unit)

/**
 * Yagona yozish oynasi: katta son, bo'lim, «Saqlash». Ilova ichida ham, vidjetdan ham shu ochiladi.
 * Oxirgi hisob eslab qolinadi, ko'p ishlatilgan bo'lim oldinda turadi.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryPanel(
    c: AppContainer,
    initialMode: EntryMode,
    initialPerson: String = "",
    editTxId: Long = 0L,
    onText: (() -> Unit)? = null,
    onDone: (EntryDone) -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val err = rememberErrorMessage()
    val d = LocalDaftar.current
    val fin = LocalFinanceColors.current
    val scheme = MaterialTheme.colorScheme

    val accounts by remember { c.ledger.observeAccounts() }.collectAsStateWithLifecycle(emptyList())
    val categories by remember { c.ledger.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val use by remember { c.ledger.observeCategoryUse() }.collectAsStateWithLifecycle(emptyList())
    val persons by remember { c.debts.observePersons() }.collectAsStateWithLifecycle(emptyList())
    val settings by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val today = remember { c.clock.today() }

    var mode by rememberSaveable(initialMode) { mutableStateOf(initialMode) }
    var text by rememberSaveable { mutableStateOf("") }
    var person by rememberSaveable { mutableStateOf(initialPerson) }
    var accountId by rememberSaveable { mutableStateOf(0L) }
    var toId by rememberSaveable { mutableStateOf(0L) }
    var toText by rememberSaveable { mutableStateOf("") }
    var untouched by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf(0L) }
    var dateStr by rememberSaveable { mutableStateOf(today.toString()) }
    var dueStr by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var newCategory by rememberSaveable { mutableStateOf(false) }
    var askDuplicate by rememberSaveable { mutableStateOf(false) }
    var loaded by rememberSaveable { mutableStateOf(editTxId == 0L) }

    if (!loaded) LaunchedEffect(editTxId) {
        val t = c.ledger.tx(editTxId)
        val p = c.ledger.postingsOf(editTxId).firstOrNull()
        if (t != null && p != null) {
            mode = if (TxType.of(t.type) == TxType.EXPENSE) EntryMode.SPEND else EntryMode.INCOME
            text = MoneyFormat.plain(Math.abs(p.amountMinor), p.currency).filterNot { it == ' ' || it == '\u00A0' }.replace('.', ',')
            accountId = p.accountId; categoryId = t.categoryId ?: 0L; dateStr = t.localDate; note = t.note
        }
        loaded = true
    }

    val active = accounts.filter { !it.archived }
    val account = active.firstOrNull { it.id == accountId } ?: active.firstOrNull { it.id == settings.lastAccountId }
        ?: active.firstOrNull { it.id == settings.defaultAccountId } ?: active.firstOrNull()
    val currency = account?.currency ?: settings.baseCurrency
    val to = active.firstOrNull { it.id == toId && it.id != account?.id } ?: active.firstOrNull { it.id != account?.id }
    val amount = parseAmountInput(text.trimEnd('+', ','), currency)
    val cross = mode == EntryMode.TRANSFER && to != null && to.currency != currency
    val amountTo = if (cross) parseAmountInput(toText, to?.currency ?: currency) else amount
    val isDebt = mode.group == Group.DEBT
    val repay = mode == EntryMode.PAID_ME || mode == EntryMode.I_PAID
    val match: PersonDebt? = persons.firstOrNull { it.name.equals(person.trim(), ignoreCase = true) && it.currency == currency }
    val valid = loaded && !saving && amount != null && amount > 0 && when (mode) {
        EntryMode.SPEND, EntryMode.INCOME -> account != null
        EntryMode.TRANSFER -> account != null && to != null && amountTo != null && amountTo > 0
        EntryMode.GAVE, EntryMode.TOOK -> person.isNotBlank()
        EntryMode.PAID_ME, EntryMode.I_PAID -> match != null
    }
    val accent = when (mode) {
        EntryMode.SPEND, EntryMode.GAVE, EntryMode.I_PAID -> LightRed
        EntryMode.TRANSFER -> LightBlue
        else -> d.button
    }

    fun save() {
        val a = amount ?: return
        if (saving) return
        saving = true
        scope.launch {
            try {
                val date = LocalDate.parse(dateStr)
                val acc = account?.id
                val moneyAcc = if (untouched) null else acc
                val undo: suspend () -> Unit = when (mode) {
                    EntryMode.SPEND, EntryMode.INCOME -> {
                        val type = if (mode == EntryMode.SPEND) TxType.EXPENSE else TxType.INCOME
                        val cat = categoryId.takeIf { it > 0 }
                        val accId = acc ?: throw AppError.NotFound("account")
                        if (editTxId > 0) {
                            val id = c.ledger.replace(editTxId, type, accId, a, cat, date, note);
                            { c.ledger.void(id, "undo"); c.ledger.unvoid(editTxId) }
                        } else {
                            val id = c.ledger.record(type, accId, a, cat, date, note);
                            { c.ledger.void(id, "undo") }
                        }
                    }
                    EntryMode.TRANSFER -> {
                        val id = c.ledger.transfer(acc ?: throw AppError.NotFound("account"), to?.id ?: throw AppError.Validation("transfer_same_account"), a, amountTo ?: a, 0L, date, note);
                        { c.ledger.void(id, "undo") }
                    }
                    EntryMode.GAVE, EntryMode.TOOK -> {
                        val ids = c.debts.create(person, if (mode == EntryMode.GAVE) DebtDirection.LENT else DebtDirection.BORROWED, a, currency, moneyAcc, date,
                            dueStr.takeIf { it.isNotEmpty() }?.let(LocalDate::parse), note);
                        { c.debts.setVoided(ids, true) }
                    }
                    EntryMode.PAID_ME, EntryMode.I_PAID -> {
                        val p = match ?: throw AppError.Validation("person_required")
                        val ids = c.debts.settle(p.personId, if (mode == EntryMode.PAID_ME) DebtDirection.LENT else DebtDirection.BORROWED, a, currency, moneyAcc, date, note);
                        { c.debts.setVoided(ids, true) }
                    }
                }
                if (acc != null && !untouched) c.settings.update { it.copy(lastAccountId = acc) }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                withContext(Dispatchers.Main.immediate) { onDone(EntryDone(ctx.getString(R.string.saved), undo)) }
            } catch (e: Exception) {
                error = err(e)
            } finally {
                saving = false
            }
        }
    }

    fun trySave() {
        val a = amount ?: return
        val acc = account
        if (editTxId == 0L && acc != null && (mode == EntryMode.SPEND || mode == EntryMode.INCOME)) scope.launch {
            if (c.ledger.looksDuplicate(acc.id, if (mode == EntryMode.SPEND) -a else a)) askDuplicate = true else save()
        } else save()
    }

    fun switchMode(m: EntryMode) {
        if (m.group != mode.group) { categoryId = 0L }
        mode = m; error = null
        if (m == EntryMode.PAID_ME || m == EntryMode.I_PAID) {
            val p = persons.firstOrNull { it.name.equals(person.trim(), ignoreCase = true) }
            if (p == null || (m == EntryMode.PAID_ME) != (p.netMinor > 0)) person = ""
        }
    }

    Column(Modifier.fillMaxSize().background(scheme.background).imePadding()) {
        // ---- muqova: tur, katta son ----
        Column(Modifier.fillMaxWidth().background(d.cover).statusBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close), tint = d.onCover, modifier = Modifier.size(22.dp)) }
                Text(if (editTxId > 0) stringResource(R.string.edit_entry) else entryModeLabel(ctx, mode), style = MaterialTheme.typography.titleLarge, color = d.onCover, modifier = Modifier.weight(1f))
                if (onText != null && editTxId == 0L) IconButton(onClick = onText) {
                    Icon(painterResource(R.drawable.ic_note), stringResource(R.string.capture_title), tint = d.onCoverSoft, modifier = Modifier.size(24.dp))
                }
            }
            if (editTxId == 0L) SegmentBar(Group.entries, mode.group, { g ->
                ctx.getString(when (g) { Group.SPEND -> R.string.seg_spend; Group.INCOME -> R.string.seg_income; Group.DEBT -> R.string.seg_debt; Group.TRANSFER -> R.string.seg_transfer })
            }, { g ->
                switchMode(when (g) { Group.SPEND -> EntryMode.SPEND; Group.INCOME -> EntryMode.INCOME; Group.DEBT -> if (isDebt) mode else EntryMode.GAVE; Group.TRANSFER -> EntryMode.TRANSFER })
            }, onCover = true)
            CoverLabel(onClick = { focus.clearFocus() }) {
                FitText(if (text.isEmpty()) "0" else AmountKeys.pretty(text), LifeType.displayMoney,
                    if (text.isEmpty()) d.labelSoft else scheme.onSurface, align = TextAlign.End)
                val sum = if ('+' in text && amount != null) "= " + MoneyFormat.format(amount, currency, null) else if (currency != "UZS") currency else null
                if (sum != null) Text(sum, style = LifeType.amount, color = d.labelSoft, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
            }
        }

        // ---- tafsilot ----
        Column(Modifier.weight(1f).onFocusChanged { typing = it.hasFocus }.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodyLarge) }
            if (isDebt) {
                val quad = listOf(EntryMode.GAVE, EntryMode.TOOK, EntryMode.PAID_ME, EntryMode.I_PAID)
                quad.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { m -> PickChip(entryModeLabel(ctx, m), mode == m, { switchMode(m) }, Modifier.weight(1f)) }
                    }
                }
                PersonPicker(persons.filter { it.currency == currency }, mode, person, { person = it }) { p ->
                    person = p.name
                    if (repay && text.isEmpty()) text = MoneyFormat.plain(Math.abs(p.netMinor), p.currency).filterNot { it == ' ' || it == '\u00A0' }.replace('.', ',')
                    focus.clearFocus()
                }
            }
            if (mode == EntryMode.SPEND || mode == EntryMode.INCOME) {
                val kind = if (mode == EntryMode.SPEND) CategoryKind.EXPENSE else CategoryKind.INCOME
                val counts = use.associate { it.categoryId to it.n }
                val cats = categories.filter { it.kind == kind && it.systemKey != "adjustment" }.sortedByDescending { counts[it.id] ?: 0 }
                CategoryGrid(cats, categoryId, { categoryId = if (categoryId == it) 0L else it; focus.clearFocus() }, { newCategory = true })
            }
            if (active.isEmpty()) Text(stringResource(R.string.no_accounts_hint), color = scheme.error, style = MaterialTheme.typography.bodyLarge)
            if (active.size > 1 || isDebt) {
                Text(stringResource(when (mode) {
                    EntryMode.SPEND, EntryMode.GAVE, EntryMode.I_PAID, EntryMode.TRANSFER -> R.string.from_where
                    else -> R.string.to_where
                }), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    active.forEach { a ->
                        PickChip(a.name + "  " + formatMoney(a.balanceMinor, a.currency), !untouched && a.id == account?.id, { accountId = a.id; untouched = false })
                    }
                    if (isDebt) PickChip(stringResource(R.string.untouched), untouched, { untouched = true })
                }
            }
            if (mode == EntryMode.TRANSFER) {
                Text(stringResource(R.string.to_where), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    active.filter { it.id != account?.id }.forEach { a -> PickChip(a.name + "  " + formatMoney(a.balanceMinor, a.currency), a.id == to?.id, { toId = a.id }) }
                }
                if (active.size < 2) Text(stringResource(R.string.transfer_need_two), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (cross) uz.lifeos.app.core.ui.AmountField(toText, { toText = it }, stringResource(R.string.amount_received) + " (${to?.currency ?: ""})")
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickChip(stringResource(R.string.today), dateStr == today.toString(), { dateStr = today.toString() })
                PickChip(stringResource(R.string.yesterday), dateStr == today.minusDays(1).toString(), { dateStr = today.minusDays(1).toString() })
                DateChip(dateStr.takeIf { it != today.toString() && it != today.minusDays(1).toString() }, stringResource(R.string.other_day)) { if (it != null) dateStr = it.toString() }
            }
            if (mode == EntryMode.GAVE || mode == EntryMode.TOOK) {
                Text(stringResource(R.string.due_date), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val week = today.plusWeeks(1).toString(); val month = today.plusMonths(1).toString()
                    PickChip(stringResource(R.string.no_date), dueStr.isEmpty(), { dueStr = "" })
                    PickChip(stringResource(R.string.in_week), dueStr == week, { dueStr = week })
                    PickChip(stringResource(R.string.in_month), dueStr == month, { dueStr = month })
                    DateChip(dueStr.takeIf { it.isNotEmpty() && it != week && it != month }, stringResource(R.string.pick_date)) { dueStr = it?.toString() ?: "" }
                }
            }
            OutlinedTextField(note, { note = it.take(200) }, placeholder = { Text(stringResource(R.string.note_hint)) }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
        }

        // ---- klaviatura (harf klaviaturasi ochiq bo'lsa yashirinadi) ----
        if (!(typing && WindowInsets.isImeVisible)) {
            Keypad(
                onKey = { text = AmountKeys.press(text, it); error = null }, decimals = currency != "UZS", saveEnabled = valid,
                saveText = stringResource(R.string.save), saveColor = accent, onSave = ::trySave,
                modifier = Modifier.background(scheme.background).navigationBarsPadding(),
            )
        }
    }

    if (newCategory) TextInputDialog(stringResource(R.string.new_category), stringResource(R.string.name), onDismiss = { newCategory = false }) { name ->
        newCategory = false
        scope.launch {
            try {
                val kind = if (mode == EntryMode.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                categoryId = c.ledger.addCategory(name, kind, CATEGORY_COLORS[Math.floorMod(name.trim().lowercase().hashCode(), CATEGORY_COLORS.size)])
            } catch (e: Exception) { error = err(e) }
        }
    }
    if (askDuplicate) AlertDialog(
        onDismissRequest = { askDuplicate = false },
        text = { Text(stringResource(R.string.duplicate_warning), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onClick = { askDuplicate = false; save() }) { Text(stringResource(R.string.save_anyway), color = fin.receivable) } },
        dismissButton = { TextButton(onClick = { askDuplicate = false }) { Text(stringResource(R.string.cancel), color = scheme.onSurface) } },
    )
}

private val LightRed = androidx.compose.ui.graphics.Color(0xFFBF3027)
private val LightBlue = androidx.compose.ui.graphics.Color(0xFF24529E)
val CATEGORY_COLORS = listOf("#8B5E3C", "#C2417A", "#7A4FD1", "#D9731A", "#4A6A8A", "#5F8F1F", "#2F63CC", "#9A7400")

/** Sana tugmasi: bosilsa kalendar ochiladi. */
@Composable
private fun DateChip(selected: String?, label: String, onPick: (LocalDate?) -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    PickChip(selected?.let { DateText.day(ctx, it) } ?: label, selected != null, { open = true }, icon = R.drawable.ic_calendar)
    if (open) uz.lifeos.app.core.ui.DateDialog(selected?.let(LocalDate::parse), onDismiss = { open = false }) { onPick(it); open = false }
}

@Composable
private fun CategoryGrid(cats: List<Category>, selected: Long, onSelect: (Long) -> Unit, onNew: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var all by rememberSaveable { mutableStateOf(false) }
    // Avval eng ko'p ishlatilgan 7 tasi: hisob va sana ham ko'rinib tursin
    val short = !all && cats.size > 8
    val first = cats.take(7).let { l -> if (selected == 0L || l.any { it.id == selected }) l else l.dropLast(1) + cats.filter { it.id == selected } }
    val cells: List<Category?> = (if (short) first else cats) + listOf(null)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cells.chunked(4).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cat ->
                    val on = cat != null && cat.id == selected
                    Column(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 82.dp).clip(MaterialTheme.shapes.medium).background(if (on) LocalDaftar.current.button else scheme.surfaceContainerLow)
                            .clickable { if (cat != null) onSelect(cat.id) else if (short) all = true else onNew() }.padding(vertical = 8.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (cat == null) Box(Modifier.size(38.dp).clip(MaterialTheme.shapes.small).background(scheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            Icon(painterResource(if (short) R.drawable.ic_down else R.drawable.ic_plus), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        } else CategoryBadge(cat.systemKey, cat.colorHex, 38, selected = on)
                        Text(cat?.name ?: stringResource(if (short) R.string.more_short else R.string.new_short), style = MaterialTheme.typography.labelSmall.let { if (LocalConfiguration.current.screenWidthDp < 350) it.copy(fontSize = 12.sp) else it }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center, color = if (on) androidx.compose.ui.graphics.Color.White else scheme.onSurface)
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Kim bilan: yozsa bo'ladi yoki ro'yxatdan tanlanadi. Qaytarishda faqat qarzi borlar chiqadi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonPicker(persons: List<PersonDebt>, mode: EntryMode, value: String, onChange: (String) -> Unit, onPick: (PersonDebt) -> Unit) {
    val fin = LocalFinanceColors.current
    val focus = LocalFocusManager.current
    val list = when (mode) {
        EntryMode.PAID_ME -> persons.filter { it.netMinor > 0 }
        EntryMode.I_PAID -> persons.filter { it.netMinor < 0 }
        else -> persons
    }
    val q = value.trim()
    val exact = list.any { it.name.equals(q, ignoreCase = true) }
    val shown = if (q.isEmpty() || exact) list else list.filter { it.name.contains(q, ignoreCase = true) }
    OutlinedTextField(
        value, { onChange(it.take(60)) }, placeholder = { Text(stringResource(R.string.who)) }, singleLine = true, textStyle = MaterialTheme.typography.titleMedium,
        leadingIcon = { Icon(painterResource(R.drawable.ic_user), null, modifier = Modifier.size(22.dp)) }, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
    )
    if (list.isEmpty() && (mode == EntryMode.PAID_ME || mode == EntryMode.I_PAID)) {
        Text(stringResource(if (mode == EntryMode.PAID_ME) R.string.nobody_owes_me else R.string.i_owe_nobody), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.take(8).forEach { p ->
            val on = p.name.equals(q, ignoreCase = true)
            Row(
                Modifier.heightIn(min = 44.dp).clip(MaterialTheme.shapes.small)
                    .background(if (on) LocalDaftar.current.button else MaterialTheme.colorScheme.surfaceContainerLow).clickable { onPick(p) }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val white = androidx.compose.ui.graphics.Color.White
                Text(p.name, style = MaterialTheme.typography.labelLarge, color = if (on) white else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (p.netMinor != 0L) Text(formatMoney(p.netMinor, p.currency, showPlus = true), style = LifeType.smallMoney, maxLines = 1, softWrap = false,
                    color = if (on) white else if (p.netMinor > 0) fin.receivable else fin.payable)
            }
        }
    }
}
