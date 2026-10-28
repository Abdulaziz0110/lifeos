package uz.lifeos.app.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.domain.Clock

enum class FindingKind { UNBALANCED_TRANSFER, TX_WITHOUT_POSTINGS, POSTING_CURRENCY_MISMATCH, LONG_RUNNING_SESSION, SESSIONS_REBUILT, DB_INTEGRITY }

data class Finding(val kind: FindingKind, val count: Int, val detail: String = "")

data class DoctorReport(val findings: List<Finding>, val txCount: Int, val eventCount: Int, val oldestTx: String?, val integrityOk: Boolean) {
    val healthy: Boolean get() = integrityOk && findings.none { it.kind != FindingKind.SESSIONS_REBUILT }
}

/**
 * Yaxlitlik skaneri (N23). Hech narsani avtomatik o'chirmaydi; projection'ni qayta qurish xavfsiz.
 */
class DataDoctor(
    private val db: LifeOsDatabase,
    private val time: TimeRepository,
    private val clock: Clock,
) {
    suspend fun run(rebuildProjections: Boolean): DoctorReport {
        val ledger = db.ledger()
        val findings = ArrayList<Finding>()
        val integrity = quickCheck()
        if (!integrity) findings.add(Finding(FindingKind.DB_INTEGRITY, 1))
        ledger.unbalancedTransfers().takeIf { it.isNotEmpty() }?.let { findings.add(Finding(FindingKind.UNBALANCED_TRANSFER, it.size, it.take(10).joinToString())) }
        ledger.txWithoutPostings().takeIf { it.isNotEmpty() }?.let { findings.add(Finding(FindingKind.TX_WITHOUT_POSTINGS, it.size, it.take(10).joinToString())) }
        ledger.postingCurrencyMismatch().takeIf { it.isNotEmpty() }?.let { findings.add(Finding(FindingKind.POSTING_CURRENCY_MISMATCH, it.size, it.take(10).joinToString())) }
        val running = db.time().running()
        if (running != null) {
            val act = db.time().activity(running.activityId)
            val maxMs = (act?.maxExpectedMinutes ?: 720) * 60_000L
            if (clock.nowMs() - running.startMs > maxMs) findings.add(Finding(FindingKind.LONG_RUNNING_SESSION, 1))
        }
        if (rebuildProjections) {
            time.rebuild()
            findings.add(Finding(FindingKind.SESSIONS_REBUILT, 1))
        }
        return DoctorReport(findings, ledger.txCount(), db.time().eventCount(), ledger.oldestTxDate(), integrity)
    }

    private suspend fun quickCheck(): Boolean = withContext(Dispatchers.IO) {
        try {
            db.openHelper.readableDatabase.query("PRAGMA quick_check").use { c ->
                c.moveToFirst() && c.getString(0) == "ok"
            }
        } catch (e: Exception) {
            false
        }
    }
}
