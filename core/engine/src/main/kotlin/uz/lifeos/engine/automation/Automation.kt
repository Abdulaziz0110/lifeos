package uz.lifeos.engine.automation

import uz.lifeos.engine.formula.FormulaError
import uz.lifeos.engine.formula.FormulaEvaluator
import uz.lifeos.engine.formula.FormulaParser
import java.math.BigDecimal

/** Qoida tetiklovchi hodisa turlari. */
enum class TriggerType { TRANSACTION_CREATED, SESSION_STARTED, SESSION_CLOSED, TASK_COMPLETED, HABIT_LOGGED, SALARY_RECEIVED, DEBT_OVERDUE, DAY_ENDED }

data class AutomationRule(
    val id: String,
    val enabled: Boolean,
    val trigger: TriggerType,
    /** Mantiqiy ifoda (formula tili), null — har doim. */
    val condition: String?,
    val cooldownSec: Long = 0,
    val maxRunsPerHour: Int = 20,
    val schemaVersion: Int = 1,
)

data class AutomationEvent(
    val eventId: String,
    val type: TriggerType,
    val atMs: Long,
    /** Shart uchun o'zgaruvchilar (tx.amount, session.durationMin va h.k.). */
    val vars: Map<String, BigDecimal>,
    /** Zanjir chuqurligi: foydalanuvchi hodisasi = 0, qoida natijasi = ota + 1. */
    val chainDepth: Int = 0,
)

enum class RunStatus { OK, SKIPPED_COND, THROTTLED, LOOP_BLOCKED, DISABLED, DUPLICATE, ERROR }

data class Decision(val status: RunStatus, val runKey: String, val detail: String? = null)

/**
 * Sof qaror funksiyasi: qoida shu hodisada ishlashi kerakmi.
 * Tsikl (chuqurlik > 3), takror (runKey), cooldown va soatlik limit tekshiriladi.
 * @see REQ-AUTO-01 @see REQ-AUTO-02 @see REQ-AUTO-03
 */
object AutomationEvaluator {
    const val MAX_CHAIN_DEPTH = 3

    fun runKey(rule: AutomationRule, event: AutomationEvent) = "${rule.id}:${event.eventId}"

    fun decide(
        rule: AutomationRule,
        event: AutomationEvent,
        processedRunKeys: Set<String>,
        previousRunsAtMs: List<Long>,
    ): Decision {
        val key = runKey(rule, event)
        if (!rule.enabled) return Decision(RunStatus.DISABLED, key)
        if (rule.trigger != event.type) return Decision(RunStatus.SKIPPED_COND, key, "trigger")
        if (key in processedRunKeys) return Decision(RunStatus.DUPLICATE, key)
        if (event.chainDepth > MAX_CHAIN_DEPTH) return Decision(RunStatus.LOOP_BLOCKED, key)
        val last = previousRunsAtMs.maxOrNull()
        if (last != null && rule.cooldownSec > 0 && event.atMs - last < rule.cooldownSec * 1000) {
            return Decision(RunStatus.THROTTLED, key, "cooldown")
        }
        val hourAgo = event.atMs - 3_600_000L
        if (previousRunsAtMs.count { it > hourAgo } >= rule.maxRunsPerHour) {
            return Decision(RunStatus.THROTTLED, key, "limit")
        }
        val cond = rule.condition
        if (!cond.isNullOrBlank()) {
            val ok = try {
                FormulaEvaluator(event.vars).evalBoolean(FormulaParser.parse(cond))
            } catch (e: FormulaError) {
                return Decision(RunStatus.ERROR, key, e.message)
            }
            if (!ok) return Decision(RunStatus.SKIPPED_COND, key)
        }
        return Decision(RunStatus.OK, key)
    }

    /** Dry-run: tarixiy hodisalarda nechta marta ishlardi (yon ta'sirsiz). @see N13 */
    fun backtest(rule: AutomationRule, history: List<AutomationEvent>): List<Decision> {
        val processed = HashSet<String>()
        val runs = ArrayList<Long>()
        val out = ArrayList<Decision>()
        for (e in history.sortedBy { it.atMs }) {
            val d = decide(rule.copy(enabled = true), e, processed, runs)
            if (d.status == RunStatus.OK) { processed.add(d.runKey); runs.add(e.atMs) }
            out.add(d)
        }
        return out
    }
}
