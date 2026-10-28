package uz.lifeos.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/*
 * Domain qatlami: android.* import qilinmaydi (ArchitectureRulesTest tekshiradi).
 */

/** Tranzaksiya turlari va hisobotga ta'siri (10.2). */
enum class TxType {
    INCOME, EXPENSE, TRANSFER, REFUND, ADJUSTMENT, OPENING, SALARY_RECEIPT,
    DEBT_LEND, DEBT_BORROW, DEBT_REPAY_IN, DEBT_REPAY_OUT, REVERSAL;

    companion object {
        /** Oylik "daromad" hisobotiga kiradiganlar. DEBT_* va TRANSFER hech qachon kirmaydi (REQ-FIN-03). */
        val INCOME_TYPES = listOf(INCOME.name, SALARY_RECEIPT.name)

        /** Xarajat net: EXPENSE (manfiy) + REFUND (musbat). @see REQ-FIN-04 */
        val EXPENSE_TYPES = listOf(EXPENSE.name, REFUND.name)

        fun of(name: String): TxType = entries.firstOrNull { it.name == name } ?: EXPENSE
    }
}

enum class TxStatus { POSTED, VOIDED }

enum class AccountType { CASH, CARD, BANK, SAVINGS, OTHER }

enum class CategoryKind { INCOME, EXPENSE }

enum class ActivityType { WORK, REST, TRANSIT, OTHER }

data class Account(
    val id: Long,
    val name: String,
    val type: AccountType,
    val currency: String,
    val liquid: Boolean,
    val archived: Boolean,
    val last4: String?,
    val balanceMinor: Long,
)

data class Category(val id: Long, val name: String, val kind: CategoryKind, val systemKey: String?, val colorHex: String)

data class Activity(
    val id: Long,
    val name: String,
    val type: ActivityType,
    val colorHex: String,
    val maxExpectedMinutes: Int,
    val favorite: Boolean,
)

/** Domain xatolari (18.5). */
sealed class AppError(message: String) : Exception(message) {
    class Validation(val code: String) : AppError(code)
    class NotFound(val what: String) : AppError(what)
    class Conflict(val code: String) : AppError(code)
    class Storage(cause: String) : AppError(cause)
}

/** Sinovda almashtiriladigan soat. */
interface Clock {
    fun nowMs(): Long
    fun zone(): ZoneId
    fun today(): LocalDate = Instant.ofEpochMilli(nowMs()).atZone(zone()).toLocalDate()

    object System : Clock {
        override fun nowMs(): Long = java.lang.System.currentTimeMillis()
        override fun zone(): ZoneId = ZoneId.systemDefault()
    }
}

object Ids {
    fun uuid(): String = UUID.randomUUID().toString()
}

object Dates {
    fun localDate(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun startOfDayMs(d: LocalDate, zone: ZoneId): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun monthRange(d: LocalDate): Pair<String, String> {
        val first = d.withDayOfMonth(1)
        return first.toString() to first.plusMonths(1).minusDays(1).toString()
    }
}
