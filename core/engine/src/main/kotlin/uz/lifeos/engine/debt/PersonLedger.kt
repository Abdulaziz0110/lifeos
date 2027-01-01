package uz.lifeos.engine.debt

import java.time.LocalDate

/** Bitta qarz (berilgan yoki olingan) shaxs daftarida. Ochilishi bekor qilingan bo'lsa [openedMinor] = 0. */
data class DebtLine(
    val id: Long,
    val direction: DebtDirection,
    val openedMinor: Long,
    val outstandingMinor: Long,
    val date: LocalDate,
    val due: LocalDate?,
)

/** To'lovning bitta qarzga tushgan ulushi. */
data class Share(val debtId: Long, val amountMinor: Long)

data class Allocation(val shares: List<Share>, val excessMinor: Long)

/**
 * Odam bo'yicha bitta aniq son (Debitum uslubi): hamma yozuvlar yig'indisi.
 * Musbat - u menga qarzdor (haqqim), manfiy - men unga qarzdorman (qarzim).
 */
object PersonLedger {

    fun net(lines: List<DebtLine>): Long = lines.fold(0L) { acc, l ->
        if (l.direction == DebtDirection.LENT) Math.addExact(acc, l.outstandingMinor) else Math.subtractExact(acc, l.outstandingMinor)
    }

    /**
     * Eng yaqin muddat. Qoldiq eng yangi qarzlarda deb olinadi (eskisi birinchi yopiladi),
     * shuning uchun yopilgan eski qarzning muddati chiqmaydi.
     */
    fun nextDue(lines: List<DebtLine>): LocalDate? {
        val net = net(lines)
        if (net == 0L) return null
        val dir = if (net > 0) DebtDirection.LENT else DebtDirection.BORROWED
        var left = Math.abs(net)
        var due: LocalDate? = null
        for (l in lines.filter { it.direction == dir && it.openedMinor > 0 }.sortedWith(compareByDescending<DebtLine> { it.date }.thenByDescending { it.id })) {
            if (left <= 0) break
            left -= l.openedMinor
            val d = l.due
            if (d != null && (due == null || d.isBefore(due))) due = d
        }
        return due
    }

    /** To'lovni [direction] qarzlariga eskisidan boshlab bo'ladi; ortig'i [Allocation.excessMinor]. */
    fun allocate(lines: List<DebtLine>, direction: DebtDirection, amountMinor: Long): Allocation {
        require(amountMinor > 0) { "amount" }
        var left = amountMinor
        val shares = ArrayList<Share>()
        for (l in lines.filter { it.direction == direction && it.outstandingMinor > 0 }.sortedWith(compareBy<DebtLine> { it.date }.thenBy { it.id })) {
            if (left <= 0) break
            val take = minOf(left, l.outstandingMinor)
            shares.add(Share(l.id, take))
            left -= take
        }
        return Allocation(shares, left)
    }

    /** Hodisaning shaxs qoldig'iga ta'siri (ishorali). */
    fun signed(direction: DebtDirection, type: DebtEventType, amountMinor: Long): Long {
        val own = when (type) {
            DebtEventType.CREATE, DebtEventType.INCREASE, DebtEventType.INTEREST_ACCRUAL, DebtEventType.ADJUST -> amountMinor
            DebtEventType.REPAYMENT, DebtEventType.WRITE_OFF, DebtEventType.FORGIVE -> -amountMinor
        }
        return if (direction == DebtDirection.LENT) own else -own
    }
}
