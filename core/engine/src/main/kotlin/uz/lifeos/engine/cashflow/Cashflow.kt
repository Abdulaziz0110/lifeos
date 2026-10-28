package uz.lifeos.engine.cashflow

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Kelajakdagi ma'lum pul harakati (musbat — kirim, manfiy — chiqim). */
data class FutureFlow(val date: LocalDate, val amountMinor: Long)

data class SafeToSpend(
    /** Bugun xavfsiz sarflash mumkin bo'lgan summa (manfiy bo'lmaydi). */
    val perDayMinor: Long,
    /** Kamomad (0 dan katta bo'lsa — reja manfiy). */
    val deficitMinor: Long,
    val daysUntilIncome: Long,
    val obligationsMinor: Long,
    /** Keyingi daromad sanasi noma'lum bo'lsa true (30 kunlik ufq). */
    val horizonAssumed: Boolean,
)

data class RunwayPoint(val date: LocalDate, val balanceMinor: Long)

/**
 * Safe-to-Spend va Runway hisoblovchisi.
 * `SafeToSpend = (likvid − majburiyatlar(keyingi daromadgacha) − zaxira) / max(1, kunlar)`.
 * @see N01 @see N02
 */
object CashflowEngine {

    fun safeToSpend(
        liquidMinor: Long,
        today: LocalDate,
        nextIncomeDate: LocalDate?,
        obligations: List<FutureFlow>,
        reserveMinor: Long = 0L,
        horizonDays: Long = 30,
    ): SafeToSpend {
        val horizonAssumed = nextIncomeDate == null || !nextIncomeDate.isAfter(today)
        val end = if (horizonAssumed) today.plusDays(horizonDays) else nextIncomeDate!!
        val days = ChronoUnit.DAYS.between(today, end).coerceAtLeast(1)
        val due = obligations.filter { !it.date.isBefore(today) && it.date.isBefore(end) && it.amountMinor < 0 }
            .sumOf { -it.amountMinor }
        val free = liquidMinor - due - reserveMinor
        return if (free <= 0) SafeToSpend(0L, -free, days, due, horizonAssumed)
        else SafeToSpend(free / days, 0L, days, due, horizonAssumed)
    }

    /**
     * Kunlik prognoz balans: rejalashtirilgan oqimlar + o'rtacha kunlik o'zgaruvchan xarajat.
     * @param avgDailySpendMinor musbat son (masalan 30 kunlik median)
     */
    fun runway(
        startBalanceMinor: Long,
        today: LocalDate,
        days: Int,
        flows: List<FutureFlow>,
        avgDailySpendMinor: Long,
    ): List<RunwayPoint> {
        val byDate = flows.groupBy { it.date }.mapValues { (_, v) -> v.sumOf { it.amountMinor } }
        val out = ArrayList<RunwayPoint>(days + 1)
        var bal = startBalanceMinor
        out.add(RunwayPoint(today, bal))
        for (i in 1..days) {
            val d = today.plusDays(i.toLong())
            bal = bal - avgDailySpendMinor + (byDate[d] ?: 0L)
            out.add(RunwayPoint(d, bal))
        }
        return out
    }

    /** Pul birinchi marta manfiyga tushadigan sana (yo'q bo'lsa null). */
    fun firstNegative(points: List<RunwayPoint>): LocalDate? = points.firstOrNull { it.balanceMinor < 0 }?.date
}
