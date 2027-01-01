package uz.lifeos.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.lifeos.engine.debt.DebtDirection.BORROWED
import uz.lifeos.engine.debt.DebtDirection.LENT
import uz.lifeos.engine.debt.DebtEventType
import uz.lifeos.engine.debt.DebtLine
import uz.lifeos.engine.debt.PersonLedger
import uz.lifeos.engine.debt.Share
import uz.lifeos.engine.stats.SpendLimit
import java.time.LocalDate

class PersonLedgerTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun line(id: Long, dir: uz.lifeos.engine.debt.DebtDirection, opened: Long, out: Long, date: String, due: String? = null) =
        DebtLine(id, dir, opened, out, d(date), due?.let(::d))

    @Test fun net_is_sum_of_both_directions() {
        val l = listOf(line(1, LENT, 100, 100, "2026-12-01"), line(2, BORROWED, 30, 30, "2026-12-02"))
        assertEquals(70L, PersonLedger.net(l))
    }

    @Test fun allocation_closes_oldest_first_and_reports_excess() {
        val l = listOf(line(2, LENT, 50, 50, "2026-12-05"), line(1, LENT, 100, 80, "2026-12-01"), line(3, BORROWED, 10, 10, "2026-11-01"))
        assertEquals(listOf(Share(1, 80), Share(2, 20)), PersonLedger.allocate(l, LENT, 100).shares)
        val over = PersonLedger.allocate(l, LENT, 200)
        assertEquals(130L, over.shares.sumOf { it.amountMinor })
        assertEquals(70L, over.excessMinor)
    }

    @Test fun due_ignores_debts_already_covered() {
        // 100 (muddati o'tgan) qaytarilgan, keyin yana 50 olgan
        val l = listOf(line(1, LENT, 100, 0, "2026-11-01", "2026-11-10"), line(2, LENT, 50, 50, "2026-12-20", "2027-01-20"))
        assertEquals(d("2027-01-20"), PersonLedger.nextDue(l))
        assertNull(PersonLedger.nextDue(listOf(line(1, LENT, 100, 50, "2026-11-01", "2026-11-10"), line(2, BORROWED, 50, 50, "2026-12-01"))))
    }

    @Test fun signed_effects() {
        assertEquals(10L, PersonLedger.signed(LENT, DebtEventType.CREATE, 10))
        assertEquals(-10L, PersonLedger.signed(LENT, DebtEventType.REPAYMENT, 10))
        assertEquals(-10L, PersonLedger.signed(BORROWED, DebtEventType.CREATE, 10))
        assertEquals(10L, PersonLedger.signed(BORROWED, DebtEventType.FORGIVE, 10))
    }

    @Test fun limit_per_day_includes_today() {
        val s = SpendLimit.of(3_100, 2_000, d("2027-01-21"))
        assertEquals(11, s.daysLeft)
        assertEquals(100L, s.perDayMinor)
        assertTrue(SpendLimit.of(100, 150, d("2027-01-31")).over)
    }
}
