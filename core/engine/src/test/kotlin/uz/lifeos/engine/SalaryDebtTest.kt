package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtEventType
import uz.lifeos.engine.debt.DebtEventValue
import uz.lifeos.engine.debt.DebtMath
import uz.lifeos.engine.debt.DebtStatus
import uz.lifeos.engine.salary.AllowanceEngine
import uz.lifeos.engine.salary.AllowanceMode
import uz.lifeos.engine.salary.Contract
import uz.lifeos.engine.salary.PayDayRule
import uz.lifeos.engine.salary.Payment
import uz.lifeos.engine.salary.PaymentKind
import uz.lifeos.engine.salary.PeriodStatus
import uz.lifeos.engine.salary.SalaryEngine
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class SalaryDebtTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun req_sal_01_pay_day_31_in_february_and_business_day() {
        assertEquals(d("2025-02-28"), SalaryEngine.dueDate(YearMonth.of(2025, 2), 31, PayDayRule.CLAMP_TO_MONTH_END))
        assertEquals(d("2024-02-29"), SalaryEngine.dueDate(YearMonth.of(2024, 2), 31, PayDayRule.CLAMP_TO_MONTH_END))
        // 2026-11-15 — yakshanba → juma 13
        assertEquals(d("2026-11-13"), SalaryEngine.dueDate(YearMonth.of(2026, 11), 15, PayDayRule.PREV_BUSINESS_DAY))
    }

    @Test
    fun t04_contract_change_applies_from_next_period_and_old_periods_unchanged() {
        val c1 = Contract(1, 500_000_000, d("2026-01-01"), 10)
        val c2 = Contract(2, 600_000_000, d("2026-05-15"), 10)
        val plan = SalaryEngine.plan(listOf(c1, c2), YearMonth.of(2026, 1), YearMonth.of(2026, 7))
        assertEquals(listOf(500_000_000L, 500_000_000, 500_000_000, 500_000_000, 500_000_000, 600_000_000, 600_000_000), plan.map { it.expectedMinor })
        assertEquals("2026-06", plan[5].periodKey)
        val c3 = Contract(3, 700_000_000, d("2026-07-01"), 10)
        assertEquals(700_000_000, SalaryEngine.plan(listOf(c1, c2, c3), YearMonth.of(2026, 7), YearMonth.of(2026, 7)).single().expectedMinor)
    }

    @Test
    fun t02_year_boundary_period_keys() {
        val c = Contract(1, 100, d("2025-11-01"), 5)
        assertEquals(listOf("2025-11", "2025-12", "2026-01", "2026-02"), SalaryEngine.plan(listOf(c), YearMonth.of(2025, 11), YearMonth.of(2026, 2)).map { it.periodKey })
    }

    @Test
    fun t05_partial_advance_and_remaining() {
        val due = d("2026-10-10")
        val exp = 5_000_000L
        val s0 = SalaryEngine.summarize(exp, emptyList(), due, d("2026-10-05"))
        assertEquals(PeriodStatus.SCHEDULED, s0.status)
        val adv = listOf(Payment(PaymentKind.ADVANCE, 2_000_000))
        assertEquals(PeriodStatus.PARTIAL, SalaryEngine.summarize(exp, adv, due, d("2026-10-05")).status)
        assertEquals(PeriodStatus.DUE, SalaryEngine.summarize(exp, emptyList(), due, d("2026-10-11")).status)
        assertEquals(PeriodStatus.OVERDUE, SalaryEngine.summarize(exp, adv, due, d("2026-10-13")).status)
        val full = adv + Payment(PaymentKind.PARTIAL, 1_000_000) + Payment(PaymentKind.REGULAR, 2_000_000) + Payment(PaymentKind.BONUS, 500_000)
        val s = SalaryEngine.summarize(exp, full, due, d("2026-10-20"))
        assertEquals(PeriodStatus.RECEIVED, s.status)
        assertEquals(5_000_000, s.receivedMinor)
        assertEquals(500_000, s.bonusMinor)
        assertEquals(0, s.outstandingMinor)
        // void qilingan to'lov hisoblanmaydi
        val voided = full.map { if (it.kind == PaymentKind.REGULAR) it.copy(voided = true) else it }
        assertEquals(2_000_000, SalaryEngine.summarize(exp, voided, due, d("2026-10-20")).outstandingMinor)
        assertEquals(PeriodStatus.SKIPPED, SalaryEngine.summarize(exp, emptyList(), due, d("2026-10-20"), skipped = true).status)
    }

    @Test
    fun allowance_eligibility() {
        val mon = d("2026-10-26"); val sat = d("2026-10-31")
        assertEquals(true, AllowanceEngine.eligible(mon, AllowanceMode.EVERY_WORKDAY, 0, 0, 0))
        assertEquals(false, AllowanceEngine.eligible(sat, AllowanceMode.EVERY_WORKDAY, 0, 0, 0))
        assertEquals(false, AllowanceEngine.eligible(mon, AllowanceMode.EVERY_WORKDAY, 0, 0, 0, holidays = setOf(mon)))
        val mask = AllowanceEngine.maskOf(listOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY))
        assertEquals(true, AllowanceEngine.eligible(sat, AllowanceMode.WEEKDAYS, mask, 0, 0))
        assertEquals(false, AllowanceEngine.eligible(d("2026-10-27"), AllowanceMode.WEEKDAYS, mask, 0, 0))
        assertNull(AllowanceEngine.eligible(mon, AllowanceMode.MANUAL, 0, 0, 0))
        assertEquals(true, AllowanceEngine.eligible(mon, AllowanceMode.WORK_SESSION, 0, 240, 120))
        assertEquals(false, AllowanceEngine.eligible(mon, AllowanceMode.WORK_SESSION, 0, 60, 120))
    }

    @Test
    fun req_debt_01_partial_repayments_sum_exactly() {
        val ev = listOf(
            DebtEventValue(DebtEventType.CREATE, 300_000_00),
            DebtEventValue(DebtEventType.REPAYMENT, 100_000_00),
            DebtEventValue(DebtEventType.REPAYMENT, 50_000_00),
            DebtEventValue(DebtEventType.INCREASE, 20_000_00),
        )
        assertEquals(170_000_00, DebtMath.outstanding(300_000_00, ev))
        assertEquals(DebtStatus.PARTIAL, DebtMath.status(300_000_00, ev, d("2026-12-01"), d("2026-10-28")))
        assertEquals(DebtStatus.OVERDUE, DebtMath.status(300_000_00, ev, d("2026-10-01"), d("2026-10-28")))
        val settled = ev + DebtEventValue(DebtEventType.REPAYMENT, 170_000_00)
        assertEquals(DebtStatus.SETTLED, DebtMath.status(300_000_00, settled, d("2026-10-01"), d("2026-10-28")))
        val forgiven = ev + DebtEventValue(DebtEventType.FORGIVE, 170_000_00)
        assertEquals(DebtStatus.WRITTEN_OFF, DebtMath.status(300_000_00, forgiven, null, d("2026-10-28")))
    }

    @Test
    fun req_debt_05_overpayment_detected_and_net_balance() {
        assertIs<DebtMath.RepaymentCheck.Overpayment>(DebtMath.checkRepayment(100, 150))
        assertEquals(50, (DebtMath.checkRepayment(100, 150) as DebtMath.RepaymentCheck.Overpayment).excessMinor)
        assertIs<DebtMath.RepaymentCheck.NonPositive>(DebtMath.checkRepayment(100, 0))
        assertEquals(-200, DebtMath.netForPerson(listOf(DebtDirection.LENT to 300L, DebtDirection.BORROWED to 500L)))
    }
}
