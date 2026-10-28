package uz.lifeos.engine.debt

import java.time.LocalDate

enum class DebtDirection { LENT, BORROWED }

enum class DebtEventType { CREATE, REPAYMENT, INCREASE, WRITE_OFF, FORGIVE, INTEREST_ACCRUAL, ADJUST }

data class DebtEventValue(val type: DebtEventType, val amountMinor: Long)

enum class DebtStatus { OPEN, PARTIAL, SETTLED, OVERDUE, WRITTEN_OFF }

/**
 * Qarz qoldig'i hodisalardan hisoblanadi:
 * `outstanding = principal + increases + interest + adjust − repayments − write-offs − forgive`.
 * @see REQ-DEBT-01 @see REQ-DEBT-04 @see REQ-DEBT-05
 */
object DebtMath {

    fun outstanding(principalMinor: Long, events: List<DebtEventValue>): Long {
        var v = principalMinor
        for (e in events) {
            v = when (e.type) {
                DebtEventType.CREATE -> v
                DebtEventType.INCREASE, DebtEventType.INTEREST_ACCRUAL -> Math.addExact(v, e.amountMinor)
                DebtEventType.ADJUST -> Math.addExact(v, e.amountMinor)
                DebtEventType.REPAYMENT, DebtEventType.WRITE_OFF, DebtEventType.FORGIVE -> Math.subtractExact(v, e.amountMinor)
            }
        }
        return v
    }

    fun repaid(events: List<DebtEventValue>): Long =
        events.filter { it.type == DebtEventType.REPAYMENT }.sumOf { it.amountMinor }

    fun status(principalMinor: Long, events: List<DebtEventValue>, due: LocalDate?, today: LocalDate): DebtStatus {
        val out = outstanding(principalMinor, events)
        val writtenOff = events.any { it.type == DebtEventType.WRITE_OFF || it.type == DebtEventType.FORGIVE }
        return when {
            out <= 0L && writtenOff && repaid(events) < principalMinor -> DebtStatus.WRITTEN_OFF
            out <= 0L -> DebtStatus.SETTLED
            due != null && due.isBefore(today) -> DebtStatus.OVERDUE
            repaid(events) > 0 -> DebtStatus.PARTIAL
            else -> DebtStatus.OPEN
        }
    }

    sealed interface RepaymentCheck {
        object Ok : RepaymentCheck
        data class Overpayment(val excessMinor: Long) : RepaymentCheck
        object NonPositive : RepaymentCheck
    }

    /** Ortiqcha to'lov siyosati: oshig'i alohida qaytariladi (UI tanlov taklif qiladi). */
    fun checkRepayment(outstandingMinor: Long, amountMinor: Long): RepaymentCheck = when {
        amountMinor <= 0 -> RepaymentCheck.NonPositive
        amountMinor > outstandingMinor -> RepaymentCheck.Overpayment(amountMinor - outstandingMinor)
        else -> RepaymentCheck.Ok
    }

    /** Shaxs bo'yicha sof balans: musbat — menga qarzdor. */
    fun netForPerson(debts: List<Pair<DebtDirection, Long>>): Long =
        debts.fold(0L) { acc, (dir, out) -> if (dir == DebtDirection.LENT) acc + out else acc - out }
}
