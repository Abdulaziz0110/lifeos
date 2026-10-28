package uz.lifeos.app.feature.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.errorRes
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.data.repo.OverpaymentPolicy
import uz.lifeos.app.data.repo.StopResult
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Account
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Category
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.time.ResolveStopHost
import uz.lifeos.app.feature.time.rememberStopHandler
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtStatus
import uz.lifeos.engine.money.Money
import uz.lifeos.engine.nlp.CaptureDraft
import uz.lifeos.engine.nlp.DraftKind
import uz.lifeos.engine.nlp.DraftWarning

/**
 * Universal Quick Capture (F01/N03): matn → draft chip'lar → bir teginishda saqlash.
 * Noaniqlikda savol berilmaydi: qizil ogohlantirish chip'i bilan draft ko'rsatiladi.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaptureSheet(onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accounts by remember { c.ledger.observeAccounts() }.collectAsStateWithLifecycle(emptyList())
    val categories by remember { c.ledger.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val settings by c.settings.settings.collectAsStateWithLifecycle(null)
    val stopHandler = rememberStopHandler()
    var text by rememberSaveable { mutableStateOf("") }
    var kindOverride by rememberSaveable { mutableStateOf<String?>(null) }
    var accountOverride by rememberSaveable { mutableStateOf(0L) }
    var categoryOverride by rememberSaveable { mutableStateOf(0L) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val parsed: CaptureDraft? = remember(text) { if (text.isBlank()) null else c.captureParser.parse(text, c.clock.today()) }
    val draft = parsed?.let { d -> kindOverride?.let { k -> d.copy(kind = DraftKind.valueOf(k)) } ?: d }
    val active = accounts.filter { !it.archived }
    val account: Account? = active.firstOrNull { it.id == accountOverride }
        ?: draft?.currency?.let { cur -> active.firstOrNull { it.id == settings?.defaultAccountId && it.currency == cur } ?: active.firstOrNull { it.currency == cur } }
        ?: active.firstOrNull { it.id == settings?.defaultAccountId } ?: active.firstOrNull()
    val category: Category? = categories.firstOrNull { it.id == categoryOverride }
        ?: draft?.categoryKey?.let { key -> categories.firstOrNull { it.systemKey == key } }

    fun save(d: CaptureDraft) {
        scope.launch {
            try {
                val msg = execute(c, d, account, category)
                if (msg is Outcome.Ambiguous) { stopHandler.stop(msg.activityId); return@launch }
                text = ""; kindOverride = null; accountOverride = 0L; categoryOverride = 0L
                snack?.show(ctx.getString((msg as Outcome.Done).message), msg.undo?.let { ctx.getString(R.string.undo) }) {
                    msg.undo?.let { u -> c.appScope.launch { u() } }
                }
                onDismiss()
            } catch (e: Exception) {
                snack?.show(ctx.getString(errorRes(e)))
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.capture_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = text, onValueChange = { text = it; kindOverride = null },
                placeholder = { Text(stringResource(R.string.capture_hint)) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (draft == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(R.string.ex_taxi, R.string.ex_work_done, R.string.ex_task, R.string.ex_debt).forEach { ex ->
                        val sample = stringResource(ex)
                        AssistChip(onClick = { text = sample }, label = { Text(sample) })
                    }
                }
            } else {
                DraftChips(draft, account, active, category, categories, onKind = { kindOverride = it.name },
                    onAccount = { accountOverride = it.id }, onCategory = { categoryOverride = it.id })
                if (draft.warnings.isNotEmpty()) {
                    Text(draft.warnings.joinToString("\n") { warningText(ctx, it) }, color = LocalFinanceColors.current.warning, style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = { save(draft) }, enabled = canSave(draft, account), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }
    ResolveStopHost(stopHandler)
}

private fun toMinorOrNull(amount: java.math.BigDecimal, currency: String): Long? =
    try { Money.toMinor(amount, currency) } catch (e: ArithmeticException) { null }

private fun canSave(d: CaptureDraft, account: Account?): Boolean = when (d.kind) {
    DraftKind.EXPENSE, DraftKind.INCOME -> d.amount != null && account != null
    DraftKind.DEBT_LENT, DraftKind.DEBT_BORROWED, DraftKind.DEBT_REPAID_TO_ME, DraftKind.DEBT_I_REPAID -> d.amount != null && d.personName != null
    else -> true
}

private fun warningText(ctx: android.content.Context, w: DraftWarning) = ctx.getString(
    when (w) {
        DraftWarning.AMBIGUOUS_AMOUNT -> R.string.w_ambiguous_amount
        DraftWarning.NO_AMOUNT -> R.string.w_no_amount
        DraftWarning.NO_PERSON -> R.string.w_no_person
        DraftWarning.GUESSED_KIND -> R.string.w_guessed_kind
    }
)

fun draftKindLabel(ctx: android.content.Context, k: DraftKind) = ctx.getString(
    when (k) {
        DraftKind.EXPENSE -> R.string.dk_expense
        DraftKind.INCOME -> R.string.dk_income
        DraftKind.WORK_START -> R.string.dk_work_start
        DraftKind.WORK_STOP -> R.string.dk_work_stop
        DraftKind.REST_START -> R.string.dk_rest_start
        DraftKind.REST_STOP -> R.string.dk_rest_stop
        DraftKind.TASK -> R.string.dk_task
        DraftKind.DEBT_LENT -> R.string.dk_debt_lent
        DraftKind.DEBT_BORROWED -> R.string.dk_debt_borrowed
        DraftKind.DEBT_REPAID_TO_ME -> R.string.dk_debt_repaid_to_me
        DraftKind.DEBT_I_REPAID -> R.string.dk_debt_i_repaid
        DraftKind.NOTE -> R.string.dk_note
    }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftChips(
    d: CaptureDraft,
    account: Account?,
    accounts: List<Account>,
    category: Category?,
    categories: List<Category>,
    onKind: (DraftKind) -> Unit,
    onAccount: (Account) -> Unit,
    onCategory: (Category) -> Unit,
) {
    val ctx = LocalContext.current
    val warn = LocalFinanceColors.current.warning
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MenuChip(draftKindLabel(ctx, d.kind), DraftKind.entries, { draftKindLabel(ctx, it) }, onKind,
            highlight = DraftWarning.GUESSED_KIND in d.warnings, warn = warn)
        val needsAmount = d.kind in setOf(DraftKind.EXPENSE, DraftKind.INCOME, DraftKind.DEBT_LENT, DraftKind.DEBT_BORROWED, DraftKind.DEBT_REPAID_TO_ME, DraftKind.DEBT_I_REPAID)
        if (needsAmount) {
            val cur = d.currency ?: account?.currency ?: "UZS"
            // try/catch composable chaqiruv atrofida bo'lmasligi kerak — minor'ni oldindan hisoblaymiz
            val minor = d.amount?.let { amt -> toMinorOrNull(amt, cur) }
            val label = when {
                d.amount == null -> stringResource(R.string.amount_missing)
                minor == null -> "?"
                else -> formatMoney(minor, cur)
            }
            AssistChip(onClick = {}, label = { Text(label) },
                colors = if (d.amount == null || DraftWarning.AMBIGUOUS_AMOUNT in d.warnings) AssistChipDefaults.assistChipColors(labelColor = warn) else AssistChipDefaults.assistChipColors())
        }
        if (d.kind == DraftKind.EXPENSE || d.kind == DraftKind.INCOME || d.kind in setOf(DraftKind.DEBT_LENT, DraftKind.DEBT_BORROWED, DraftKind.DEBT_REPAID_TO_ME, DraftKind.DEBT_I_REPAID)) {
            MenuChip(account?.name ?: stringResource(R.string.account), accounts, { it.name + " · " + it.currency }, onAccount, highlight = account == null, warn = warn)
        }
        if (d.kind == DraftKind.EXPENSE || d.kind == DraftKind.INCOME) {
            val kind = if (d.kind == DraftKind.INCOME) uz.lifeos.app.domain.CategoryKind.INCOME else uz.lifeos.app.domain.CategoryKind.EXPENSE
            MenuChip(category?.name ?: stringResource(R.string.category), categories.filter { it.kind == kind }, { it.name }, onCategory, highlight = false, warn = warn)
        }
        d.personName?.let { AssistChip(onClick = {}, label = { Text(it) }) }
        AssistChip(onClick = {}, label = { Text(d.date.toString() + (d.time?.let { " $it" } ?: "")) })
    }
}

@Composable
private fun <T> MenuChip(label: String, options: List<T>, optionLabel: (T) -> String, onSelect: (T) -> Unit, highlight: Boolean, warn: androidx.compose.ui.graphics.Color) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        AssistChip(onClick = { open = true }, label = { Text(label) },
            colors = if (highlight) AssistChipDefaults.assistChipColors(labelColor = warn) else AssistChipDefaults.assistChipColors())
        DropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { onSelect(o); open = false }) }
        }
    }
}

private sealed interface Outcome {
    data class Done(val message: Int, val undo: (suspend () -> Unit)? = null) : Outcome
    data class Ambiguous(val activityId: Long?) : Outcome
}

/** Draft'ni bajarish — tegishli repozitoriy chaqiriladi. */
private suspend fun execute(c: AppContainer, d: CaptureDraft, account: Account?, category: Category?): Outcome {
    fun minor(cur: String): Long = Money.toMinor(d.amount ?: throw AppError.Validation("amount_positive"), cur)
    return when (d.kind) {
        DraftKind.EXPENSE, DraftKind.INCOME -> {
            val acc = account ?: throw AppError.NotFound("account")
            val type = if (d.kind == DraftKind.INCOME) TxType.INCOME else TxType.EXPENSE
            val id = c.ledger.record(type, acc.id, minor(acc.currency), category?.id, d.date, d.title)
            Outcome.Done(R.string.saved) { c.ledger.void(id, "undo") }
        }
        DraftKind.WORK_START, DraftKind.REST_START -> {
            val act = c.time.activityByKey(if (d.kind == DraftKind.WORK_START) "work" else "rest") ?: throw AppError.NotFound("activity")
            c.time.start(act.id, "UI")
            Outcome.Done(R.string.time_started) { c.time.undoLast() }
        }
        DraftKind.WORK_STOP, DraftKind.REST_STOP -> {
            val act = c.time.activityByKey(if (d.kind == DraftKind.WORK_STOP) "work" else "rest") ?: throw AppError.NotFound("activity")
            when (c.time.stop(act.id, "UI")) {
                is StopResult.Stopped -> Outcome.Done(R.string.time_stopped) { c.time.undoLast() }
                is StopResult.Ambiguous -> Outcome.Ambiguous(act.id)
            }
        }
        DraftKind.TASK, DraftKind.NOTE -> {
            val id = c.plan.addTask(d.title, if (d.kind == DraftKind.TASK) d.date else null, d.time)
            Outcome.Done(R.string.task_saved) { c.plan.delete(id, true) }
        }
        DraftKind.DEBT_LENT, DraftKind.DEBT_BORROWED -> {
            val person = d.personName ?: throw AppError.Validation("person_required")
            val cur = d.currency ?: account?.currency ?: "UZS"
            val acc = account?.takeIf { it.currency == cur }
            c.debts.create(person, if (d.kind == DraftKind.DEBT_LENT) DebtDirection.LENT else DebtDirection.BORROWED,
                minor(cur), cur, acc?.id, d.date, null, d.title)
            Outcome.Done(if (acc == null) R.string.debt_saved_no_account else R.string.debt_saved)
        }
        DraftKind.DEBT_REPAID_TO_ME, DraftKind.DEBT_I_REPAID -> {
            val person = d.personName ?: throw AppError.Validation("person_required")
            val dir = if (d.kind == DraftKind.DEBT_REPAID_TO_ME) DebtDirection.LENT else DebtDirection.BORROWED
            val summaries = c.debts.observeSummaries().first()
            val debt = summaries.firstOrNull {
                it.personName.equals(person, ignoreCase = true) && it.direction == dir && it.status != DebtStatus.SETTLED && it.status != DebtStatus.WRITTEN_OFF
            } ?: throw AppError.NotFound("debt")
            val acc = account?.takeIf { it.currency == debt.currency }
            c.debts.repay(debt.id, minor(debt.currency), acc?.id, d.date, OverpaymentPolicy.REJECT, d.title)
            Outcome.Done(R.string.saved)
        }
    }
}
