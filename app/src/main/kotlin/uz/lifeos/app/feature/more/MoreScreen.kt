package uz.lifeos.app.feature.more

import androidx.compose.foundation.layout.fillMaxWidth
import uz.lifeos.app.core.ui.PlainButton
import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.feature.home.Sheet
import uz.lifeos.app.feature.home.RowRule
import uz.lifeos.app.core.ui.linkColor
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.Cover
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.annotation.StringRes
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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

private class Item(@StringRes val title: Int, @StringRes val sub: Int, val route: String, @DrawableRes val icon: Int)

/** Boshqa bo'limlar. Pul bo'limlari yuqorida. */
@Composable
fun MoreScreen(nav: NavController) {
    val groups = listOf(
        listOf(
            Item(R.string.accounts, R.string.more_accounts_sub, Routes.ACCOUNTS, R.drawable.ic_wallet),
            Item(R.string.salary, R.string.more_salary_sub, Routes.SALARY, R.drawable.ic_salary),
            Item(R.string.presets, R.string.more_presets_sub, Routes.PRESETS, R.drawable.ic_bolt),
        ),
        listOf(
            Item(R.string.tab_time, R.string.more_time_sub, Routes.TIME, R.drawable.ic_clock),
            Item(R.string.tab_plan, R.string.more_plan_sub, Routes.PLAN, R.drawable.ic_tasks),
            Item(R.string.formulas, R.string.more_formulas_sub, Routes.FORMULAS, R.drawable.ic_calc),
        ),
        listOf(
            Item(R.string.backup, R.string.more_backup_sub, Routes.BACKUP, R.drawable.ic_save),
            Item(R.string.settings, R.string.more_settings_sub, Routes.SETTINGS, R.drawable.ic_gear),
        ),
    )
    Column(Modifier.fillMaxSize()) {
        Cover { Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text(stringResource(R.string.tab_more), style = MaterialTheme.typography.titleLarge, color = LocalDaftar.current.onCover) } }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            groups.forEach { g ->
                item {
                    Sheet {
                        g.forEachIndexed { i, it ->
                            if (i > 0) RowRule()
                            ListRow(stringResource(it.title), stringResource(it.sub), leading = {
                                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(painterResource(it.icon), null, tint = linkColor(), modifier = Modifier.size(28.dp)) }
                            }, trailing = { Icon(painterResource(R.drawable.ic_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp)) }, onClick = { nav.navigate(it.route) })
                        }
                    }
                }
            }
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
            MainButton(stringResource(R.string.doctor_run), { run(false) }, enabled = !running)
            PlainButton(stringResource(R.string.doctor_rebuild), { if (!running) run(true) }, Modifier.fillMaxWidth())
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
