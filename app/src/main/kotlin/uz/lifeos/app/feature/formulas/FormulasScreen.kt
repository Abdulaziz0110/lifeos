package uz.lifeos.app.feature.formulas

import uz.lifeos.app.core.ui.CoverAction
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.data.db.FormulaEntity
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Ids
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.engine.formula.AstTools
import uz.lifeos.engine.formula.BuiltinFormulas
import uz.lifeos.engine.formula.FormulaError
import uz.lifeos.engine.formula.FormulaEvaluator
import uz.lifeos.engine.formula.FormulaParser
import uz.lifeos.engine.formula.ResultKind
import uz.lifeos.engine.money.MoneyParser
import java.math.BigDecimal
import java.math.RoundingMode

class FormulasVm(private val c: AppContainer) : ViewModel() {
    val user: StateFlow<List<FormulaEntity>> = c.db.meta().observeFormulas().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, source: String) = viewModelScope.launch {
        c.db.meta().insertFormula(FormulaEntity(uuid = Ids.uuid(), name = name.trim(), source = source.trim(), createdAtMs = c.clock.nowMs()))
    }

    fun delete(id: Long) = viewModelScope.launch { c.db.meta().deleteFormula(id) }
}

private data class FormulaItem(val title: String, val source: String, val kind: ResultKind, val userId: Long?)

/** Formula Builder (F03, matn rejimi): BigDecimal, o'zgaruvchilar avtomatik maydonga aylanadi. */
@Composable
fun FormulasScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val vm: FormulasVm = viewModel { FormulasVm(c) }
    val user by vm.user.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    var open by remember { mutableStateOf<FormulaItem?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }

    val builtin = BuiltinFormulas.all.map { FormulaItem(builtinName(ctx, it.key), it.source, it.resultKind, null) }
    ScreenScaffold(stringResource(R.string.formulas), onBack, actions = { CoverAction(stringResource(R.string.add)) { creating = true } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (user.isNotEmpty()) {
                item { Text(stringResource(R.string.my_formulas), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp)) }
                items(user, key = { "u${it.id}" }) { f ->
                    ListRow(f.name, f.source, trailing = {
                        IconButton(onClick = { vm.delete(f.id) }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    }, onClick = { open = FormulaItem(f.name, f.source, ResultKind.NUMBER, f.id) })
                }
            }
            item { Text(stringResource(R.string.builtin_formulas), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp)) }
            items(builtin, key = { "b${it.source}" }) { f -> ListRow(f.title, f.source, onClick = { open = f }) }
        }
    }

    open?.let { f -> CalculatorDialog(f) { open = null } }

    if (creating) {
        var name by remember { mutableStateOf("") }
        var source by remember { mutableStateOf("") }
        val error = remember(source) {
            if (source.isBlank()) null else try { FormulaParser.parse(source); null } catch (e: FormulaError) { e.message }
        }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(stringResource(R.string.new_formula)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(source, { source = it }, label = { Text(stringResource(R.string.formula)) }, isError = error != null,
                        supportingText = { Text(error ?: stringResource(R.string.formula_help)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && source.isNotBlank() && error == null, onClick = {
                    vm.add(name, source); creating = false; snack?.show(ctx.getString(R.string.saved))
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun CalculatorDialog(f: FormulaItem, onDismiss: () -> Unit) {
    val ast = remember(f.source) { try { FormulaParser.parse(f.source) } catch (e: FormulaError) { null } }
    val vars = remember(ast) { ast?.let { AstTools.variables(it) }.orEmpty() }
    val values = remember(f.source) { mutableStateMapOf<String, String>() }
    val parsed = vars.associateWith { v -> values[v]?.let { MoneyParser.parse(it)?.value } }
    val calc = compute(ast, parsed, f.kind)
    val result: String = when (calc) {
        is Calc.Ok -> calc.text
        Calc.Missing -> "—"
        Calc.Invalid -> stringResource(R.string.formula_invalid)
        Calc.DivZero -> stringResource(R.string.division_by_zero)
        Calc.TooLarge -> stringResource(R.string.err_too_large)
        is Calc.Error -> calc.message
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(f.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(f.source, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                vars.forEach { v ->
                    OutlinedTextField(values[v] ?: "", { values[v] = it }, label = { Text(v) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                }
                Text(stringResource(R.string.result), style = MaterialTheme.typography.labelLarge)
                Text(result, style = LifeType.bigTimer)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

private sealed interface Calc {
    data class Ok(val text: String) : Calc
    object Missing : Calc
    object Invalid : Calc
    object DivZero : Calc
    object TooLarge : Calc
    data class Error(val message: String) : Calc
}

/** Composable bo'lmagan hisob (try/catch composable chaqiruvlarsiz). */
private fun compute(ast: uz.lifeos.engine.formula.Expr?, parsed: Map<String, BigDecimal?>, kind: ResultKind): Calc {
    if (ast == null) return Calc.Invalid
    if (parsed.values.any { it == null }) return Calc.Missing
    return try {
        val r = FormulaEvaluator(parsed.mapValues { it.value ?: BigDecimal.ZERO }).evalNumber(ast)
        Calc.Ok(
            when (kind) {
                ResultKind.MONEY -> uz.lifeos.engine.money.MoneyFormat.format(uz.lifeos.engine.money.Money.toMinor(r, "UZS"), "UZS", null)
                ResultKind.PERCENT -> r.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " %"
                ResultKind.NUMBER -> r.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            }
        )
    } catch (e: FormulaError.DivisionByZero) {
        Calc.DivZero
    } catch (e: FormulaError) {
        Calc.Error(e.message ?: "")
    } catch (e: ArithmeticException) {
        Calc.TooLarge
    }
}

private fun builtinName(ctx: Context, key: String): String = ctx.getString(
    when (key) {
        "discount_percent" -> R.string.f_discount_percent
        "original_price" -> R.string.f_original_price
        "markup_price" -> R.string.f_markup_price
        "margin_percent" -> R.string.f_margin_percent
        "profit" -> R.string.f_profit
        "break_even" -> R.string.f_break_even
        "commission" -> R.string.f_commission
        "hourly_rate" -> R.string.f_hourly_rate
        "daily_budget" -> R.string.f_daily_budget
        "simple_interest" -> R.string.f_simple_interest
        "goal_monthly" -> R.string.f_goal_monthly
        "fx_convert" -> R.string.f_fx_convert
        "cost_with_shrinkage" -> R.string.f_cost_with_shrinkage
        "weighted_avg_price" -> R.string.f_weighted_avg_price
        "vat_extract" -> R.string.f_vat_extract
        "qty_price" -> R.string.f_qty_price
        else -> R.string.formula
    }
)
