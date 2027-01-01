package uz.lifeos.app.feature.plan

import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.core.ui.PickChip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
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
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SegmentBar
import uz.lifeos.app.core.ui.EmptyState
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.rememberErrorMessage
import uz.lifeos.app.data.db.TaskEntity
import uz.lifeos.app.data.repo.HabitView
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.feature.root.LocalContainer
import java.time.LocalDate

class PlanVm(private val c: AppContainer) : ViewModel() {
    val tasks: StateFlow<List<TaskEntity>> = c.plan.observeTasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val habits: StateFlow<List<HabitView>> = c.plan.observeHabitViews().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val today: LocalDate get() = c.clock.today()

    private fun run(onError: (Throwable) -> Unit, block: suspend () -> Unit) = viewModelScope.launch { try { block() } catch (e: Exception) { onError(e) } }

    fun add(title: String, due: LocalDate?, onError: (Throwable) -> Unit) = run(onError) { c.plan.addTask(title, due, null) }
    fun done(t: TaskEntity, done: Boolean) = run({}) { c.plan.setDone(t.id, done) }
    fun postpone(t: TaskEntity, days: Long) = run({}) { c.plan.postpone(t.id, days) }
    fun delete(t: TaskEntity, deleted: Boolean) = run({}) { c.plan.delete(t.id, deleted) }
    fun addHabit(name: String, target: Int, onError: (Throwable) -> Unit) = run(onError) { c.plan.addHabit(name, target) }
    fun setHabit(h: HabitView, status: String?) = run({}) { c.plan.setHabitToday(h.habit.id, status) }
    fun archiveHabit(h: HabitView) = run({}) { c.plan.archiveHabit(h.habit) }
}

/** Reja: vazifalar (S31) va odatlar (S38). */
@Composable
fun PlanScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val vm: PlanVm = viewModel { PlanVm(c) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    ScreenScaffold(stringResource(R.string.tab_plan), onBack) {
        Column(Modifier.fillMaxSize()) {
            SegmentBar(listOf(0, 1), tab, { ctx.getString(if (it == 0) R.string.tasks else R.string.habits) }, { tab = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp))
            if (tab == 0) TasksTab(vm) else HabitsTab(vm)
        }
    }
}

@Composable
private fun TasksTab(vm: PlanVm) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    val ctx = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var dueChoice by rememberSaveable { mutableIntStateOf(0) } // 0 bugun, 1 ertaga, 2 muddatsiz
    val today = vm.today
    val open = tasks.filter { it.status == "OPEN" }
    val sections = listOf(
        R.string.sec_overdue to open.filter { it.dueLocalDate != null && it.dueLocalDate < today.toString() },
        R.string.sec_today to open.filter { it.dueLocalDate == today.toString() },
        R.string.sec_upcoming to open.filter { it.dueLocalDate != null && it.dueLocalDate > today.toString() },
        R.string.sec_no_date to open.filter { it.dueLocalDate == null },
        R.string.sec_done to tasks.filter { it.status == "DONE" }.take(30),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.new_task)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PickChip(stringResource(R.string.today), dueChoice == 0, { dueChoice = 0 })
                    PickChip(stringResource(R.string.tomorrow), dueChoice == 1, { dueChoice = 1 })
                    PickChip(stringResource(R.string.no_date), dueChoice == 2, { dueChoice = 2 })
                }
                MainButton(stringResource(R.string.add), {
                    val due = when (dueChoice) { 0 -> today; 1 -> today.plusDays(1); else -> null }
                    vm.add(title, due) { e -> snack?.show(err(e)) }
                    title = ""
                }, Modifier.fillMaxWidth(), R.drawable.ic_plus, enabled = title.isNotBlank())
            }
        }
        if (tasks.isEmpty()) item { EmptyState(R.string.no_tasks) }
        sections.forEach { (label, list) ->
            if (list.isNotEmpty()) {
                item(key = "h$label") { Text(stringResource(label), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp)) }
                items(list, key = { it.id }) { t ->
                    TaskRow(t, onToggle = { vm.done(t, it) }, onPostpone = { vm.postpone(t, 1) }, onDelete = {
                        vm.delete(t, true)
                        snack?.show(ctx.getString(R.string.deleted), ctx.getString(R.string.undo)) { vm.delete(t, false) }
                    })
                }
            }
        }
    }
}

@Composable
private fun TaskRow(t: TaskEntity, onToggle: (Boolean) -> Unit, onPostpone: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = t.status == "DONE", onCheckedChange = onToggle)
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (t.status == "DONE") TextDecoration.LineThrough else null)
            val sub = listOfNotNull(t.dueLocalDate?.let { uz.lifeos.app.core.ui.DateText.day(LocalContext.current, it) }, t.dueTime).joinToString(" ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_actions)) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.postpone_day)) }, onClick = { menu = false; onPostpone() })
            DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; onDelete() })
        }
    }
}

@Composable
private fun HabitsTab(vm: PlanVm) {
    val habits by vm.habits.collectAsStateWithLifecycle()
    val snack = LocalSnack.current
    val err = rememberErrorMessage()
    var adding by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TextButton(onClick = { adding = true }) { Text(stringResource(R.string.add_habit)) } }
        if (habits.isEmpty()) item { EmptyState(R.string.no_habits) }
        items(habits, key = { it.habit.id }) { h ->
            SectionCard(title = h.habit.name, action = {
                TextButton(onClick = { vm.archiveHabit(h) }) { Text(stringResource(R.string.archive)) }
            }) {
                Text(stringResource(R.string.habit_stats, h.streak, h.doneThisWeek, h.habit.targetPerWeek), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(h.doneToday, { vm.setHabit(h, if (h.doneToday) null else "DONE") }, label = { Text(stringResource(R.string.done_today)) })
                    FilterChip(h.skippedToday, { vm.setHabit(h, if (h.skippedToday) null else "SKIPPED") }, label = { Text(stringResource(R.string.skip_today)) })
                }
                HabitHeatmap(h.last84)
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var target by remember { mutableStateOf(7f) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.add_habit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.target_per_week, target.toInt()))
                    androidx.compose.material3.Slider(value = target, onValueChange = { target = it }, valueRange = 1f..7f, steps = 5)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.addHabit(name, target.toInt()) { e -> snack?.show(err(e)) }; adding = false }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** 12 haftalik issiqlik xaritasi (Canvas, kutubxonasiz). */
@Composable
private fun HabitHeatmap(days: List<Boolean>) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
        val cols = 12
        val rows = 7
        val gap = 3.dp.toPx()
        val cell = minOf((size.width - gap * (cols - 1)) / cols, (size.height - gap * (rows - 1)) / rows)
        days.forEachIndexed { i, done ->
            val col = i / rows
            val row = i % rows
            drawRoundRect(
                color = if (done) on else off,
                topLeft = Offset(col * (cell + gap), row * (cell + gap)),
                size = Size(cell, cell),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}
