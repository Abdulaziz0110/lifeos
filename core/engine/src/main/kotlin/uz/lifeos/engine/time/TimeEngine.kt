package uz.lifeos.engine.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Vaqt hodisasi turlari (append-only log). @see REQ-TIME-05 */
enum class TimeEventType { START, STOP, SWITCH, PAUSE, RESUME, MARK, BACKFILL }

data class TimeEvent(
    val id: Long,
    val type: TimeEventType,
    val activityId: Long?,
    val atMs: Long,
    /** Faqat BACKFILL uchun: oraliq oxiri. */
    val endMs: Long? = null,
    val undone: Boolean = false,
)

enum class SessionFlag { NEEDS_CONFIRM, BACKFILLED, TRIMMED }

data class Session(
    val activityId: Long,
    val startMs: Long,
    val endMs: Long?,
    val pausedMs: Long = 0L,
    val flags: Set<SessionFlag> = emptySet(),
    val sourceEventIds: List<Long> = emptyList(),
) {
    val isRunning: Boolean get() = endMs == null

    /** Samarali davomiylik (pauzasiz). Ochiq sessiya uchun [nowMs] gacha. */
    fun effectiveMs(nowMs: Long): Long {
        val end = endMs ?: nowMs
        return (end - startMs - pausedMs).coerceAtLeast(0L)
    }
}

sealed interface TimeAnomaly {
    val eventId: Long
    /** STOP keldi, lekin hech narsa ishlamayapti. */
    data class StopWhileIdle(override val eventId: Long, val activityId: Long?) : TimeAnomaly
    /** STOP(a) keldi, lekin b ishlayapti. */
    data class StopMismatch(override val eventId: Long, val requested: Long?, val running: Long) : TimeAnomaly
    data class PauseInvalid(override val eventId: Long) : TimeAnomaly
    data class DuplicateStart(override val eventId: Long, val activityId: Long) : TimeAnomaly
}

/** Joriy holat (asosiy trek). */
sealed interface TrackState {
    object Idle : TrackState
    data class Running(val activityId: Long, val startMs: Long, val pausedMs: Long, val pausedSinceMs: Long?) : TrackState {
        val isPaused: Boolean get() = pausedSinceMs != null
    }
}

data class Projection(val sessions: List<Session>, val anomalies: List<TimeAnomaly>, val state: TrackState)

/**
 * Hodisalardan sessiyalarni quradi. Deterministik: bir xil hodisalar → bir xil natija.
 * Siyosat: bitta asosiy trek (SINGLE_MAIN_TRACK); BACKFILL ustma-ust tushgan sessiyalarni qisqartiradi.
 * Noaniq STOP hech qachon jimgina hal qilinmaydi — anomaliya sifatida qaytadi.
 * @see REQ-TIME-01 @see REQ-TIME-05 @see REQ-TIME-07
 */
object TimeProjector {

    fun project(events: List<TimeEvent>): Projection {
        val ordered = events.filter { !it.undone }.sortedWith(compareBy<TimeEvent> { it.atMs }.thenBy { it.id })
        val sessions = ArrayList<Session>()
        val backfills = ArrayList<Session>()
        val anomalies = ArrayList<TimeAnomaly>()
        var state: TrackState = TrackState.Idle
        var runningSources = ArrayList<Long>()

        fun close(at: Long, closingEvent: Long) {
            val s = state as TrackState.Running
            val pausedTotal = s.pausedMs + (s.pausedSinceMs?.let { at - it } ?: 0L)
            runningSources.add(closingEvent)
            sessions.add(Session(s.activityId, s.startMs, at, pausedTotal, emptySet(), runningSources.toList()))
            state = TrackState.Idle
            runningSources = ArrayList()
        }

        for (e in ordered) {
            when (e.type) {
                TimeEventType.START, TimeEventType.SWITCH -> {
                    val a = e.activityId ?: continue
                    val cur = state
                    if (cur is TrackState.Running) {
                        if (cur.activityId == a && !cur.isPaused) {
                            anomalies.add(TimeAnomaly.DuplicateStart(e.id, a))
                            continue
                        }
                        if (cur.activityId == a && cur.isPaused) {
                            // START bir xil faoliyat pauzada — RESUME deb qabul qilinadi
                            state = cur.copy(pausedMs = cur.pausedMs + (e.atMs - (cur.pausedSinceMs ?: e.atMs)), pausedSinceMs = null)
                            runningSources.add(e.id)
                            continue
                        }
                        close(e.atMs, e.id)
                    }
                    state = TrackState.Running(a, e.atMs, 0L, null)
                    runningSources = arrayListOf(e.id)
                }
                TimeEventType.STOP -> {
                    val cur = state
                    when {
                        cur is TrackState.Idle -> anomalies.add(TimeAnomaly.StopWhileIdle(e.id, e.activityId))
                        cur is TrackState.Running && (e.activityId == null || e.activityId == cur.activityId) -> close(e.atMs, e.id)
                        cur is TrackState.Running -> anomalies.add(TimeAnomaly.StopMismatch(e.id, e.activityId, cur.activityId))
                    }
                }
                TimeEventType.PAUSE -> {
                    val cur = state
                    if (cur is TrackState.Running && !cur.isPaused) {
                        state = cur.copy(pausedSinceMs = e.atMs); runningSources.add(e.id)
                    } else anomalies.add(TimeAnomaly.PauseInvalid(e.id))
                }
                TimeEventType.RESUME -> {
                    val cur = state
                    if (cur is TrackState.Running && cur.isPaused) {
                        state = cur.copy(pausedMs = cur.pausedMs + (e.atMs - (cur.pausedSinceMs ?: e.atMs)), pausedSinceMs = null)
                        runningSources.add(e.id)
                    } else anomalies.add(TimeAnomaly.PauseInvalid(e.id))
                }
                TimeEventType.MARK -> Unit
                TimeEventType.BACKFILL -> {
                    val a = e.activityId
                    val end = e.endMs
                    if (a != null && end != null && end > e.atMs) {
                        backfills.add(Session(a, e.atMs, end, 0L, setOf(SessionFlag.BACKFILLED), listOf(e.id)))
                    }
                }
            }
        }
        val cur = state
        if (cur is TrackState.Running) {
            sessions.add(Session(cur.activityId, cur.startMs, null, cur.pausedMs, emptySet(), runningSources.toList()))
        }

        var result: List<Session> = sessions
        for (b in backfills) result = applyBackfill(result, b)
        return Projection(result.sortedWith(compareBy<Session> { it.startMs }.thenBy { it.activityId }), anomalies, state)
    }

    /** Backfill oralig'i bilan ustma-ust tushgan sessiyalarni qisqartiradi/bo'ladi. */
    internal fun applyBackfill(existing: List<Session>, b: Session): List<Session> {
        val bEnd = b.endMs ?: return existing + b
        val out = ArrayList<Session>()
        for (s in existing) {
            val sEnd = s.endMs ?: Long.MAX_VALUE
            if (sEnd <= b.startMs || s.startMs >= bEnd) { out.add(s); continue }
            if (s.startMs < b.startMs) {
                out.add(s.copy(endMs = b.startMs, pausedMs = 0L, flags = s.flags + SessionFlag.TRIMMED))
            }
            if (sEnd > bEnd) {
                out.add(s.copy(startMs = bEnd, endMs = s.endMs, pausedMs = 0L, flags = s.flags + SessionFlag.TRIMMED))
            }
        }
        out.add(b)
        return out
    }
}

/** Sessiyani mahalliy kunlarga bo'lish (yarim tun, DST). @see REQ-TIME-02 @see REQ-TIME-03 */
object SessionSplitter {
    fun splitByLocalDay(startMs: Long, endMs: Long, zone: ZoneId): List<Pair<LocalDate, Long>> {
        if (endMs <= startMs) return emptyList()
        val out = ArrayList<Pair<LocalDate, Long>>()
        var cursor = startMs
        while (cursor < endMs) {
            val day = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val nextDayStart = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val segEnd = minOf(endMs, nextDayStart)
            out.add(day to (segEnd - cursor))
            cursor = segEnd
        }
        return out
    }

    /** Kunlar bo'yicha yig'indi (ms), har bir faoliyat uchun. */
    fun totalsByDay(sessions: List<Session>, zone: ZoneId, nowMs: Long): Map<LocalDate, Map<Long, Long>> {
        val out = HashMap<LocalDate, HashMap<Long, Long>>()
        for (s in sessions) {
            val end = s.endMs ?: nowMs
            val parts = splitByLocalDay(s.startMs, end, zone)
            val total = parts.sumOf { it.second }
            // pauza ulushini proporsional taqsimlash
            for ((d, ms) in parts) {
                val pausedShare = if (total == 0L) 0L else s.pausedMs * ms / total
                val m = out.getOrPut(d) { HashMap() }
                m[s.activityId] = (m[s.activityId] ?: 0L) + (ms - pausedShare).coerceAtLeast(0L)
            }
        }
        return out
    }

    fun dayLengthMs(date: LocalDate, zone: ZoneId): Long =
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - date.atStartOfDay(zone).toInstant().toEpochMilli()
}

/** Noaniq STOP uchun takliflar. @see N05 */
enum class ProposalKind { LAST_EVENT, USUAL_START, PICK_TIME, MARK_ONLY }

data class ResolutionProposal(val kind: ProposalKind, val startMs: Long?)

object AmbiguityResolver {
    /**
     * @param lastEventMs oxirgi yopilgan sessiya tugashi yoki bugungi oxirgi hodisa (stopAt dan oldin)
     * @param previousStartsMs shu faoliyatning oldingi boshlanishlari (oxirgi ~10 kun)
     */
    fun proposals(
        stopAtMs: Long,
        lastEventMs: Long?,
        previousStartsMs: List<Long>,
        zone: ZoneId,
    ): List<ResolutionProposal> {
        val out = ArrayList<ResolutionProposal>()
        if (lastEventMs != null && lastEventMs < stopAtMs) out.add(ResolutionProposal(ProposalKind.LAST_EVENT, lastEventMs))
        val usual = usualStart(stopAtMs, previousStartsMs, zone)
        if (usual != null && usual < stopAtMs && (lastEventMs == null || usual != lastEventMs)) {
            out.add(ResolutionProposal(ProposalKind.USUAL_START, usual))
        }
        out.add(ResolutionProposal(ProposalKind.PICK_TIME, null))
        out.add(ResolutionProposal(ProposalKind.MARK_ONLY, null))
        return out
    }

    /** Oldingi boshlanishlarning mahalliy vaqt medianasi, [stopAtMs] kunida. */
    fun usualStart(stopAtMs: Long, previousStartsMs: List<Long>, zone: ZoneId): Long? {
        if (previousStartsMs.isEmpty()) return null
        val seconds = previousStartsMs.takeLast(10)
            .map { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toSecondOfDay() }
            .sorted()
        val n = seconds.size
        val median = if (n % 2 == 1) seconds[n / 2] else (seconds[n / 2 - 1] + seconds[n / 2]) / 2
        val day = Instant.ofEpochMilli(stopAtMs).atZone(zone).toLocalDate()
        return ZonedDateTime.of(day, LocalTime.ofSecondOfDay(median.toLong()), zone).toInstant().toEpochMilli()
    }
}
