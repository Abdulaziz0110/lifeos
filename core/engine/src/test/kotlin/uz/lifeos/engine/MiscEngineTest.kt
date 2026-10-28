package uz.lifeos.engine

import org.junit.Test
import uz.lifeos.engine.automation.AutomationEvaluator
import uz.lifeos.engine.automation.AutomationEvent
import uz.lifeos.engine.automation.AutomationRule
import uz.lifeos.engine.automation.RunStatus
import uz.lifeos.engine.automation.TriggerType
import uz.lifeos.engine.cashflow.CashflowEngine
import uz.lifeos.engine.cashflow.FutureFlow
import uz.lifeos.engine.stats.AnomalyDetector
import uz.lifeos.engine.stats.RobustStats
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MiscEngineTest {
    private val today = LocalDate.parse("2026-10-28")

    @Test
    fun n01_safe_to_spend_example_from_spec() {
        val s = CashflowEngine.safeToSpend(
            liquidMinor = 2_400_000_00,
            today = today,
            nextIncomeDate = today.plusDays(9),
            obligations = listOf(FutureFlow(today.plusDays(3), -400_000_00), FutureFlow(today.plusDays(5), -200_000_00), FutureFlow(today.plusDays(20), -999_00)),
        )
        assertEquals(200_000_00, s.perDayMinor)
        assertEquals(600_000_00, s.obligationsMinor)
        assertEquals(0, s.deficitMinor)
    }

    @Test
    fun n01_deficit_and_unknown_income_horizon() {
        val s = CashflowEngine.safeToSpend(100_00, today, null, listOf(FutureFlow(today.plusDays(1), -500_00)))
        assertEquals(0, s.perDayMinor)
        assertEquals(400_00, s.deficitMinor)
        assertTrue(s.horizonAssumed)
        assertEquals(30, s.daysUntilIncome)
    }

    @Test
    fun n02_runway_finds_first_negative_day() {
        val pts = CashflowEngine.runway(1000, today, 10, listOf(FutureFlow(today.plusDays(5), 300)), 150)
        assertEquals(today.plusDays(9), CashflowEngine.firstNegative(pts))
    }

    @Test
    fun robust_stats() {
        assertEquals(0, BigDecimal(3).compareTo(RobustStats.median(listOf(5, 1, 3))))
        assertEquals(0, BigDecimal("2.5").compareTo(RobustStats.median(listOf(1, 2, 3, 4))))
        assertEquals(0, BigDecimal(1).compareTo(RobustStats.mad(listOf(1, 2, 3, 4, 100))))
        assertNull(AnomalyDetector.detect(1000, listOf(100, 120)))
        val a = AnomalyDetector.detect(1380, listOf(1000, 1000, 1000, 1000))
        assertNotNull(a)
        assertEquals(0, BigDecimal("38.0").compareTo(a.deltaPercent))
        assertNull(AnomalyDetector.detect(1010, listOf(900, 1000, 1100, 1050)))
    }

    @Test
    fun req_auto_loop_duplicate_throttle_condition() {
        val rule = AutomationRule("r1", true, TriggerType.TRANSACTION_CREATED, "tx.amount > 100000", cooldownSec = 60, maxRunsPerHour = 2)
        val ev = AutomationEvent("e1", TriggerType.TRANSACTION_CREATED, 1_000_000, mapOf("tx.amount" to BigDecimal(150000)))
        assertEquals(RunStatus.OK, AutomationEvaluator.decide(rule, ev, emptySet(), emptyList()).status)
        assertEquals(RunStatus.DUPLICATE, AutomationEvaluator.decide(rule, ev, setOf("r1:e1"), emptyList()).status)
        assertEquals(RunStatus.LOOP_BLOCKED, AutomationEvaluator.decide(rule, ev.copy(chainDepth = 4), emptySet(), emptyList()).status)
        assertEquals(RunStatus.THROTTLED, AutomationEvaluator.decide(rule, ev, emptySet(), listOf(990_000)).status)
        assertEquals(RunStatus.THROTTLED, AutomationEvaluator.decide(rule, ev, emptySet(), listOf(100_000, 200_000)).status)
        assertEquals(RunStatus.SKIPPED_COND, AutomationEvaluator.decide(rule, ev.copy(vars = mapOf("tx.amount" to BigDecimal(5))), emptySet(), emptyList()).status)
        assertEquals(RunStatus.ERROR, AutomationEvaluator.decide(rule.copy(condition = "tx.amount +"), ev, emptySet(), emptyList()).status)
    }

    @Test
    fun req_auto_03_backtest_has_no_side_effects_and_counts() {
        val rule = AutomationRule("r", false, TriggerType.SESSION_CLOSED, "session.durationMin >= 60")
        val hist = (1..5).map { AutomationEvent("e$it", TriggerType.SESSION_CLOSED, it * 10_000_000L, mapOf("session.durationMin" to BigDecimal(it * 20))) }
        val res = AutomationEvaluator.backtest(rule, hist)
        assertEquals(3, res.count { it.status == RunStatus.OK })
        assertEquals(false, rule.enabled)
    }
}
