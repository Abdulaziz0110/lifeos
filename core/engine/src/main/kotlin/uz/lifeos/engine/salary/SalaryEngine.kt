package uz.lifeos.engine.salary

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Maosh kuni oyda bo'lmasa yoki dam olish kuniga tushsa. @see REQ-SAL-01 */
enum class PayDayRule { CLAMP_TO_MONTH_END, PREV_BUSINESS_DAY }

data class Contract(
    val id: Long,
    val baseMinor: Long,
    val effectiveFrom: LocalDate,
    val payDay: Int,
    val rule: PayDayRule = PayDayRule.CLAMP_TO_MONTH_END,
)

data class PlannedPeriod(
    val periodKey: String,
    val contractId: Long,
    val expectedMinor: Long,
    val dueDate: LocalDate,
)

enum class PaymentKind { REGULAR, ADVANCE, PARTIAL, BONUS, CORRECTION }

data class Payment(val kind: PaymentKind, val amountMinor: Long, val voided: Boolean = false)

enum class PeriodStatus { SCHEDULED, DUE, PARTIAL, RECEIVED, OVERDUE, SKIPPED }

data class PeriodSummary(
    val status: PeriodStatus,
    val expectedMinor: Long,
    val receivedMinor: Long,
    val bonusMinor: Long,
    val outstandingMinor: Long,
)

/**
 * Maosh davrlari va holatlar mashinasi.
 * - Shartnoma o'zgarishi = yangi shartnoma `effectiveFrom` bilan; davrga qo'llanadigan shartnoma —
 *   davr oyining 1-kuni `effectiveFrom` dan kech yoki teng bo'lgan eng so'nggisi
 *   (oy o'rtasidagi o'zgarish keyingi davrdan kuchga kiradi).
 * - `expectedMinor` davr yaratilganda snapshot qilinadi (ilova qatlami saqlaydi).
 * @see REQ-SAL-01..07
 */
object SalaryEngine {

    val DEFAULT_WEEKEND: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    fun periodKey(ym: YearMonth): String = String.format(java.util.Locale.ROOT, "%04d-%02d", ym.year, ym.monthValue)

    fun parseKey(key: String): YearMonth = YearMonth.parse(key)

    fun dueDate(ym: YearMonth, payDay: Int, rule: PayDayRule, weekend: Set<DayOfWeek> = DEFAULT_WEEKEND): LocalDate {
        require(payDay in 1..31)
        var d = ym.atDay(minOf(payDay, ym.lengthOfMonth()))
        if (rule == PayDayRule.PREV_BUSINESS_DAY) {
            var guard = 0
            while (d.dayOfWeek in weekend && guard < 7) { d = d.minusDays(1); guard++ }
        }
        return d
    }

    fun contractFor(ym: YearMonth, contracts: List<Contract>): Contract? {
        val first = ym.atDay(1)
        return contracts.filter { !it.effectiveFrom.isAfter(first) }
            .maxWithOrNull(compareBy<Contract> { it.effectiveFrom }.thenBy { it.id })
    }

    /** [from]..[to] (ikkala chegara ham) oylar uchun rejalashtirilgan davrlar. */
    fun plan(contracts: List<Contract>, from: YearMonth, to: YearMonth, weekend: Set<DayOfWeek> = DEFAULT_WEEKEND): List<PlannedPeriod> {
        val out = ArrayList<PlannedPeriod>()
        var ym = from
        var guard = 0
        while (!ym.isAfter(to) && guard < 1200) {
            val c = contractFor(ym, contracts)
            if (c != null) out.add(PlannedPeriod(periodKey(ym), c.id, c.baseMinor, dueDate(ym, c.payDay, c.rule, weekend)))
            ym = ym.plusMonths(1); guard++
        }
        return out
    }

    /** Birinchi davr: eng eski shartnoma oyi (agar 1-kun bo'lmasa ham — o'sha oy). */
    fun firstPeriod(contracts: List<Contract>): YearMonth? =
        contracts.minOfOrNull { it.effectiveFrom }?.let { YearMonth.from(it) }

    /** Keyingi 12 davr prognozi. @see F04 */
    fun forecast(contracts: List<Contract>, today: LocalDate, months: Int = 12): List<PlannedPeriod> {
        val start = YearMonth.from(today)
        return plan(contracts, start, start.plusMonths((months - 1).toLong()))
    }

    fun summarize(
        expectedMinor: Long,
        payments: List<Payment>,
        dueDate: LocalDate,
        today: LocalDate,
        graceDays: Int = 2,
        skipped: Boolean = false,
    ): PeriodSummary {
        val active = payments.filter { !it.voided }
        val received = active.filter { it.kind != PaymentKind.BONUS }.sumOf { it.amountMinor }
        val bonus = active.filter { it.kind == PaymentKind.BONUS }.sumOf { it.amountMinor }
        val outstanding = (expectedMinor - received).coerceAtLeast(0L)
        val status = when {
            skipped -> PeriodStatus.SKIPPED
            expectedMinor > 0 && received >= expectedMinor -> PeriodStatus.RECEIVED
            today.isAfter(dueDate.plusDays(graceDays.toLong())) -> PeriodStatus.OVERDUE
            received > 0 -> PeriodStatus.PARTIAL
            !today.isBefore(dueDate) -> PeriodStatus.DUE
            else -> PeriodStatus.SCHEDULED
        }
        return PeriodSummary(status, expectedMinor, received, bonus, outstanding)
    }

    /** "To'liq keldi" tugmasi uchun barqaror kalit — ikki marta bosish bitta yozuv. @see REQ-SAL-04 */
    fun fullPaymentKey(employerId: Long, periodKey: String) = "salary:$employerId:$periodKey:FULL"
}

/** Yo'lkira (allowance) qoidalari. @see F05 */
enum class AllowanceMode { EVERY_WORKDAY, WEEKDAYS, MANUAL, WORK_SESSION }

object AllowanceEngine {
    /**
     * Kun yo'lkiraga loyiqmi?
     * @return true/false; MANUAL rejimda null (foydalanuvchi tasdiqlaydi)
     */
    fun eligible(
        date: LocalDate,
        mode: AllowanceMode,
        weekdayMask: Int,
        workMinutes: Long,
        minMinutes: Int,
        weekend: Set<DayOfWeek> = SalaryEngine.DEFAULT_WEEKEND,
        holidays: Set<LocalDate> = emptySet(),
    ): Boolean? = when (mode) {
        AllowanceMode.EVERY_WORKDAY -> date.dayOfWeek !in weekend && date !in holidays
        AllowanceMode.WEEKDAYS -> isInMask(date.dayOfWeek, weekdayMask) && date !in holidays
        AllowanceMode.MANUAL -> null
        AllowanceMode.WORK_SESSION -> workMinutes >= minMinutes
    }

    /** Bit 0 = dushanba ... bit 6 = yakshanba. */
    fun isInMask(dow: DayOfWeek, mask: Int): Boolean = (mask shr (dow.value - 1)) and 1 == 1

    fun maskOf(days: Collection<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }

    fun accrualKey(ruleId: Long, date: LocalDate) = "allowance:$ruleId:$date"
}
