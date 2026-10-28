package uz.lifeos.app.feature.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.data.repo.DoctorReport
import uz.lifeos.app.data.repo.FindingKind
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.feature.root.Routes

/** "Ko'proq" markazi (S40). Faqat ishlaydigan modullar ko'rsatiladi. */
@Composable
fun MoreScreen(nav: NavController) {
    val items = listOf(
        Triple(R.string.salary, R.string.more_salary_sub, Routes.SALARY),
        Triple(R.string.debts, R.string.more_debts_sub, Routes.DEBTS),
        Triple(R.string.presets, R.string.more_presets_sub, Routes.PRESETS),
        Triple(R.string.formulas, R.string.more_formulas_sub, Routes.FORMULAS),
        Triple(R.string.backup, R.string.more_backup_sub, Routes.BACKUP),
        Triple(R.string.data_doctor, R.string.more_doctor_sub, Routes.DOCTOR),
        Triple(R.string.settings, R.string.more_settings_sub, Routes.SETTINGS),
    )
    LazyColumn(Modifier.fillMaxSize()) {
        item { Text(stringResource(R.string.tab_more), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(16.dp)) }
        items.forEach { (title, sub, route) ->
            item(key = route) { ListRow(stringResource(title), stringResource(sub), onClick = { nav.navigate(route) }) }
        }
    }
}

/** Data Doctor (N23): yaxlitlik tekshiruvi; hech narsa avtomatik o'chirilmaydi. */
@Composable
fun DoctorScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<DoctorReport?>(null) }
    var running by remember { mutableStateOf(false) }
    val fin = LocalFinanceColors.current

    fun run(rebuild: Boolean) {
        running = true
        scope.launch {
            report = try { c.doctor.run(rebuild) } catch (e: Exception) { null } finally { running = false }
        }
    }

    ScreenScaffold(stringResource(R.string.data_doctor), onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.doctor_intro), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { run(false) }, enabled = !running) { Text(stringResource(R.string.doctor_run)) }
            OutlinedButton(onClick = { run(true) }, enabled = !running) { Text(stringResource(R.string.doctor_rebuild)) }
            if (running) CircularProgressIndicator()
            report?.let { r ->
                SectionCard(title = stringResource(if (r.healthy) R.string.doctor_ok else R.string.doctor_issues)) {
                    Text(stringResource(R.string.doctor_counts, r.txCount, r.eventCount, r.oldestTx ?: "—"), style = MaterialTheme.typography.bodyMedium)
                    r.findings.forEach { f ->
                        val text = ctx.getString(
                            when (f.kind) {
                                FindingKind.UNBALANCED_TRANSFER -> R.string.df_unbalanced
                                FindingKind.TX_WITHOUT_POSTINGS -> R.string.df_no_postings
                                FindingKind.POSTING_CURRENCY_MISMATCH -> R.string.df_currency
                                FindingKind.LONG_RUNNING_SESSION -> R.string.df_long_session
                                FindingKind.SESSIONS_REBUILT -> R.string.df_rebuilt
                                FindingKind.DB_INTEGRITY -> R.string.df_integrity
                            }, f.count
                        )
                        Text("• $text", color = if (f.kind == FindingKind.SESSIONS_REBUILT) fin.success else fin.warning)
                    }
                }
            }
        }
    }
}
