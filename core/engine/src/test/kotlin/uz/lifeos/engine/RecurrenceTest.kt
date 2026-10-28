package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.recurrence.Frequency
import uz.lifeos.engine.recurrence.MonthDayRule
import uz.lifeos.engine.recurrence.RecurrenceEngine
import uz.lifeos.engine.recurrence.RecurrenceRule
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecurrenceTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun req_cal_04_monthly_31st_in_short_months() {
        val r = RecurrenceRule(d("2025-01-31"), Frequency.MONTHLY)
        assertEquals(
            listOf("2025-01-31", "2025-02-28", "2025-03-31", "2025-04-30").map(::d),
            RecurrenceEngine.all(r).take(4).toList(),
        )
        val exact = r.copy(monthDayRule = MonthDayRule.EXACT)
        assertEquals(listOf("2025-01-31", "2025-03-31", "2025-05-31").map(::d), RecurrenceEngine.all(exact).take(3).toList())
    }

    @Test
    fun t03_leap_year_yearly_rule() {
        val r = RecurrenceRule(d("2024-02-29"), Frequency.YEARLY)
        assertEquals(listOf("2024-02-29", "2025-02-28", "2026-02-28", "2027-02-28", "2028-02-29").map(::d), RecurrenceEngine.all(r).take(5).toList())
    }

    @Test
    fun weekly_by_days_and_interval() {
        val r = RecurrenceRule(d("2026-10-26"), Frequency.WEEKLY, interval = 2, byDays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        assertEquals(listOf("2026-10-26", "2026-10-30", "2026-11-09", "2026-11-13").map(::d), RecurrenceEngine.all(r).take(4).toList())
    }

    @Test
    fun nth_weekday_and_last_weekday() {
        val second = RecurrenceRule(d("2026-01-01"), Frequency.MONTHLY, nthWeekday = 2 to DayOfWeek.MONDAY)
        assertEquals(listOf("2026-01-12", "2026-02-09", "2026-03-09").map(::d), RecurrenceEngine.all(second).take(3).toList())
        val last = RecurrenceRule(d("2026-01-01"), Frequency.MONTHLY, nthWeekday = -1 to DayOfWeek.FRIDAY)
        assertEquals(listOf("2026-01-30", "2026-02-27").map(::d), RecurrenceEngine.all(last).take(2).toList())
    }

    @Test
    fun req_cal_05_exdate_does_not_shift_others_and_count_until() {
        val r = RecurrenceRule(d("2026-01-01"), Frequency.DAILY, count = 5, exdates = setOf(d("2026-01-03")))
        assertEquals(listOf("2026-01-01", "2026-01-02", "2026-01-04", "2026-01-05").map(::d), RecurrenceEngine.all(r).toList())
        val u = RecurrenceRule(d("2026-01-01"), Frequency.DAILY, until = d("2026-01-03"))
        assertEquals(3, RecurrenceEngine.all(u).count())
    }

    @Test
    fun property_next_is_strictly_after_and_monotonic() {
        val rnd = Random(42)
        repeat(200) {
            val start = d("2020-01-01").plusDays(rnd.nextLong(0, 2000))
            val freq = Frequency.entries[rnd.nextInt(Frequency.entries.size)]
            val rule = RecurrenceRule(
                start, freq, interval = rnd.nextInt(1, 4),
                monthDayRule = MonthDayRule.entries[rnd.nextInt(MonthDayRule.entries.size)],
            )
            val list = RecurrenceEngine.all(rule).take(30).toList()
            for (i in 1 until list.size) assertTrue(list[i].isAfter(list[i - 1]), "monoton emas: $rule")
            val after = start.plusDays(rnd.nextLong(0, 400))
            val n = RecurrenceEngine.next(rule, after)
            if (n != null) assertTrue(n.isAfter(after))
        }
    }
}
