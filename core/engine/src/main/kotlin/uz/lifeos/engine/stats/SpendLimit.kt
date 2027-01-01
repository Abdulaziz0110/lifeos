package uz.lifeos.engine.stats

import java.time.LocalDate
import java.time.YearMonth

/** Oylik sarf chegarasi: qancha qoldi va kuniga qancha sarflasa bo'ladi. */
data class LimitState(val limitMinor: Long, val spentMinor: Long, val leftMinor: Long, val perDayMinor: Long, val daysLeft: Int) {
    val over: Boolean get() = leftMinor < 0
}

object SpendLimit {
    /** Mayda qismi kerak emas: 10 000 dan katta bo'lsa minggacha, aks holda butun birlikkacha pastga yaxlitlanadi. */
    private fun round(minor: Long): Long = if (minor >= 10_000_00) minor / 1000_00 * 1000_00 else if (minor >= 100) minor / 100 * 100 else minor

    /** Bugungi kun ham hisobga kiradi. */
    fun of(limitMinor: Long, spentMinor: Long, today: LocalDate): LimitState {
        val left = limitMinor - spentMinor
        val days = YearMonth.from(today).lengthOfMonth() - today.dayOfMonth + 1
        return LimitState(limitMinor, spentMinor, left, if (left > 0) round(left / days) else 0L, days)
    }
}
