package uz.lifeos.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uz.lifeos.app.data.backup.BackupManager
import uz.lifeos.app.data.repo.OverpaymentPolicy
import uz.lifeos.app.data.repo.SalaryResult
import uz.lifeos.app.data.repo.StopResult
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.TxType
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtStatus
import uz.lifeos.engine.salary.PayDayRule
import uz.lifeos.engine.salary.PeriodStatus
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class DomainFlowsTest {
    private val env = TestEnv("2026-10-10T09:00")

    @After fun tearDown() = env.close()

    @Test
    fun req_debt_overpayment_policy() = runBlocking {
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 1_000_000_00, true, null)
        val id = env.debts.create("Ali", DebtDirection.LENT, 100_00, "UZS", a, env.clock.today(), null, "")
        assertTrue(runCatching { env.debts.repay(id, 150_00, a, env.clock.today(), OverpaymentPolicy.REJECT) }.exceptionOrNull() is AppError.Conflict)
        env.debts.repay(id, 150_00, a, env.clock.today(), OverpaymentPolicy.CREATE_REVERSE_DEBT)
        val all = env.debts.observeSummaries().first()
        assertEquals(DebtStatus.SETTLED, all.first { it.id == id }.status)
        val reverse = all.first { it.id != id }
        assertEquals(DebtDirection.BORROWED, reverse.direction)
        assertEquals(50_00L, reverse.outstandingMinor)
        // shaxs sof balansi: 0 − 50 = −50 (men qarzdorman)
        assertEquals(-50_00L, env.debts.personBalances(all).single().netMinor)
    }

    @Test
    fun req_sal_04_full_confirmation_is_idempotent() = runBlocking {
        env.seed()
        val acc = env.ledger.createAccount("Karta", AccountType.CARD, "UZS", 0, true, null)
        env.salary.setup("Ish", "UZS", 5_000_000_00, 10, PayDayRule.CLAMP_TO_MONTH_END, LocalDate.parse("2026-09-01"), acc)
        env.salary.ensurePeriods()
        env.salary.ensurePeriods()
        val periods = env.salary.observePeriodViews().first()
        assertEquals(listOf("2026-11", "2026-10", "2026-09"), periods.map { it.period.periodKey })
        val oct = periods.first { it.period.periodKey == "2026-10" }
        assertEquals(PeriodStatus.DUE, oct.summary.status)
        assertTrue(env.salary.confirmFull(oct.period.id, acc) is SalaryResult.Recorded)
        assertTrue(env.salary.confirmFull(oct.period.id, acc) is SalaryResult.AlreadyRecorded)
        assertEquals(5_000_000_00L, env.ledger.balanceOf(acc))
        val d = env.clock.today()
        assertEquals(5_000_000_00L, env.ledger.observeIncome(d, d).first().single().total)
    }

    @Test
    fun t04_contract_change_does_not_touch_existing_periods() = runBlocking {
        val acc = env.ledger.createAccount("K", AccountType.CARD, "UZS", 0, true, null)
        val emp = env.salary.setup("Ish", "UZS", 1_000_00, 10, PayDayRule.CLAMP_TO_MONTH_END, LocalDate.parse("2026-09-01"), acc)
        env.salary.addContract(emp, 2_000_00, 10, PayDayRule.CLAMP_TO_MONTH_END, LocalDate.parse("2026-10-15"))
        val byKey = env.salary.observePeriodViews().first().associate { it.period.periodKey to it.period.expectedMinor }
        assertEquals(1_000_00L, byKey["2026-09"])
        assertEquals(1_000_00L, byKey["2026-10"])
        assertEquals(1_000_00L, byKey["2026-11"]) // snapshot: davr avval yaratilgan
    }

    @Test
    fun req_time_switch_stop_ambiguous_and_undo() = runBlocking {
        env.seed()
        val work = env.time.activityByKey("work")!!.id
        val rest = env.time.activityByKey("rest")!!.id
        env.time.start(work, "UI")
        env.clock.advanceMinutes(240)
        env.time.start(rest, "UI") // SWITCH
        env.clock.advanceMinutes(60)
        val r = env.time.stop(null, "UI")
        assertTrue(r is StopResult.Stopped)
        assertNull(env.time.running())
        val totals = env.time.dayTotals(env.clock.today())
        assertEquals(240 * 60_000L, totals.byActivity[work])
        assertEquals(60 * 60_000L, totals.byActivity[rest])
        // IDLE paytida STOP — noaniq, hech narsa yozilmaydi
        val before = env.db.time().eventCount()
        assertTrue(env.time.stop(work, "UI") is StopResult.Ambiguous)
        assertEquals(before, env.db.time().eventCount())
        // undo: oxirgi STOP bekor — dam yana ishlayapti
        assertTrue(env.time.undoLast())
        assertEquals(rest, env.time.running()?.activityId)
    }

    @Test
    fun req_time_05_live_projection_equals_full_rebuild() = runBlocking {
        env.seed()
        val acts = listOf("work", "rest", "transit").map { env.time.activityByKey(it)!!.id }
        repeat(30) { i ->
            env.time.start(acts[i % 3], "UI")
            env.clock.advanceMinutes(17L + i)
            if (i % 4 == 0) { env.time.pauseOrResume("UI"); env.clock.advanceMinutes(5); env.time.pauseOrResume("UI") }
            if (i % 5 == 0) { env.time.stop(null, "UI"); env.clock.advanceMinutes(3) }
        }
        val live = env.db.time().sessionsBetween(0, Long.MAX_VALUE).map { listOf(it.activityId, it.startMs, it.endMs, it.pausedMs) }
        env.time.rebuild()
        val rebuilt = env.db.time().sessionsBetween(0, Long.MAX_VALUE).map { listOf(it.activityId, it.startMs, it.endMs, it.pausedMs) }
        assertEquals(rebuilt, live)
    }

    @Test
    fun req_bak_01_backup_round_trip_restores_identical_data() = runBlocking {
        env.seed()
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 123_456_00, true, null)
        env.ledger.record(TxType.EXPENSE, a, 1_000_00, env.ledger.categoryByKey("food")?.id, note = "non")
        env.debts.create("Ali", DebtDirection.LENT, 50_00, "UZS", a, env.clock.today(), null, "")
        env.plan.addTask("Sinov", env.clock.today(), null)
        val mgr = BackupManager(env.context, env.db)
        val bytes = mgr.createBackupBytes()
        val balanceBefore = env.ledger.balanceOf(a)

        val target = TestEnv()
        try {
            val m2 = BackupManager(target.context, target.db)
            val v = m2.validate(bytes, null)
            m2.restoreReplace(v)
            assertEquals(balanceBefore, target.ledger.balanceOf(a))
            assertEquals(env.db.ledger().txCount(), target.db.ledger().txCount())
            assertEquals(1, target.debts.observeSummaries().first().size)
            // buzilgan fayl — hech narsa o'zgarmaydi (REQ-BAK-02)
            val broken = bytes.copyOf(bytes.size / 2)
            assertTrue(runCatching { m2.validate(broken, null) }.isFailure)
            assertEquals(balanceBefore, target.ledger.balanceOf(a))
        } finally {
            target.close()
        }
    }
}
