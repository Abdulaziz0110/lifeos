package uz.lifeos.app

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.LifeOsTheme
import uz.lifeos.app.core.ui.errorRes
import uz.lifeos.app.core.ui.formatMoney
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.CategoryKind
import uz.lifeos.app.domain.TxType

/**
 * Widget/shortcut uchun dialog-mavzuli tezkor kiritish (S58). Asosiy ilovani ochmaydi;
 * orqaga — yopiladi (ataylab, tezlik uchun). Tashqi intent hech qachon to'g'ridan-to'g'ri yozmaydi (9.3).
 */
class QuickEntryActivity : AppCompatActivity() {
    companion object {
        const val MODE_EXPENSE = "uz.lifeos.app.quick.EXPENSE"
        const val MODE_INCOME = "uz.lifeos.app.quick.INCOME"
        const val MODE_TASK = "uz.lifeos.app.quick.TASK"
        const val MODE_TOGGLE_WORK = "uz.lifeos.app.quick.TOGGLE_WORK"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = (application as LifeOsApp).container
        lifecycleScope.launch {
            if (c.settings.current().secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        when (intent?.action) {
            MODE_TOGGLE_WORK -> {
                lifecycleScope.launch {
                    try {
                        val work = c.time.activityByKey("work")
                        val running = c.time.running()
                        if (work != null) {
                            if (running != null && running.activityId == work.id) {
                                c.time.stop(work.id, "SHORTCUT")
                                Toast.makeText(this@QuickEntryActivity, R.string.time_stopped, Toast.LENGTH_SHORT).show()
                            } else {
                                c.time.start(work.id, "SHORTCUT")
                                Toast.makeText(this@QuickEntryActivity, R.string.time_started, Toast.LENGTH_SHORT).show()
                            }
                        }
                    } catch (e: Exception) {
                        Toast.makeText(this@QuickEntryActivity, errorRes(e), Toast.LENGTH_SHORT).show()
                    }
                    finish()
                }
                return
            }
        }
        val mode = intent?.action ?: MODE_EXPENSE
        setContent {
            val s by c.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            LifeOsTheme(s.theme) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    if (mode == MODE_TASK) QuickTask(c) { finish() } else QuickMoney(c, if (mode == MODE_INCOME) TxType.INCOME else TxType.EXPENSE) { finish() }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickMoney(c: AppContainer, initial: TxType, onDone: () -> Unit) {
    val accounts by remember { c.ledger.observeAccounts() }.collectAsStateWithLifecycle(emptyList())
    val categories by remember { c.ledger.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val settings by c.settings.settings.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var type by remember { mutableStateOf(initial) }
    var amountText by remember { mutableStateOf("") }
    var accountId by remember { mutableLongStateOf(0L) }
    var categoryId by remember { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { focus.requestFocus() } catch (e: IllegalStateException) { } }
    val active = accounts.filter { !it.archived }
    val account = active.firstOrNull { it.id == accountId } ?: active.firstOrNull { it.id == settings?.defaultAccountId } ?: active.firstOrNull()
    val currency = account?.currency ?: "UZS"
    val amount = parseAmountInput(amountText, currency)
    val kind = if (type == TxType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE

    Column(Modifier.widthIn(min = 300.dp).padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(type == TxType.EXPENSE, { type = TxType.EXPENSE; categoryId = 0L }, label = { Text(stringResource(R.string.tx_expense)) })
            FilterChip(type == TxType.INCOME, { type = TxType.INCOME; categoryId = 0L }, label = { Text(stringResource(R.string.tx_income)) })
        }
        Column(Modifier.focusRequester(focus)) {
            AmountField(amountText, { amountText = it }, stringResource(R.string.amount) + " ($currency)", supporting = amount?.let { formatMoney(it, currency) })
        }
        if (active.isEmpty()) Text(stringResource(R.string.no_accounts_hint), color = MaterialTheme.colorScheme.error)
        else ChoiceDropdown(stringResource(R.string.account), active, account, { it.name }, { accountId = it.id })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.filter { it.kind == kind && it.systemKey != "adjustment" }.take(12).forEach { cat ->
                FilterChip(categoryId == cat.id, { categoryId = if (categoryId == cat.id) 0L else cat.id }, label = { Text(cat.name) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) }
            Button(enabled = amount != null && amount > 0 && account != null, onClick = {
                val acc = account ?: return@Button
                val a = amount ?: return@Button
                scope.launch {
                    try {
                        c.ledger.record(type, acc.id, a, categoryId.takeIf { it > 0 }, note = "")
                        Toast.makeText(ctx, R.string.saved, Toast.LENGTH_SHORT).show()
                        onDone()
                    } catch (e: Exception) {
                        Toast.makeText(ctx, errorRes(e), Toast.LENGTH_SHORT).show()
                    }
                }
            }) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun QuickTask(c: AppContainer, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var title by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.widthIn(min = 300.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.new_task), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(title, { title = it }, modifier = Modifier.fillMaxWidth().focusRequester(focus))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) }
            Button(enabled = title.isNotBlank(), onClick = {
                scope.launch {
                    try {
                        c.plan.addTask(title, c.clock.today(), null)
                        Toast.makeText(ctx, R.string.task_saved, Toast.LENGTH_SHORT).show()
                        onDone()
                    } catch (e: Exception) {
                        Toast.makeText(ctx, errorRes(e), Toast.LENGTH_SHORT).show()
                    }
                }
            }) { Text(stringResource(R.string.save)) }
        }
    }
}
