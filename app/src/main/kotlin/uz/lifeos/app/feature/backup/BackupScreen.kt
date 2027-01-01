package uz.lifeos.app.feature.backup

import uz.lifeos.app.data.backup.DebitumImport
import uz.lifeos.app.core.ui.linkColor
import uz.lifeos.app.core.ui.dayText
import uz.lifeos.app.core.ui.PlainButton
import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.core.ui.ListRow
import androidx.compose.material3.LinearProgressIndicator
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.data.backup.BackupException
import uz.lifeos.app.data.backup.BackupManager
import uz.lifeos.app.data.repo.DomainEvent
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.engine.money.MoneyFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Zaxira va tiklash (20-bo'lim) + CSV eksport + "Mening ma'lumotlarim". */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pwDialog by remember { mutableStateOf(false) }
    var pendingPassword by remember { mutableStateOf<CharArray?>(null) }
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var askRestorePassword by remember { mutableStateOf(false) }
    var validated by remember { mutableStateOf<BackupManager.Validated?>(null) }
    var stats by remember { mutableStateOf<Triple<Int, Int, String?>?>(null) }

    var auto by remember { mutableStateOf<List<java.io.File>>(emptyList()) }

    LaunchedEffect(Unit) {
        auto = withContext(Dispatchers.IO) { c.backup.autoBackups() }.filter { Regex("lifeos-\\d{4}-\\d{2}-\\d{2}\\.lifeosbak").matches(it.name) }
        val l = c.db.ledger()
        stats = Triple(l.txCount(), c.db.time().eventCount(), l.oldestTxDate())
    }

    fun msg(res: Int) = snack?.show(ctx.getString(res))

    fun backupError(e: Throwable): Int = when (e) {
        is BackupException.WrongPassword -> R.string.bk_wrong_password
        is BackupException.FutureFormat -> R.string.bk_future
        is BackupException.TooLarge -> R.string.bk_too_large
        is BackupException.Corrupt -> R.string.bk_corrupt
        else -> R.string.err_generic
    }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val pw = pendingPassword
        pendingPassword = null
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "wt")?.use { c.backup.writeBackup(it, pw) } ?: throw IllegalStateException("stream")
                }
                msg(R.string.bk_done)
            } catch (e: Exception) {
                msg(R.string.bk_failed)
            } finally {
                pw?.fill('\u0000')
                busy = false
            }
        }
    }

    fun validateNow(bytes: ByteArray, pw: CharArray?) {
        busy = true
        scope.launch {
            try {
                validated = withContext(Dispatchers.Default) { c.backup.validate(bytes, pw) }
            } catch (e: BackupException.NeedsPassword) {
                askRestorePassword = true
            } catch (e: Exception) {
                msg(backupError(e))
            } finally {
                pw?.fill('\u0000')
                busy = false
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("stream")
                }
                restoreBytes = bytes
                busy = false
                validateNow(bytes, null)
            } catch (e: Exception) {
                busy = false
                msg(R.string.bk_corrupt)
            }
        }
    }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val rows = c.db.ledger().exportRows()
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { w ->
                        w.write("\uFEFF")
                        w.write("date;type;status;account;amount;currency;category;note\n")
                        rows.forEach { r ->
                            w.write(listOf(r.localDate, r.type, r.status, r.account, MoneyFormat.plain(r.amountMinor, r.currency), r.currency, r.category ?: "", r.note)
                                .joinToString(";") { csv(it) })
                            w.write("\n")
                        }
                    }
                }
                msg(R.string.csv_done)
            } catch (e: Exception) {
                msg(R.string.bk_failed)
            }
        }
    }

    val debitumLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val cur = c.settings.current().baseCurrency
                val r = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { DebitumImport.read(ctx, it, cur) } ?: throw IllegalStateException("stream") }
                val n = c.debts.import(r.rows, cur)
                snack?.show(ctx.getString(R.string.debitum_done, n) + if (r.items > 0) " " + ctx.getString(R.string.debitum_items, r.items) else "")
            } catch (e: Exception) {
                msg(R.string.debitum_bad)
            } finally {
                busy = false
            }
        }
    }

    ScreenScaffold(stringResource(R.string.backup), onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            SectionCard(title = stringResource(R.string.debitum_title)) {
                Text(stringResource(R.string.debitum_text), style = MaterialTheme.typography.bodyLarge)
                MainButton(stringResource(R.string.debitum_pick), { debitumLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }, Modifier.fillMaxWidth(), R.drawable.ic_upload, enabled = !busy)
            }
            SectionCard(title = stringResource(R.string.bk_create_title)) {
                Text(stringResource(R.string.bk_create_text), style = MaterialTheme.typography.bodyLarge)
                MainButton(stringResource(R.string.bk_create), { pwDialog = true }, Modifier.fillMaxWidth(), R.drawable.ic_save, enabled = !busy)
            }
            SectionCard(title = stringResource(R.string.bk_restore_title)) {
                Text(stringResource(R.string.bk_restore_text), style = MaterialTheme.typography.bodyLarge)
                PlainButton(stringResource(R.string.bk_restore), { openLauncher.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth())
                if (auto.isNotEmpty()) Text(stringResource(R.string.auto_backups), style = MaterialTheme.typography.labelLarge)
                auto.forEach { f ->
                    val date = java.time.LocalDate.parse(f.name.removePrefix("lifeos-").removeSuffix(".lifeosbak"))
                    ListRow(dayText(date), trailing = { Text(stringResource(R.string.restore), color = linkColor(), style = MaterialTheme.typography.labelLarge) }, onClick = {
                        scope.launch { val bytes = withContext(Dispatchers.IO) { f.readBytes() }; restoreBytes = bytes; validateNow(bytes, null) }
                    })
                }
            }
            SectionCard(title = stringResource(R.string.export_title)) {
                Text(stringResource(R.string.export_text), style = MaterialTheme.typography.bodyLarge)
                PlainButton(stringResource(R.string.export_csv), { csvLauncher.launch("LifeOS-${stamp()}.csv") }, Modifier.fillMaxWidth())
            }
            stats?.let { (tx, _, oldest) ->
                Text(stringResource(R.string.my_data_text, tx, oldest?.let { uz.lifeos.app.core.ui.DateText.exact(ctx, java.time.LocalDate.parse(it)) } ?: "—") + "\n" + stringResource(R.string.my_data_privacy),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (pwDialog) {
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pwDialog = false },
            title = { Text(stringResource(R.string.bk_create)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.bk_password_hint), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(p1, { p1 = it }, label = { Text(stringResource(R.string.password)) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(p2, { p2 = it }, label = { Text(stringResource(R.string.password_repeat)) }, singleLine = true, isError = p2.isNotEmpty() && p1 != p2,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.bk_password_warning), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = p1 == p2 && (p1.isEmpty() || p1.length >= 6), onClick = {
                    pendingPassword = p1.takeIf { it.isNotEmpty() }?.toCharArray()
                    pwDialog = false
                    createLauncher.launch("LifeOS-backup-${stamp()}${if (p1.isNotEmpty()) "-enc" else ""}.lifeosbak")
                }) { Text(stringResource(R.string.continue_)) }
            },
            dismissButton = { TextButton(onClick = { pwDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (askRestorePassword) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askRestorePassword = false },
            title = { Text(stringResource(R.string.password)) },
            text = {
                OutlinedTextField(pw, { pw = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = pw.isNotEmpty(), onClick = {
                    askRestorePassword = false
                    restoreBytes?.let { validateNow(it, pw.toCharArray()) }
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { askRestorePassword = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    validated?.let { v ->
        AlertDialog(
            onDismissRequest = { validated = null },
            title = { Text(stringResource(R.string.bk_confirm_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.bk_info, v.info.appVersionName, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(v.info.createdAtMs))))
                    Text(stringResource(R.string.bk_counts, v.info.rowCounts["transactions"] ?: 0, v.info.rowCounts["people"] ?: 0), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.bk_replace_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    validated = null
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { c.backup.restoreReplace(v) }
                            c.time.rebuild()
                            c.events.publish(DomainEvent.DataRestored)
                            msg(R.string.bk_restored)
                        } catch (e: Exception) {
                            msg(R.string.bk_restore_failed)
                        } finally {
                            busy = false
                            restoreBytes = null
                        }
                    }
                }) { Text(stringResource(R.string.bk_replace)) }
            },
            dismissButton = { TextButton(onClick = { validated = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())

private fun csv(v: String): String = if (v.any { it == ';' || it == '"' || it == '\n' || it == ',' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
