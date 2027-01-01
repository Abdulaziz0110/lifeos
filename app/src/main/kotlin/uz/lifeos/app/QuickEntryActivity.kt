package uz.lifeos.app

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import uz.lifeos.app.core.ui.LifeOsTheme
import uz.lifeos.app.core.ui.LocalHideAmounts
import uz.lifeos.app.feature.entry.EntryMode
import uz.lifeos.app.feature.entry.EntryPanel
import uz.lifeos.app.core.ui.errorRes
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.di.AppContainer

/**
 * Widget/shortcut uchun dialog-mavzuli tezkor kiritish (S58). Asosiy ilovani ochmaydi;
 * orqaga — yopiladi (ataylab, tezlik uchun). Tashqi intent hech qachon to'g'ridan-to'g'ri yozmaydi (9.3).
 */
class QuickEntryActivity : AppCompatActivity() {
    companion object {
        const val MODE_EXPENSE = "uz.lifeos.app.quick.EXPENSE"
        const val MODE_INCOME = "uz.lifeos.app.quick.INCOME"
        const val MODE_DEBT = "uz.lifeos.app.quick.DEBT"
        const val MODE_TASK = "uz.lifeos.app.quick.TASK"
        const val MODE_TOGGLE_WORK = "uz.lifeos.app.quick.TOGGLE_WORK"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Pul yozish to'liq ekranda, vazifa va «Ish» tugmasi kichik oynada
        val small = intent?.action == MODE_TASK || intent?.action == MODE_TOGGLE_WORK
        if (!small) setTheme(R.style.Theme_LifeOS)
        super.onCreate(savedInstanceState)
        if (!small) enableEdgeToEdge()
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
        val mode = when (intent?.action) {
            MODE_TASK -> null
            MODE_INCOME -> EntryMode.INCOME
            MODE_DEBT -> EntryMode.GAVE
            else -> EntryMode.SPEND
        }
        setContent {
            val s by c.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            LifeOsTheme(s.theme) {
                CompositionLocalProvider(LocalHideAmounts provides s.hideAmounts) {
                    if (mode == null) Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) { QuickTask(c) { finish() } }
                    else EntryPanel(c, mode, onDone = { Toast.makeText(this, it.message, Toast.LENGTH_SHORT).show(); finish() }, onClose = { finish() })
                }
            }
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
