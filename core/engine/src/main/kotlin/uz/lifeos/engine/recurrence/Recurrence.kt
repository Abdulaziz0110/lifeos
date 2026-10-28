package uz.lifeos.engine.recurrence

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }

/** Oyda kerakli kun bo'lmasa (masalan 31) nima qilish. @see REQ-CAL-04 */
enum class MonthDayRule { EXACT, LAST_DAY_IF_MISSING, NEXT_MONTH_FIRST }

/**
 * RRULE'ning soddalashtirilgan qismi.
 * - WEEKLY: [byDays] (bo'sh bo'lsa — [start] haftasining kuni)
 * - MONTHLY: [byMonthDay] yoki [nthWeekday] (masalan 2-dushanba; n = -1 — oxirgi)
 * - YEARLY: [start] oy/kuni; 29-fevral [monthDayRule] bo'yicha
 */
data class RecurrenceRule(
    val start: LocalDate,
    val frequency: Frequency,
    val interval: Int = 1,
    val byDays: Set<DayOfWeek> = emptySet(),
    val byMonthDay: Int? = null,
    val nthWeekday: Pair<Int, DayOfWeek>? = null,
    val monthDayRule: MonthDayRule = MonthDayRule.LAST_DAY_IF_MISSING,
    val until: LocalDate? = null,
    val count: Int? = null,
    val exdates: Set<LocalDate> = emptySet(),
) {
    init {
        require(interval >= 1) { "interval ≥ 1" }
        require(byMonthDay == null || byMonthDay in 1..31) { "byMonthDay 1..31" }
    }
}

/**
 * Takrorlanish dvigateli: lazy ketma-ketlik, monoton, [RecurrenceRule.count] exdate'lardan oldin hisoblanadi.
 * @see REQ-CAL-04 @see REQ-CAL-05
 */
object RecurrenceEngine {

    /** Barcha uchrashuvlar (cheksiz bo'lishi mumkin — `take`/`takeWhile` ishlating). */
    fun all(rule: RecurrenceRule): Sequence<LocalDate> = sequence {
        var produced = 0
        var periodIndex = 0L
        val hardLimit = 100_000L
        while (periodIndex < hardLimit) {
            val candidates = candidatesForPeriod(rule, periodIndex).filter { !it.isBefore(rule.start) }.sorted()
            for (d in candidates) {
                if (rule.until != null && d.isAfter(rule.until)) return@sequence
                if (rule.count != null && produced >= rule.count) return@sequence
                produced++
                if (d !in rule.exdates) yield(d)
            }
            periodIndex++
        }
    }

    fun occurrences(rule: RecurrenceRule, from: LocalDate, toInclusive: LocalDate): List<LocalDate> =
        all(rule).dropWhile { it.isBefore(from) }.takeWhile { !it.isAfter(toInclusive) }.toList()

    /** [after] dan qat'iy keyingi birinchi uchrashuv. */
    fun next(rule: RecurrenceRule, after: LocalDate): LocalDate? =
        all(rule).firstOrNull { it.isAfter(after) }

    private fun candidatesForPeriod(rule: RecurrenceRule, k: Long): List<LocalDate> {
        val step = k * rule.interval
        return when (rule.frequency) {
            Frequency.DAILY -> listOf(rule.start.plusDays(step))
            Frequency.WEEKLY -> {
                val weekStart = rule.start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(step)
                val days = rule.byDays.ifEmpty { setOf(rule.start.dayOfWeek) }
                days.map { weekStart.plusDays((it.value - 1).toLong()) }
            }
            Frequency.MONTHLY -> {
                val ym = YearMonth.from(rule.start).plusMonths(step)
                listOfNotNull(monthlyDate(rule, ym))
            }
            Frequency.YEARLY -> {
                val ym = YearMonth.of(rule.start.year, rule.start.month).plusYears(step)
                listOfNotNull(applyDay(ym, rule.start.dayOfMonth, rule.monthDayRule))
            }
        }
    }

    private fun monthlyDate(rule: RecurrenceRule, ym: YearMonth): LocalDate? {
        val nth = rule.nthWeekday
        if (nth != null) {
            val (n, dow) = nth
            return if (n == -1) {
                ym.atEndOfMonth().with(TemporalAdjusters.lastInMonth(dow))
            } else {
                val first = ym.atDay(1).with(TemporalAdjusters.firstInMonth(dow))
                val d = first.plusWeeks((n - 1).toLong())
                if (d.month == ym.month) d else null
            }
        }
        val day = rule.byMonthDay ?: rule.start.dayOfMonth
        return applyDay(ym, day, rule.monthDayRule)
    }

    /** Oyning [day]-kuni; mavjud bo'lmasa qoida bo'yicha. */
    fun applyDay(ym: YearMonth, day: Int, rule: MonthDayRule): LocalDate? =
        if (day <= ym.lengthOfMonth()) ym.atDay(day) else when (rule) {
            MonthDayRule.EXACT -> null
            MonthDayRule.LAST_DAY_IF_MISSING -> ym.atEndOfMonth()
            MonthDayRule.NEXT_MONTH_FIRST -> ym.plusMonths(1).atDay(1)
        }

    fun daysBetween(a: LocalDate, b: LocalDate): Long = ChronoUnit.DAYS.between(a, b)
}
