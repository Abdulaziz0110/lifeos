package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.time.AmbiguityResolver
import uz.lifeos.engine.time.ProposalKind
import uz.lifeos.engine.time.SessionFlag
import uz.lifeos.engine.time.SessionSplitter
import uz.lifeos.engine.time.TimeAnomaly
import uz.lifeos.engine.time.TimeEvent
import uz.lifeos.engine.time.TimeEventType.BACKFILL
import uz.lifeos.engine.time.TimeEventType.MARK
import uz.lifeos.engine.time.TimeEventType.PAUSE
import uz.lifeos.engine.time.TimeEventType.RESUME
import uz.lifeos.engine.time.TimeEventType.START
import uz.lifeos.engine.time.TimeEventType.STOP
import uz.lifeos.engine.time.TimeEventType.SWITCH
import uz.lifeos.engine.time.TimeProjector
import uz.lifeos.engine.time.TrackState
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimeEngineTest {
    private val zone = ZoneId.of("Asia/Tashkent")
    private fun t(s: String): Long = ZonedDateTime.of(java.time.LocalDateTime.parse(s), zone).toInstant().toEpochMilli()
    private val WORK = 1L
    private val REST = 2L
    private val H = 3_600_000L

    @Test
    fun req_time_01_rest_15_to_16_is_60_minutes() {
        val p = TimeProjector.project(listOf(
            TimeEvent(1, START, REST, t("2026-10-28T15:00")),
            TimeEvent(2, STOP, REST, t("2026-10-28T16:00")),
        ))
        assertEquals(1, p.sessions.size)
        assertEquals(60 * 60_000L, p.sessions[0].effectiveMs(0))
        assertIs<TrackState.Idle>(p.state)
    }

    @Test
    fun switch_closes_previous_in_one_tap() {
        val p = TimeProjector.project(listOf(
            TimeEvent(1, START, WORK, t("2026-10-28T09:00")),
            TimeEvent(2, START, REST, t("2026-10-28T13:00")),
            TimeEvent(3, SWITCH, WORK, t("2026-10-28T14:00")),
        ))
        assertEquals(3, p.sessions.size)
        assertEquals(4 * H, p.sessions[0].effectiveMs(0))
        assertEquals(H, p.sessions[1].effectiveMs(0))
        assertNull(p.sessions[2].endMs)
        assertTrue(p.anomalies.isEmpty())
    }

    @Test
    fun req_time_04_stop_while_idle_is_anomaly_never_silent() {
        val p = TimeProjector.project(listOf(TimeEvent(1, STOP, WORK, t("2026-10-28T15:00"))))
        assertTrue(p.sessions.isEmpty())
        assertIs<TimeAnomaly.StopWhileIdle>(p.anomalies.single())
        val q = TimeProjector.project(listOf(
            TimeEvent(1, START, REST, t("2026-10-28T15:00")),
            TimeEvent(2, STOP, WORK, t("2026-10-28T15:30")),
        ))
        assertIs<TimeAnomaly.StopMismatch>(q.anomalies.single())
        assertNull(q.sessions.single().endMs)
    }

    @Test
    fun pause_resume_excludes_pause() {
        val p = TimeProjector.project(listOf(
            TimeEvent(1, START, WORK, t("2026-10-28T09:00")),
            TimeEvent(2, PAUSE, null, t("2026-10-28T10:00")),
            TimeEvent(3, RESUME, null, t("2026-10-28T10:30")),
            TimeEvent(4, MARK, null, t("2026-10-28T11:00")),
            TimeEvent(5, PAUSE, null, t("2026-10-28T11:30")),
            TimeEvent(6, STOP, WORK, t("2026-10-28T12:00")),
        ))
        assertEquals(2 * H, p.sessions.single().effectiveMs(0))
    }

    @Test
    fun req_time_07_undo_and_backfill_trim() {
        val events = listOf(
            TimeEvent(1, START, WORK, t("2026-10-28T09:00")),
            TimeEvent(2, STOP, WORK, t("2026-10-28T17:00")),
            TimeEvent(3, BACKFILL, REST, t("2026-10-28T12:00"), endMs = t("2026-10-28T13:00")),
            TimeEvent(4, START, REST, t("2026-10-28T18:00"), undone = true),
        )
        val p = TimeProjector.project(events)
        assertEquals(3, p.sessions.size)
        assertEquals(listOf(3 * H, H, 4 * H), p.sessions.map { it.effectiveMs(0) })
        assertTrue(SessionFlag.BACKFILLED in p.sessions[1].flags)
        assertTrue(SessionFlag.TRIMMED in p.sessions[0].flags)
        assertIs<TrackState.Idle>(p.state)
    }

    @Test
    fun req_time_05_rebuild_is_deterministic_regardless_of_input_order() {
        val rnd = Random(7)
        val base = t("2026-01-01T00:00")
        val events = (1..2000).map { i ->
            val type = listOf(START, STOP, SWITCH, PAUSE, RESUME, MARK)[rnd.nextInt(6)]
            TimeEvent(i.toLong(), type, rnd.nextLong(1, 5), base + rnd.nextLong(0, 365L * 24 * H))
        }
        val a = TimeProjector.project(events)
        val b = TimeProjector.project(events.shuffled(Random(99)))
        assertEquals(a, b)
        // sessiyalar ustma-ust tushmaydi (asosiy trek)
        val closed = a.sessions.filter { it.endMs != null }
        for (i in 1 until closed.size) assertTrue(closed[i].startMs >= closed[i - 1].endMs!!)
    }

    @Test
    fun req_time_02_cross_midnight_split() {
        val parts = SessionSplitter.splitByLocalDay(t("2026-10-28T22:00"), t("2026-10-29T02:30"), zone)
        assertEquals(listOf(LocalDate.parse("2026-10-28") to 2 * H, LocalDate.parse("2026-10-29") to 2 * H + H / 2), parts)
        assertEquals(4 * H + H / 2, parts.sumOf { it.second })
    }

    @Test
    fun req_time_03_dst_days_are_23_and_25_hours() {
        val berlin = ZoneId.of("Europe/Berlin")
        assertEquals(23 * H, SessionSplitter.dayLengthMs(LocalDate.parse("2026-03-29"), berlin))
        assertEquals(25 * H, SessionSplitter.dayLengthMs(LocalDate.parse("2026-10-25"), berlin))
        val start = LocalDate.parse("2026-10-25").atStartOfDay(berlin).toInstant().toEpochMilli()
        val parts = SessionSplitter.splitByLocalDay(start, start + 25 * H, berlin)
        assertEquals(1, parts.size)
        assertEquals(25 * H, parts[0].second)
    }

    @Test
    fun ambiguity_proposals_include_last_event_and_usual_start() {
        val stop = t("2026-10-28T15:00")
        val prev = listOf("2026-10-20T09:00", "2026-10-21T09:10", "2026-10-22T08:50").map(::t)
        val props = AmbiguityResolver.proposals(stop, t("2026-10-28T09:12"), prev, zone)
        assertEquals(listOf(ProposalKind.LAST_EVENT, ProposalKind.USUAL_START, ProposalKind.PICK_TIME, ProposalKind.MARK_ONLY), props.map { it.kind })
        assertEquals(t("2026-10-28T09:00"), props[1].startMs)
    }
}
