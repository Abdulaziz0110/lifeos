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
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.TxType
import uz.lifeos.engine.debt.DebtDirection
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class LedgerRepositoryTest {
    private val env = TestEnv()

    @After fun tearDown() = env.close()

    @Test
    fun req_fin_01_balances_equal_sum_of_postings() = runBlocking {
        env.seed()
        val cash = env.ledger.createAccount("Naqd", AccountType.CASH, "UZS", 100_000_00, true, null)
        val card = env.ledger.createAccount("Karta", AccountType.CARD, "UZS", 0, true, "1234")
        val food = env.ledger.categoryByKey("food")?.id
        repeat(50) { env.ledger.record(TxType.EXPENSE, cash, 1_000_00, food) }
        env.ledger.record(TxType.INCOME, card, 500_000_00, null)
        env.ledger.transfer(card, cash, 200_000_00, 200_000_00, 1_500_00, env.clock.today(), "")
        val accounts = env.ledger.observeAccounts().first().associateBy { it.id }
        assertEquals(100_000_00 - 50 * 1_000_00 + 200_000_00, accounts.getValue(cash).balanceMinor)
        assertEquals(500_000_00 - 200_000_00 - 1_500_00, accounts.getValue(card).balanceMinor)
        assertEquals(env.db.ledger().balanceOf(cash), accounts.getValue(cash).balanceMinor)
    }

    @Test
    fun req_fin_02_transfer_is_not_income_or_expense_and_fee_is_expense() = runBlocking {
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 0, true, null)
        val b = env.ledger.createAccount("B", AccountType.CARD, "UZS", 0, true, null)
        env.ledger.record(TxType.INCOME, a, 1_000_00, null)
        env.ledger.transfer(a, b, 500_00, 500_00, 10_00, env.clock.today(), "")
        val d = env.clock.today()
        assertEquals(1_000_00L, env.ledger.observeIncome(d, d).first().single().total)
        assertEquals(10_00L, env.ledger.observeExpense(d, d).first().single().total)
        assertTrue(env.db.ledger().unbalancedTransfers().isEmpty())
    }

    @Test
    fun req_fin_02_cross_currency_transfer_keeps_rate() = runBlocking {
        val usd = env.ledger.createAccount("USD", AccountType.CASH, "USD", 100_00, true, null)
        val uzs = env.ledger.createAccount("UZS", AccountType.CASH, "UZS", 0, true, null)
        val id = env.ledger.transfer(usd, uzs, 100_00, 1_285_000_00, 0, env.clock.today(), "")
        val p = env.ledger.postingsOf(id)
        assertEquals(listOf(-100_00L, 1_285_000_00L), p.map { it.amountMinor })
        assertEquals("12850", java.math.BigDecimal(p.first().rate).stripTrailingZeros().toPlainString())
    }

    @Test
    fun req_fin_03_debts_not_in_monthly_income_or_expense() = runBlocking {
        env.seed()
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 1_000_000_00, true, null)
        env.debts.create("Valijon", DebtDirection.LENT, 300_000_00, "UZS", a, env.clock.today(), null, "")
        val p = env.debts.observePersons().first().single()
        env.debts.settle(p.personId, DebtDirection.LENT, 100_000_00, "UZS", a, env.clock.today(), "")
        val d = env.clock.today()
        assertTrue(env.ledger.observeIncome(d, d).first().isEmpty())
        assertTrue(env.ledger.observeExpense(d, d).first().isEmpty())
        assertEquals(1_000_000_00L - 300_000_00 + 100_000_00, env.ledger.balanceOf(a))
    }

    @Test
    fun req_fin_04_refund_reduces_expense() = runBlocking {
        env.seed()
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 0, true, null)
        val food = env.ledger.categoryByKey("food")?.id
        env.ledger.record(TxType.EXPENSE, a, 100_000_00, food)
        env.ledger.record(TxType.REFUND, a, 30_000_00, food)
        val d = env.clock.today()
        assertEquals(70_000_00L, env.ledger.observeExpense(d, d).first().single().total)
    }

    @Test
    fun void_unvoid_and_idempotency() = runBlocking {
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 0, true, null)
        val id1 = env.ledger.record(TxType.INCOME, a, 500_00, null, idempotencyKey = "k1")
        val id2 = env.ledger.record(TxType.INCOME, a, 500_00, null, idempotencyKey = "k1")
        assertEquals(id1, id2)
        assertEquals(500_00L, env.ledger.balanceOf(a))
        env.ledger.void(id1)
        assertEquals(0L, env.ledger.balanceOf(a))
        // void'dan keyin kalit bo'shaydi — qayta yozish mumkin
        val id3 = env.ledger.record(TxType.INCOME, a, 500_00, null, idempotencyKey = "k1")
        assertTrue(id3 != id1)
        // asl yozuvni tiklash endi dublikat bo'lardi → Conflict
        assertTrue(runCatching { env.ledger.unvoid(id1) }.exceptionOrNull() is AppError.Conflict)
        assertEquals(500_00L, env.ledger.balanceOf(a))
    }

    @Test
    fun t01_month_boundary_reports_are_filters_not_resets() = runBlocking {
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 0, true, null)
        env.ledger.record(TxType.INCOME, a, 1_000_00, null, date = LocalDate.parse("2026-01-31"))
        env.ledger.record(TxType.INCOME, a, 2_000_00, null, date = LocalDate.parse("2026-02-01"))
        val jan = env.ledger.observeIncome(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-31")).first().single().total
        val feb = env.ledger.observeIncome(LocalDate.parse("2026-02-01"), LocalDate.parse("2026-02-28")).first().single().total
        assertEquals(1_000_00L, jan)
        assertEquals(2_000_00L, feb)
        assertEquals(3_000_00L, env.ledger.balanceOf(a))
    }

    @Test
    fun reconcile_creates_adjustment_only_when_needed() = runBlocking {
        env.seed()
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 10_000_00, true, null)
        assertNull(env.ledger.reconcile(a, 10_000_00, "tekshiruv"))
        val adj = env.ledger.reconcile(a, 9_500_00, "kiritilmagan xarajat")
        assertTrue(adj != null)
        assertEquals(9_500_00L, env.ledger.balanceOf(a))
        assertTrue(runCatching { env.ledger.reconcile(a, 1, " ") }.exceptionOrNull() is AppError.Validation)
    }

    @Test
    fun t23_failed_transaction_writes_nothing() = runBlocking {
        val a = env.ledger.createAccount("A", AccountType.CASH, "UZS", 0, true, null)
        val before = env.db.ledger().txCount()
        assertTrue(runCatching { env.ledger.transfer(a, 999, 100, 100, 0, env.clock.today(), "") }.isFailure)
        assertEquals(before, env.db.ledger().txCount())
    }
}
