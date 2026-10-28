package uz.lifeos.app.data.repo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import uz.lifeos.app.data.db.AllowanceAccrualEntity
import uz.lifeos.app.data.db.AllowanceRuleEntity
import uz.lifeos.app.data.db.EmployerEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.db.SalaryContractEntity
import uz.lifeos.app.data.db.SalaryPaymentEntity
import uz.lifeos.app.data.db.SalaryPeriodEntity
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.domain.Ids
import uz.lifeos.app.domain.TxType
import uz.lifeos.engine.salary.AllowanceEngine
import uz.lifeos.engine.salary.AllowanceMode
import uz.lifeos.engine.salary.Contract
import uz.lifeos.engine.salary.PayDayRule
import uz.lifeos.engine.salary.Payment
import uz.lifeos.engine.salary.PaymentKind
import uz.lifeos.engine.salary.PeriodSummary
import uz.lifeos.engine.salary.SalaryEngine
import java.time.LocalDate
import java.time.YearMonth

data class PeriodView(
    val period: SalaryPeriodEntity,
    val employer: EmployerEntity,
    val summary: PeriodSummary,
    val payments: List<SalaryPaymentEntity>,
)

sealed interface SalaryResult {
    data class Recorded(val txId: Long) : SalaryResult
    object AlreadyRecorded : SalaryResult
    object NothingOutstanding : SalaryResult
}

/**
 * Maosh (11-bo'lim): kutilgan ≠ haqiqiy. EXPECTED hech qachon balansga ta'sir qilmaydi;
 * faqat RECEIVED to'lov SALARY_RECEIPT tranzaksiyasini yaratadi. Davrlar UNIQUE(employerId, periodKey).
 * @see REQ-SAL-01..07
 */
class SalaryRepository(
    private val db: LifeOsDatabase,
    private val ledger: LedgerRepository,
    private val clock: Clock,
    private val events: DomainEvents,
) {
    private val dao = db.salary()

    fun observeEmployers() = dao.observeEmployers()
    fun observeContracts(employerId: Long) = dao.observeContracts(employerId)
    fun observeAllowanceRules() = dao.observeAllowanceRules()

    fun observePeriodViews(): Flow<List<PeriodView>> =
        combine(dao.observeAllPeriods(), dao.observePayments(), dao.observeEmployers()) { periods, payments, employers ->
            val today = clock.today()
            val byPeriod = payments.groupBy { it.periodId }
            val empById = employers.associateBy { it.id }
            periods.mapNotNull { p ->
                val emp = empById[p.employerId] ?: return@mapNotNull null
                val pays = byPeriod[p.id].orEmpty()
                val summary = SalaryEngine.summarize(
                    expectedMinor = p.expectedMinor,
                    payments = pays.map { Payment(PaymentKind.valueOf(it.kind), it.amountMinor, it.voided) },
                    dueDate = LocalDate.parse(p.dueLocalDate), today = today, graceDays = emp.graceDays, skipped = p.skipped,
                )
                PeriodView(p, emp, summary, pays)
            }
        }

    suspend fun setup(
        name: String,
        currency: String,
        baseMinor: Long,
        payDay: Int,
        rule: PayDayRule,
        effectiveFrom: LocalDate,
        accountId: Long?,
    ): Long {
        if (name.isBlank()) throw AppError.Validation("name_empty")
        if (baseMinor <= 0) throw AppError.Validation("amount_positive")
        if (payDay !in 1..31) throw AppError.Validation("pay_day_range")
        val id = db.withTransaction {
            val empId = dao.insertEmployer(EmployerEntity(uuid = Ids.uuid(), name = name.trim(), currency = currency, defaultAccountId = accountId))
            dao.insertContract(SalaryContractEntity(employerId = empId, baseMinor = baseMinor, effectiveFrom = effectiveFrom.toString(),
                payDay = payDay, payDayRule = rule.name, createdAtMs = clock.nowMs()))
            empId
        }
        ensurePeriods()
        events.publish(DomainEvent.SalaryChanged)
        return id
    }

    /** Maosh o'zgarishi = yangi shartnoma (avvalgisi qayta yozilmaydi). @see T04 */
    suspend fun addContract(employerId: Long, baseMinor: Long, payDay: Int, rule: PayDayRule, effectiveFrom: LocalDate) {
        if (baseMinor <= 0) throw AppError.Validation("amount_positive")
        if (payDay !in 1..31) throw AppError.Validation("pay_day_range")
        dao.employer(employerId) ?: throw AppError.NotFound("employer")
        dao.insertContract(SalaryContractEntity(employerId = employerId, baseMinor = baseMinor, effectiveFrom = effectiveFrom.toString(),
            payDay = payDay, payDayRule = rule.name, createdAtMs = clock.nowMs()))
        ensurePeriods()
        events.publish(DomainEvent.SalaryChanged)
    }

    suspend fun setDefaultAccount(employerId: Long, accountId: Long?) {
        val e = dao.employer(employerId) ?: throw AppError.NotFound("employer")
        dao.updateEmployer(e.copy(defaultAccountId = accountId))
    }

    /** Joriy oy + keyingi oygacha davrlarni yaratadi (idempotent; mavjud snapshot o'zgarmaydi). */
    suspend fun ensurePeriods() {
        val nextMonth = YearMonth.from(clock.today()).plusMonths(1)
        for (emp in dao.employers()) {
            val contracts = dao.contracts(emp.id).map {
                Contract(it.id, it.baseMinor, LocalDate.parse(it.effectiveFrom), it.payDay, PayDayRule.valueOf(it.payDayRule))
            }
            val first = SalaryEngine.firstPeriod(contracts) ?: continue
            for (p in SalaryEngine.plan(contracts, first, nextMonth)) {
                dao.insertPeriodIfAbsent(
                    SalaryPeriodEntity(employerId = emp.id, periodKey = p.periodKey, contractId = p.contractId,
                        expectedMinor = p.expectedMinor, dueLocalDate = p.dueDate.toString())
                )
            }
        }
    }

    /** "Maosh to'liq keldi" — ikki marta bosish bitta yozuv. @see REQ-SAL-04 */
    suspend fun confirmFull(periodId: Long, accountId: Long): SalaryResult {
        val result = db.withTransaction {
            val p = dao.period(periodId) ?: throw AppError.NotFound("period")
            val key = SalaryEngine.fullPaymentKey(p.employerId, p.periodKey)
            if (dao.paymentByKey(key) != null) return@withTransaction SalaryResult.AlreadyRecorded
            val emp = dao.employer(p.employerId) ?: throw AppError.NotFound("employer")
            val pays = dao.paymentsOf(p.id).map { Payment(PaymentKind.valueOf(it.kind), it.amountMinor, it.voided) }
            val s = SalaryEngine.summarize(p.expectedMinor, pays, LocalDate.parse(p.dueLocalDate), clock.today(), emp.graceDays)
            if (s.outstandingMinor <= 0) return@withTransaction SalaryResult.NothingOutstanding
            val txId = insertPayment(p, emp, PaymentKind.REGULAR, s.outstandingMinor, accountId, key)
            SalaryResult.Recorded(txId)
        }
        events.publish(DomainEvent.SalaryChanged)
        return result
    }

    suspend fun addPayment(periodId: Long, kind: PaymentKind, amountMinor: Long, accountId: Long): Long {
        if (amountMinor <= 0) throw AppError.Validation("amount_positive")
        val txId = db.withTransaction {
            val p = dao.period(periodId) ?: throw AppError.NotFound("period")
            val emp = dao.employer(p.employerId) ?: throw AppError.NotFound("employer")
            insertPayment(p, emp, kind, amountMinor, accountId, "salary:${p.employerId}:${p.periodKey}:${kind.name}:${Ids.uuid()}")
        }
        events.publish(DomainEvent.SalaryChanged)
        return txId
    }

    private suspend fun insertPayment(
        p: SalaryPeriodEntity,
        emp: EmployerEntity,
        kind: PaymentKind,
        amountMinor: Long,
        accountId: Long,
        key: String,
    ): Long {
        val account = db.ledger().account(accountId) ?: throw AppError.NotFound("account")
        if (account.currency != emp.currency) throw AppError.Validation("currency_mismatch")
        val categoryKey = if (kind == PaymentKind.BONUS) "bonus" else "salary"
        val txId = ledger.insertTx(
            TxType.SALARY_RECEIPT, listOf(accountId to amountMinor), ledger.categoryByKey(categoryKey)?.id,
            clock.today(), "${emp.name} ${p.periodKey}", key,
        )
        dao.insertPayment(SalaryPaymentEntity(periodId = p.id, kind = kind.name, amountMinor = amountMinor,
            receivedAtMs = clock.nowMs(), txId = txId, idempotencyKey = key))
        return txId
    }

    suspend fun setSkipped(periodId: Long, skipped: Boolean, reason: String?) {
        val p = dao.period(periodId) ?: throw AppError.NotFound("period")
        if (skipped && reason.isNullOrBlank()) throw AppError.Validation("reason_required")
        dao.updatePeriod(p.copy(skipped = skipped, skipReason = if (skipped) reason?.trim() else null))
        events.publish(DomainEvent.SalaryChanged)
    }

    /** Keyingi kutilayotgan daromad sanasi (N01 uchun). */
    suspend fun nextExpectedIncomeDate(): LocalDate? {
        val today = clock.today()
        ensurePeriods()
        var best: LocalDate? = null
        for (emp in dao.employers()) {
            val contracts = dao.contracts(emp.id).map {
                Contract(it.id, it.baseMinor, LocalDate.parse(it.effectiveFrom), it.payDay, PayDayRule.valueOf(it.payDayRule))
            }
            val next = SalaryEngine.forecast(contracts, today, 3).map { it.dueDate }.firstOrNull { it.isAfter(today) }
            if (next != null && (best == null || next.isBefore(best))) best = next
        }
        return best
    }

    // ---------------- yo'lkira ----------------

    suspend fun saveAllowanceRule(rule: AllowanceRuleEntity): Long {
        if (rule.amountMinor <= 0) throw AppError.Validation("amount_positive")
        if (rule.name.isBlank()) throw AppError.Validation("name_empty")
        return if (rule.id == 0L) dao.insertAllowanceRule(rule) else { dao.updateAllowanceRule(rule); rule.id }
    }

    /** Bugungi (va o'tkazib yuborilgan oxirgi 7 kun) accrual'larni yaratish; idempotent. */
    suspend fun generateAccruals(workMinutesOf: suspend (LocalDate) -> Long) {
        val today = clock.today()
        for (rule in dao.activeAllowanceRules()) {
            val mode = AllowanceMode.valueOf(rule.mode)
            for (back in 7 downTo 0) {
                val date = today.minusDays(back.toLong())
                val minutes = if (mode == AllowanceMode.WORK_SESSION) workMinutesOf(date) else 0L
                val eligible = AllowanceEngine.eligible(date, mode, rule.weekdayMask, minutes, rule.minMinutes)
                val existing = dao.accrual(rule.id, date.toString())
                val target: String? = when {
                    eligible == true -> "CONFIRMED"
                    back == 0 && (mode == AllowanceMode.MANUAL || mode == AllowanceMode.WORK_SESSION) -> "PENDING"
                    else -> null
                }
                if (target == null) continue
                if (existing == null) {
                    dao.insertAccrualIfAbsent(AllowanceAccrualEntity(ruleId = rule.id, localDate = date.toString(), status = target, amountMinor = rule.amountMinor))
                } else if (existing.status == "PENDING" && target == "CONFIRMED") {
                    dao.updateAccrual(existing.copy(status = "CONFIRMED"))
                }
            }
        }
    }

    fun observeAccruals(from: LocalDate, to: LocalDate) = dao.observeAccruals(from.toString(), to.toString())

    suspend fun setAccrualStatus(ruleId: Long, date: LocalDate, confirmed: Boolean) {
        val rule = dao.activeAllowanceRules().firstOrNull { it.id == ruleId } ?: throw AppError.NotFound("rule")
        val existing = dao.accrual(ruleId, date.toString())
        if (existing?.status == "PAID") throw AppError.Conflict("already_paid")
        val status = if (confirmed) "CONFIRMED" else "SKIPPED"
        if (existing == null) dao.insertAccrualIfAbsent(AllowanceAccrualEntity(ruleId = ruleId, localDate = date.toString(), status = status, amountMinor = rule.amountMinor))
        else dao.updateAccrual(existing.copy(status = status))
        events.publish(DomainEvent.SalaryChanged)
    }

    /** Tasdiqlangan, to'lanmagan kunlar yig'indisini bitta INCOME tranzaksiyaga bog'lash. */
    suspend fun payoutAllowance(ruleId: Long, accountId: Long): Long? {
        val id = db.withTransaction {
            val list = dao.confirmedUnpaid(ruleId)
            if (list.isEmpty()) return@withTransaction null
            val total = list.sumOf { it.amountMinor }
            val txId = ledger.insertTx(TxType.INCOME, listOf(accountId to total), ledger.categoryByKey("allowance")?.id,
                clock.today(), "${list.first().localDate}…${list.last().localDate}", "allowance:$ruleId:payout:${list.first().id}:${list.last().id}")
            list.forEach { dao.updateAccrual(it.copy(status = "PAID", txId = txId)) }
            txId
        }
        events.publish(DomainEvent.TransactionsChanged); events.publish(DomainEvent.SalaryChanged)
        return id
    }
}
