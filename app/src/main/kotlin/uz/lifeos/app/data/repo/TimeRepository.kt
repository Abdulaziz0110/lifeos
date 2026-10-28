package uz.lifeos.app.data.repo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uz.lifeos.app.data.db.ActivityEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.db.TimeEventEntity
import uz.lifeos.app.data.db.TimeSessionEntity
import uz.lifeos.app.domain.Activity
import uz.lifeos.app.domain.ActivityType
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.domain.Dates
import uz.lifeos.app.domain.Ids
import uz.lifeos.engine.time.AmbiguityResolver
import uz.lifeos.engine.time.ResolutionProposal
import uz.lifeos.engine.time.Projection
import uz.lifeos.engine.time.Session
import uz.lifeos.engine.time.SessionFlag
import uz.lifeos.engine.time.SessionSplitter
import uz.lifeos.engine.time.TimeEvent
import uz.lifeos.engine.time.TimeEventType
import uz.lifeos.engine.time.TimeProjector
import uz.lifeos.engine.time.TrackState
import java.time.LocalDate

data class RunningActivity(val session: TimeSessionEntity, val activity: Activity, val isPaused: Boolean)

sealed interface StopResult {
    data class Stopped(val activityId: Long, val startMs: Long, val endMs: Long) : StopResult
    /** STOP noaniq — foydalanuvchi tanlashi kerak (N05). Hech narsa yozilmagan. */
    data class Ambiguous(val activityId: Long, val stopAtMs: Long, val runningActivityId: Long?, val proposals: List<ResolutionProposal>) : StopResult
}

data class DayTotals(val date: LocalDate, val byActivity: Map<Long, Long>, val totalMs: Long)

/**
 * Vaqt kuzatuvi: append-only event log + qayta quriladigan projection (L9, 13-bo'lim).
 * Barcha yozuvlar bitta mutex ostida (widget/tile/UI parallel bosishlari).
 * @see REQ-TIME-01..08
 */
class TimeRepository(
    private val db: LifeOsDatabase,
    private val clock: Clock,
    private val events: DomainEvents,
) {
    private val dao = db.time()
    private val mutex = Mutex()

    fun observeActivities(): Flow<List<Activity>> = dao.observeActivities().map { l -> l.map { it.toDomain() } }

    fun observeRunning(): Flow<RunningActivity?> =
        combine(dao.observeRunning(), dao.observeActivities()) { s, acts ->
            if (s == null) null else {
                val a = acts.firstOrNull { it.id == s.activityId } ?: dao.activity(s.activityId)
                a?.let { RunningActivity(s, it.toDomain(), isPausedNow(s)) }
            }
        }

    fun observeSessions(fromMs: Long, toMs: Long) = dao.observeSessionsBetween(fromMs, toMs)

    suspend fun activity(id: Long): Activity? = dao.activity(id)?.toDomain()
    suspend fun activityByKey(key: String): Activity? = dao.activityByKey(key)?.toDomain()
    suspend fun running(): TimeSessionEntity? = dao.running()

    suspend fun addActivity(name: String, type: ActivityType, colorHex: String, maxMinutes: Int): Long {
        if (name.isBlank()) throw AppError.Validation("name_empty")
        return dao.insertActivity(ActivityEntity(uuid = Ids.uuid(), name = name.trim(), type = type.name, colorHex = colorHex,
            maxExpectedMinutes = maxMinutes.coerceIn(15, 24 * 60), sortOrder = dao.activities().size))
    }

    suspend fun archiveActivity(id: Long) {
        val a = dao.activity(id) ?: return
        if (dao.running()?.activityId == id) throw AppError.Conflict("activity_running")
        dao.updateActivity(a.copy(archived = true))
    }

    /** START: ishlab turgan faoliyat bo'lsa — SWITCH (bir teginish). */
    suspend fun start(activityId: Long, source: String): Long = mutex.withLock {
        dao.activity(activityId) ?: throw AppError.NotFound("activity")
        val now = clock.nowMs()
        val cur = dao.running()
        if (cur != null && cur.activityId == activityId && !isPausedNow(cur)) return@withLock cur.startMs
        val type = if (cur != null && cur.activityId != activityId) TimeEventType.SWITCH else TimeEventType.START
        appendLive(TimeEventEntity(eventId = Ids.uuid(), type = type.name, activityId = activityId, atMs = now,
            zoneId = clock.zone().id, source = source, createdAtMs = now))
        if (cur != null && cur.activityId != activityId) {
            events.publish(DomainEvent.SessionClosed(cur.activityId, cur.startMs, now))
        }
        events.publish(DomainEvent.TimeChanged(true))
        now
    }

    /**
     * STOP. [activityId] null — ishlab turganini to'xtatish.
     * IDLE yoki boshqa faoliyat ishlayotgan bo'lsa → [StopResult.Ambiguous], hech narsa yozilmaydi.
     */
    suspend fun stop(activityId: Long?, source: String): StopResult = mutex.withLock {
        val now = clock.nowMs()
        val cur = dao.running()
        if (cur != null && (activityId == null || activityId == cur.activityId)) {
            appendLive(TimeEventEntity(eventId = Ids.uuid(), type = TimeEventType.STOP.name, activityId = cur.activityId, atMs = now,
                zoneId = clock.zone().id, source = source, createdAtMs = now))
            events.publish(DomainEvent.SessionClosed(cur.activityId, cur.startMs, now))
            events.publish(DomainEvent.TimeChanged(false))
            return@withLock StopResult.Stopped(cur.activityId, cur.startMs, now)
        }
        val target = activityId ?: dao.activityByKey("work")?.id ?: throw AppError.NotFound("activity")
        val lastEnd = dao.lastClosedEndBefore(now)
        val todayStart = Dates.startOfDayMs(clock.today(), clock.zone())
        val lastEvent = lastEnd?.takeIf { it >= todayStart - 12 * 3_600_000L }
        val starts = dao.recentStarts(target, todayStart, 10)
        StopResult.Ambiguous(target, now, cur?.activityId, AmbiguityResolver.proposals(now, lastEvent, starts, clock.zone()))
    }

    /** Noaniqlikni hal qilish: o'tgan oraliqni BACKFILL sifatida yozadi. */
    suspend fun backfill(activityId: Long, startMs: Long, endMs: Long, source: String) = mutex.withLock {
        if (endMs <= startMs) throw AppError.Validation("time_range")
        if (endMs > clock.nowMs() + 60_000) throw AppError.Validation("time_future")
        dao.activity(activityId) ?: throw AppError.NotFound("activity")
        db.withTransaction {
            dao.insertEvent(TimeEventEntity(eventId = Ids.uuid(), type = TimeEventType.BACKFILL.name, activityId = activityId,
                atMs = startMs, endMs = endMs, zoneId = clock.zone().id, source = source, createdAtMs = clock.nowMs()))
            rebuildLocked()
        }
        events.publish(DomainEvent.SessionClosed(activityId, startMs, endMs))
        events.publish(DomainEvent.TimeChanged(dao.running() != null))
    }

    suspend fun mark(note: String, source: String) = mutex.withLock {
        val now = clock.nowMs()
        dao.insertEvent(TimeEventEntity(eventId = Ids.uuid(), type = TimeEventType.MARK.name, activityId = null, atMs = now,
            zoneId = clock.zone().id, source = source, note = note.take(200), createdAtMs = now))
    }

    suspend fun pauseOrResume(source: String) = mutex.withLock {
        val cur = dao.running() ?: return@withLock
        val now = clock.nowMs()
        val type = if (isPausedNow(cur)) TimeEventType.RESUME else TimeEventType.PAUSE
        appendLive(TimeEventEntity(eventId = Ids.uuid(), type = type.name, activityId = cur.activityId, atMs = now,
            zoneId = clock.zone().id, source = source, createdAtMs = now))
        events.publish(DomainEvent.TimeChanged(true))
    }

    /** Oxirgi foydalanuvchi hodisasini bekor qilish (undone=true) + qayta qurish. @see REQ-TIME-07 */
    suspend fun undoLast(): Boolean = mutex.withLock {
        val last = dao.lastUserEvent() ?: return@withLock false
        db.withTransaction {
            dao.markUndone(last.id)
            rebuildLocked()
        }
        events.publish(DomainEvent.TimeChanged(dao.running() != null))
        true
    }

    /** To'liq qayta qurish (Data Doctor, restore, migratsiya). Deterministik. @see REQ-TIME-05 */
    suspend fun rebuild() = mutex.withLock { db.withTransaction { rebuildLocked() } }

    private suspend fun rebuildLocked() {
        val evs = dao.allEvents().map { it.toEngine() }
        val projection = TimeProjector.project(evs)
        dao.clearSessions()
        dao.insertSessions(projection.toEntities())
    }

    /**
     * Jonli hodisa: faqat joriy sessiya boshidan beri bo'lgan hodisalar qayta loyihalanadi
     * (to'liq rebuild'dan tez, natija bir xil).
     */
    private suspend fun appendLive(e: TimeEventEntity) {
        db.withTransaction {
            val last = dao.lastEvent()
            dao.insertEvent(e)
            if (last != null && e.atMs < last.atMs) { rebuildLocked(); return@withTransaction }
            val cur = dao.running()
            // qisqartirilgan (TRIMMED) ochiq sessiya — boshlanish hodisasi cutoff'dan oldin bo'lishi mumkin
            if (cur != null && cur.flags.contains(SessionFlag.TRIMMED.name)) { rebuildLocked(); return@withTransaction }
            val cutoff = cur?.startMs ?: e.atMs
            val subset = dao.allEventsSince(cutoff).map { it.toEngine() }
            val projection = TimeProjector.project(subset)
            dao.deleteSessionsFrom(cutoff)
            dao.insertSessions(projection.toEntities())
        }
    }

    /** Kun bo'yicha faoliyat yig'indilari (yarim tundan o'tganlar to'g'ri bo'linadi). */
    suspend fun dayTotals(date: LocalDate): DayTotals {
        val zone = clock.zone()
        val from = Dates.startOfDayMs(date, zone)
        val to = Dates.startOfDayMs(date.plusDays(1), zone)
        val sessions = dao.sessionsBetween(from, to).map { it.toEngine() }
        val totals = SessionSplitter.totalsByDay(sessions, zone, clock.nowMs())[date].orEmpty()
        return DayTotals(date, totals, totals.values.sum())
    }

    suspend fun workMinutes(date: LocalDate): Long {
        val workIds = dao.activities().filter { it.type == ActivityType.WORK.name }.map { it.id }.toSet()
        return dayTotals(date).byActivity.filterKeys { it in workIds }.values.sum() / 60_000L
    }

    private fun isPausedNow(s: TimeSessionEntity): Boolean = pausedSince(s) != null

    companion object {
        /** Projection'da "hozir pauzada" belgisi (faqat ochiq sessiya uchun): `PAUSED:<sinceMs>`. */
        const val PAUSED_PREFIX = "PAUSED:"

        fun pausedSince(s: TimeSessionEntity): Long? =
            s.flags.split(',').firstOrNull { it.startsWith(PAUSED_PREFIX) }?.removePrefix(PAUSED_PREFIX)?.toLongOrNull()

        /** Ochiq sessiyaning samarali davomiyligi (joriy pauzani ham chiqarib). */
        fun effectiveMs(s: TimeSessionEntity, nowMs: Long): Long {
            val end = s.endMs ?: (pausedSince(s) ?: nowMs)
            return (end - s.startMs - s.pausedMs).coerceAtLeast(0L)
        }
    }

    private fun Projection.toEntities(): List<TimeSessionEntity> {
        val st = state
        val pausedAt = if (st is TrackState.Running) st.pausedSinceMs else null
        return sessions.map { sess ->
            val flagNames = sess.flags.map { it.name }.toMutableList()
            if (sess.endMs == null && pausedAt != null) flagNames.add(PAUSED_PREFIX + pausedAt)
            TimeSessionEntity(activityId = sess.activityId, startMs = sess.startMs, endMs = sess.endMs, pausedMs = sess.pausedMs, flags = flagNames.joinToString(","))
        }
    }

    private fun TimeEventEntity.toEngine() = TimeEvent(
        id = id, type = TimeEventType.valueOf(type), activityId = activityId, atMs = atMs, endMs = endMs, undone = undone,
    )

    private fun TimeSessionEntity.toEngine() = Session(activityId, startMs, endMs ?: pausedSince(this), pausedMs)
}

internal fun ActivityEntity.toDomain() = Activity(
    id = id, name = name, type = ActivityType.entries.firstOrNull { it.name == type } ?: ActivityType.OTHER,
    colorHex = colorHex, maxExpectedMinutes = maxExpectedMinutes, favorite = favorite,
)
