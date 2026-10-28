package uz.lifeos.app.data.repo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import uz.lifeos.app.data.db.HabitEntity
import uz.lifeos.app.data.db.HabitLogEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.db.TaskEntity
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.domain.Ids
import java.time.LocalDate
import java.time.LocalTime

data class HabitView(
    val habit: HabitEntity,
    val doneToday: Boolean,
    val skippedToday: Boolean,
    val streak: Int,
    val doneThisWeek: Int,
    /** Oxirgi 84 kun (12 hafta): true = bajarilgan. Indeks 0 — eng eski. */
    val last84: List<Boolean>,
)

/** Vazifalar va odatlar (M5, soddalashtirilgan). @see F17 */
class PlanRepository(
    private val db: LifeOsDatabase,
    private val clock: Clock,
    private val events: DomainEvents,
) {
    private val dao = db.plan()

    fun observeTasks() = dao.observeTasks()
    fun observeTodayTasks(limit: Int = 5) = dao.observeTodayTasks(clock.today().toString(), limit)

    suspend fun addTask(title: String, due: LocalDate?, time: LocalTime?, priority: Int = 0): Long {
        val t = title.trim()
        if (t.isEmpty()) throw AppError.Validation("title_empty")
        val id = dao.insertTask(TaskEntity(uuid = Ids.uuid(), title = t.take(300), dueLocalDate = due?.toString(),
            dueTime = time?.toString(), priority = priority, status = "OPEN", createdAtMs = clock.nowMs()))
        events.publish(DomainEvent.TasksChanged)
        return id
    }

    suspend fun setDone(id: Long, done: Boolean) {
        val t = dao.task(id) ?: throw AppError.NotFound("task")
        dao.updateTask(t.copy(status = if (done) "DONE" else "OPEN", completedAtMs = if (done) clock.nowMs() else null))
        events.publish(DomainEvent.TasksChanged)
    }

    suspend fun postpone(id: Long, days: Long) {
        val t = dao.task(id) ?: throw AppError.NotFound("task")
        val base = maxOf(clock.today(), t.dueLocalDate?.let(LocalDate::parse) ?: clock.today())
        dao.updateTask(t.copy(dueLocalDate = base.plusDays(days).toString()))
        events.publish(DomainEvent.TasksChanged)
    }

    /** Soft delete (Undo bilan qaytariladi). */
    suspend fun delete(id: Long, deleted: Boolean) {
        val t = dao.task(id) ?: throw AppError.NotFound("task")
        dao.updateTask(t.copy(deletedAtMs = if (deleted) clock.nowMs() else null))
        events.publish(DomainEvent.TasksChanged)
    }

    // ---------------- odatlar ----------------

    fun observeHabitViews(): Flow<List<HabitView>> {
        val today = clock.today()
        val from = today.minusDays(400)
        return combine(dao.observeHabits(), dao.observeHabitLogs(from.toString(), today.toString())) { habits, logs ->
            val byHabit = logs.groupBy { it.habitId }
            habits.map { h -> view(h, byHabit[h.id].orEmpty(), today) }
        }
    }

    suspend fun addHabit(name: String, targetPerWeek: Int): Long {
        if (name.isBlank()) throw AppError.Validation("name_empty")
        return dao.insertHabit(HabitEntity(uuid = Ids.uuid(), name = name.trim(), targetPerWeek = targetPerWeek.coerceIn(1, 7), createdAtMs = clock.nowMs()))
    }

    suspend fun archiveHabit(h: HabitEntity) = dao.updateHabit(h.copy(archived = true))

    /** Bugun uchun holat: DONE / SKIPPED / null (o'chirish). */
    suspend fun setHabitToday(habitId: Long, status: String?) {
        val today = clock.today().toString()
        if (status == null) dao.deleteLog(habitId, today)
        else dao.upsertLog(HabitLogEntity(habitId = habitId, localDate = today, status = status))
    }

    companion object {
        /**
         * "Adolatli" streak: SKIPPED kun zanjirni uzmaydi (lekin oshirmaydi); bugun hali belgilanmagan bo'lsa
         * kechadan hisoblanadi.
         */
        fun streak(logs: Map<String, String>, today: LocalDate): Int {
            var d = if (logs[today.toString()] == null) today.minusDays(1) else today
            var count = 0
            var guard = 0
            while (guard < 3660) {
                when (logs[d.toString()]) {
                    "DONE" -> count++
                    "SKIPPED" -> Unit
                    else -> return count
                }
                d = d.minusDays(1); guard++
            }
            return count
        }
    }

    private fun view(h: HabitEntity, logs: List<HabitLogEntity>, today: LocalDate): HabitView {
        val map = logs.associate { it.localDate to it.status }
        val weekStart = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val doneWeek = (0L..6L).count { map[weekStart.plusDays(it).toString()] == "DONE" && !weekStart.plusDays(it).isAfter(today) }
        val last84 = (83 downTo 0).map { map[today.minusDays(it.toLong()).toString()] == "DONE" }
        return HabitView(h, map[today.toString()] == "DONE", map[today.toString()] == "SKIPPED", streak(map, today), doneWeek, last84)
    }
}
