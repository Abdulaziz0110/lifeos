package uz.lifeos.app.feature.time

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import uz.lifeos.app.core.ui.dayText
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.PickChip
import uz.lifeos.app.core.ui.PlainButton
import uz.lifeos.app.core.ui.MainButton
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.ColorDot
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.ListRow
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.ScreenPadding
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.TimePickerDialogButton
import uz.lifeos.app.core.ui.parseHex
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.TimeSessionEntity
import uz.lifeos.app.data.repo.RunningActivity
import uz.lifeos.app.data.repo.TimeRepository
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.domain.Activity
import uz.lifeos.app.domain.ActivityType
import uz.lifeos.app.domain.Dates
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.work.Notifications
import uz.lifeos.engine.time.SessionSplitter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

data class DayView(
    val date: LocalDate,
    val sessions: List<TimeSessionEntity>,
    val totals: List<Pair<Activity, Long>>,
    val totalMs: Long,
    val untrackedMs: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TimeVm(private val c: AppContainer) : ViewModel() {
    val date = MutableStateFlow(c.clock.today())
    val running: StateFlow<RunningActivity?> = c.time.observeRunning().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val activities: StateFlow<List<Activity>> = c.time.observeActivities().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val day: StateFlow<DayView?> = date.flatMapLatest { d ->
        val zone = c.clock.zone()
        val from = Dates.startOfDayMs(d, zone)
        val to = Dates.startOfDayMs(d.plusDays(1), zone)
        combine(c.time.observeSessions(from, to), c.time.observeActivities()) { sessions, acts ->
            val now = System.currentTimeMillis()
            val engineSessions = sessions.map { uz.lifeos.engine.time.Session(it.activityId, it.startMs, it.endMs ?: (TimeRepository.pausedSince(it) ?: now), it.pausedMs) }
            val byAct = SessionSplitter.totalsByDay(engineSessions, zone, now)[d].orEmpty()
            val totals = byAct.mapNotNull { (id, ms) -> acts.firstOrNull { it.id == id }?.let { it to ms } }.sortedByDescending { it.second }
            val total = byAct.values.sum()
            val elapsedOfDay = if (d == c.clock.today()) now - from else SessionSplitter.dayLengthMs(d, zone)
            DayView(d, sessions, totals, total, (elapsedOfDay - total).coerceAtLeast(0))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun shiftDay(days: Long) { date.value = date.value.plusDays(days).let { if (it.isAfter(c.clock.today())) c.clock.today() else it } }

    fun start(id: Long, onError: (Throwable) -> Unit) = viewModelScope.launch { try { c.time.start(id, "UI") } catch (e: Exception) { onError(e) } }
    fun pause() = viewModelScope.launch { c.time.pauseOrResume("UI") }
    fun undo(onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(c.time.undoLast()) }

    fun backfill(activityId: Long, date: LocalDate, start: LocalTime, end: LocalTime, onError: (Throwable) -> Unit, onOk: () -> Unit) = viewModelScope.launch {
        try {
            val zone = c.clock.zone()
            val s = ZonedDateTime.of(date, start, zone).toInstant().toEpochMilli()
            var e = ZonedDateTime.of(date, end, zone).toInstant().toEpochMilli()
            if (e <= s) e += 24 * 3_600_000L // yarim tundan o'tgan
            c.time.backfill(activityId, s, e, "EDIT")
            onOk()
        } catch (ex: Exception) { onError(ex) }
    }

    fun addActivity(name: String, type: ActivityType, color: String, onError: (Throwable) -> Unit) = viewModelScope.launch {
        try { c.time.addActivity(name, type, color, 12 * 60) } catch (e: Exception) { onError(e) }
    }

    fun archive(id: Long, onError: (Throwable) -> Unit) = viewModelScope.launch { try { c.time.archiveActivity(id) } catch (e: Exception) { onError(e) } }
}

private val palette = listOf("#0F6B6E", "#2F63CC", "#7A4FD1", "#C2417A", "#C8392F", "#D9731A", "#B28A00", "#5F8F1F", "#1F8F6F", "#4A6A8A", "#8B5E3C", "#6B7480")

@Composable
fun TimeScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val vm: TimeVm = viewModel { TimeVm(c) }
    val running by vm.running.collectAsStateWithLifecycle()
    val activities by vm.activities.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    val stopHandler = rememberStopHandler()
    var backfillOpen by rememberSaveable { mutableStateOf(false) }
    var addActOpen by rememberSaveable { mutableStateOf(false) }
    var manageOpen by rememberSaveable { mutableStateOf(false) }

    // bildirishnoma ruxsati — kontekstda, birinchi marta faoliyat boshlanganda (14.3)
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val startWithPermission: (Long) -> Unit = { id ->
        if (Build.VERSION.SDK_INT >= 33 && !Notifications.canPost(ctx)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.start(id) { e -> snack?.show(err(e)) }
    }

    ScreenScaffold(stringResource(R.string.tab_time), onBack) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ActivityPanel(running, activities, onStart = startWithPermission, onStop = { stopHandler.stop(null) }, onPause = { vm.pause() })
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlainButton(stringResource(R.string.undo_last), { vm.undo { ok -> snack?.show(ctx.getString(if (ok) R.string.undone else R.string.nothing_to_undo)) } }, Modifier.weight(1f))
                PlainButton(stringResource(R.string.add_past_time), { backfillOpen = true }, Modifier.weight(1f))
            }
        }
        item {
            val d = day
            SectionCard(title = null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shiftDay(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_day)) }
                    Text(d?.date?.let { dayText(it) } ?: "", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.shiftDay(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_day)) }
                }
                if (d != null) {
                    Text(stringResource(R.string.tracked_total, Notifications.formatDuration(d.totalMs)), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.untracked_total, Notifications.formatDuration(d.untrackedMs)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val max = d.totals.maxOfOrNull { it.second } ?: 1L
                    d.totals.forEach { (a, ms) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.name, modifier = Modifier.weight(0.35f), style = MaterialTheme.typography.bodyMedium)
                            Box(Modifier.weight(0.45f).height(10.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                Box(Modifier.fillMaxWidth(ms.toFloat() / max).fillMaxHeight().background(parseHex(a.colorHex)))
                            }
                            Text(Notifications.formatDuration(ms), modifier = Modifier.weight(0.2f).padding(start = 8.dp), style = LifeType.monoTime)
                        }
                    }
                }
            }
        }
        val sessions = day?.sessions.orEmpty()
        items(sessions, key = { it.id }) { s ->
            val act = activities.firstOrNull { it.id == s.activityId }
            val zone = c.clock.zone()
            fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { String.format(java.util.Locale.ROOT, "%02d:%02d", it.hour, it.minute) }
            ListRow(
                title = act?.name ?: "?",
                subtitle = hm(s.startMs) + " – " + (s.endMs?.let { hm(it) } ?: stringResource(R.string.now)),
                leading = { ColorDot(parseHex(act?.colorHex ?: "#6B7480"), 12) },
                trailing = { Text(Notifications.formatDuration(TimeRepository.effectiveMs(s, System.currentTimeMillis())), style = LifeType.monoTime) },
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { addActOpen = true }) { Text(stringResource(R.string.add_activity)) }
                TextButton(onClick = { manageOpen = true }) { Text(stringResource(R.string.manage_activities)) }
            }
        }
    }

    }

    ResolveStopHost(stopHandler)

    if (backfillOpen) {
        var act by remember { mutableStateOf(activities.firstOrNull()) }
        var start by remember { mutableStateOf(LocalTime.now().minusHours(1).withSecond(0).withNano(0)) }
        var end by remember { mutableStateOf(LocalTime.now().withSecond(0).withNano(0)) }
        val date = day?.date ?: c.clock.today()
        AlertDialog(
            onDismissRequest = { backfillOpen = false },
            title = { Text(stringResource(R.string.add_past_time)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(dayText(date), style = MaterialTheme.typography.labelLarge)
                    ChoiceDropdown(stringResource(R.string.activity), activities, act, { it.name }, { act = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimePickerDialogButton(start, { start = it }, stringResource(R.string.start_time), Modifier.weight(1f))
                        TimePickerDialogButton(end, { end = it }, stringResource(R.string.end_time), Modifier.weight(1f))
                    }
                    Text(stringResource(R.string.backfill_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = act != null, onClick = {
                    val a = act ?: return@TextButton
                    vm.backfill(a.id, date, start, end, onError = { e -> snack?.show(err(e)) }) { backfillOpen = false; snack?.show(ctx.getString(R.string.time_saved)) }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { backfillOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (addActOpen) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(ActivityType.OTHER) }
        var color by remember { mutableStateOf(palette.random()) }
        AlertDialog(
            onDismissRequest = { addActOpen = false },
            title = { Text(stringResource(R.string.add_activity)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ChoiceDropdown(stringResource(R.string.type), ActivityType.entries, type, { activityTypeLabel(ctx, it) }, { type = it })
                    ChoiceDropdown(stringResource(R.string.color), palette, color, { it }, { color = it })
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.addActivity(name, type, color) { e -> snack?.show(err(e)) }; addActOpen = false }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton(onClick = { addActOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (manageOpen) {
        AlertDialog(
            onDismissRequest = { manageOpen = false },
            title = { Text(stringResource(R.string.manage_activities)) },
            text = {
                Column {
                    activities.forEach { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(parseHex(a.colorHex), 12)
                            Text(a.name, modifier = Modifier.weight(1f).padding(start = 8.dp))
                            IconButton(onClick = { vm.archive(a.id) { e -> snack?.show(err(e)) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.archive))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { manageOpen = false }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

fun activityTypeLabel(ctx: android.content.Context, t: ActivityType): String = ctx.getString(
    when (t) {
        ActivityType.WORK -> R.string.act_type_work
        ActivityType.REST -> R.string.act_type_rest
        ActivityType.TRANSIT -> R.string.act_type_transit
        ActivityType.OTHER -> R.string.act_type_other
    }
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ActivityPanel(
    running: RunningActivity?,
    favorites: List<Activity>,
    onStart: (Long) -> Unit,
    onStop: () -> Unit,
    onPause: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running?.session?.startMs, running?.isPaused) {
        while (running != null && !running.isPaused) { now = System.currentTimeMillis(); delay(1000) }
        now = System.currentTimeMillis()
    }
    SectionCard(title = stringResource(R.string.current_activity)) {
        if (running != null) {
            Text(running.activity.name, style = MaterialTheme.typography.titleMedium)
            val ms = TimeRepository.effectiveMs(running.session, now)
            Text(formatHms(ms), style = LifeType.bigTimer, color = if (running.isPaused) MaterialTheme.colorScheme.onSurfaceVariant else uz.lifeos.app.core.ui.linkColor())
            if (running.isPaused) Text(stringResource(R.string.time_paused), style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MainButton(stringResource(R.string.action_stop), onStop, Modifier.weight(1f), R.drawable.ic_stop, container = Color(0xFFBF3027))
                PlainButton(stringResource(if (running.isPaused) R.string.action_resume else R.string.action_pause), onPause, Modifier.weight(1f), if (running.isPaused) R.drawable.ic_play else R.drawable.ic_pause)
            }
        } else {
            Text(stringResource(R.string.no_activity_running), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val others = favorites.filter { it.id != running?.activity?.id }
        if (others.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                others.forEach { a ->
                    PickChip(a.name, false, { onStart(a.id) }, icon = R.drawable.ic_play)
                }
            }
        }
    }
}

fun formatHms(ms: Long): String {
    val s = ms / 1000
    return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
}
