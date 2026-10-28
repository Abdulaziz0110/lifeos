package uz.lifeos.app.feature.time

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.Snack
import uz.lifeos.app.core.ui.TimePickerDialogButton
import uz.lifeos.app.core.ui.errorRes
import uz.lifeos.app.data.repo.StopResult
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.engine.time.ProposalKind
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Noaniq STOP'ni hal qiluvchi (N05): hech qachon jimgina taxmin qilinmaydi —
 * bir teginishli aniq variantlar ko'rsatiladi; bekor qilinsa hech narsa yozilmaydi.
 */
class StopHandler(private val c: AppContainer, private val scope: CoroutineScope, private val snack: Snack?, private val text: (Int) -> String) {
    var pending by mutableStateOf<StopResult.Ambiguous?>(null)
        private set

    fun stop(activityId: Long?) {
        scope.launch {
            try {
                when (val r = c.time.stop(activityId, "UI")) {
                    is StopResult.Stopped -> snack?.show(text(R.string.time_stopped), text(R.string.undo)) { scope.launch { c.time.undoLast() } }
                    is StopResult.Ambiguous -> pending = r
                }
            } catch (e: Exception) {
                snack?.show(text(errorRes(e)))
            }
        }
    }

    fun dismiss() { pending = null }

    fun resolveWithStart(startMs: Long) {
        val p = pending ?: return
        pending = null
        scope.launch {
            try {
                c.time.backfill(p.activityId, startMs, p.stopAtMs, "UI")
                snack?.show(text(R.string.time_saved))
            } catch (e: Exception) {
                snack?.show(text(errorRes(e)))
            }
        }
    }

    fun markOnly() {
        val p = pending ?: return
        pending = null
        scope.launch { c.time.mark(text(R.string.mark_stop_note), "UI"); snack?.show(text(R.string.time_marked)) }
    }

    fun stopCurrentInstead() {
        pending = null
        scope.launch { c.time.stop(null, "UI") }
    }
}

@Composable
fun rememberStopHandler(): StopHandler {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val snack = LocalSnack.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return remember(c, scope) { StopHandler(c, scope, snack) { ctx.getString(it) } }
}

@Composable
fun ResolveStopHost(h: StopHandler) {
    val p = h.pending ?: return
    val c = LocalContainer.current
    val zone = c.clock.zone()
    var pickTime by remember(p) { mutableStateOf(Instant.ofEpochMilli(p.stopAtMs).atZone(zone).toLocalTime().minusHours(1)) }
    var picking by remember(p) { mutableStateOf(false) }
    fun hm(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { String.format(java.util.Locale.ROOT, "%02d:%02d", it.hour, it.minute) }

    AlertDialog(
        onDismissRequest = { h.dismiss() },
        title = { Text(stringResource(R.string.resolve_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (p.runningActivityId != null) R.string.resolve_text_other_running else R.string.resolve_text_idle),
                    style = MaterialTheme.typography.bodyMedium)
                if (p.runningActivityId != null) {
                    OutlinedButton(onClick = { h.stopCurrentInstead() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.resolve_stop_current)) }
                }
                p.proposals.forEach { prop ->
                    when (prop.kind) {
                        ProposalKind.LAST_EVENT -> FilledTonalButton(onClick = { prop.startMs?.let { h.resolveWithStart(it) } }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.resolve_from_last, hm(prop.startMs ?: 0L)))
                        }
                        ProposalKind.USUAL_START -> FilledTonalButton(onClick = { prop.startMs?.let { h.resolveWithStart(it) } }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.resolve_usual, hm(prop.startMs ?: 0L)))
                        }
                        ProposalKind.PICK_TIME -> {
                            if (picking) {
                                TimePickerDialogButton(pickTime, { pickTime = it }, stringResource(R.string.started_at), Modifier.fillMaxWidth())
                                FilledTonalButton(onClick = {
                                    val day = Instant.ofEpochMilli(p.stopAtMs).atZone(zone).toLocalDate()
                                    var start = ZonedDateTime.of(day, pickTime, zone).toInstant().toEpochMilli()
                                    if (start >= p.stopAtMs) start -= 24 * 3_600_000L
                                    h.resolveWithStart(start)
                                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
                            } else {
                                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.resolve_pick)) }
                            }
                        }
                        ProposalKind.MARK_ONLY -> OutlinedButton(onClick = { h.markOnly() }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.resolve_mark_only))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { h.dismiss() }) { Text(stringResource(R.string.cancel)) } },
    )
}
