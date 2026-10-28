package uz.lifeos.app.data.repo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import uz.lifeos.app.data.db.DebtEntity
import uz.lifeos.app.data.db.DebtEventEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.db.PersonEntity
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.domain.Ids
import uz.lifeos.app.domain.TxType
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtEventType
import uz.lifeos.engine.debt.DebtEventValue
import uz.lifeos.engine.debt.DebtMath
import uz.lifeos.engine.debt.DebtStatus
import java.time.LocalDate

data class DebtSummary(
    val id: Long,
    val personId: Long,
    val personName: String,
    val direction: DebtDirection,
    val principalMinor: Long,
    val outstandingMinor: Long,
    val currency: String,
    val createdDate: LocalDate,
    val dueDate: LocalDate?,
    val status: DebtStatus,
    val note: String,
    val events: List<DebtEventEntity>,
)

data class PersonBalance(val personId: Long, val name: String, val currency: String, val netMinor: Long)

enum class OverpaymentPolicy { REJECT, CREATE_REVERSE_DEBT }

/**
 * Qarzlar: qarz yaratish va to'lov — hisob tranzaksiyasi bilan bitta atomik DB tranzaksiyada (REQ-DEBT-02).
 * DEBT_* tranzaksiyalar oylik daromad/xarajatga kirmaydi (REQ-DEBT-03).
 */
class DebtRepository(
    private val db: LifeOsDatabase,
    private val ledger: LedgerRepository,
    private val clock: Clock,
    private val events: DomainEvents,
) {
    private val dao = db.debts()

    fun observeSummaries(): Flow<List<DebtSummary>> =
        combine(dao.observeDebts(), dao.observeAllEvents(), dao.observePeople()) { debts, evs, people ->
            val today = clock.today()
            val names = people.associate { it.id to it.name }
            val byDebt = evs.groupBy { it.debtId }
            debts.map { d -> summarize(d, byDebt[d.id].orEmpty(), names[d.personId] ?: "?", today) }
                .sortedWith(compareBy<DebtSummary> { it.status == DebtStatus.SETTLED || it.status == DebtStatus.WRITTEN_OFF }
                    .thenBy { it.status != DebtStatus.OVERDUE }
                    .thenBy { it.dueDate ?: LocalDate.MAX })
        }

    fun observePeople() = dao.observePeople()

    /** Shaxs bo'yicha sof balans (valyuta bo'yicha). @see REQ-DEBT-04 */
    fun personBalances(summaries: List<DebtSummary>): List<PersonBalance> =
        summaries.groupBy { it.personId to it.currency }.map { (key, list) ->
            PersonBalance(key.first, list.first().personName, key.second, DebtMath.netForPerson(list.map { it.direction to it.outstandingMinor }))
        }.filter { it.netMinor != 0L }

    private fun summarize(d: DebtEntity, evs: List<DebtEventEntity>, name: String, today: LocalDate): DebtSummary {
        val values = evs.map { DebtEventValue(DebtEventType.valueOf(it.type), it.amountMinor) }
        val due = d.dueLocalDate?.let(LocalDate::parse)
        return DebtSummary(
            id = d.id, personId = d.personId, personName = name, direction = DebtDirection.valueOf(d.direction),
            principalMinor = d.principalMinor, outstandingMinor = DebtMath.outstanding(d.principalMinor, values),
            currency = d.currency, createdDate = LocalDate.parse(d.createdLocalDate), dueDate = due,
            status = DebtMath.status(d.principalMinor, values, due, today), note = d.note, events = evs,
        )
    }

    suspend fun create(
        personName: String,
        direction: DebtDirection,
        amountMinor: Long,
        currency: String,
        accountId: Long?,
        date: LocalDate,
        due: LocalDate?,
        note: String,
    ): Long {
        val name = personName.trim()
        if (name.isEmpty()) throw AppError.Validation("person_required")
        if (amountMinor <= 0) throw AppError.Validation("amount_positive")
        val now = clock.nowMs()
        val id = db.withTransaction {
            val account = accountId?.let { db.ledger().account(it) ?: throw AppError.NotFound("account") }
            if (account != null && account.currency != currency) throw AppError.Validation("currency_mismatch")
            val personId = dao.personByName(name)?.id ?: dao.insertPerson(PersonEntity(uuid = Ids.uuid(), name = name, createdAtMs = now))
            val debtId = dao.insertDebt(
                DebtEntity(
                    uuid = Ids.uuid(), personId = personId, direction = direction.name, principalMinor = amountMinor,
                    currency = currency, createdLocalDate = date.toString(), dueLocalDate = due?.toString(),
                    note = note.trim(), createdAtMs = now,
                )
            )
            val txId = account?.let {
                val type = if (direction == DebtDirection.LENT) TxType.DEBT_LEND else TxType.DEBT_BORROW
                val signed = if (direction == DebtDirection.LENT) -amountMinor else amountMinor
                ledger.insertTx(type, listOf(it.id to signed), null, date, name, null)
            }
            dao.insertEvent(
                DebtEventEntity(uuid = Ids.uuid(), debtId = debtId, type = DebtEventType.CREATE.name, amountMinor = amountMinor,
                    localDate = date.toString(), txId = txId, note = note.trim(), atMs = now)
            )
            debtId
        }
        events.publish(DomainEvent.DebtsChanged); events.publish(DomainEvent.TransactionsChanged)
        return id
    }

    /**
     * To'lov. Ortiqcha bo'lsa: [OverpaymentPolicy.REJECT] → Conflict;
     * [OverpaymentPolicy.CREATE_REVERSE_DEBT] → qoldiq yopiladi, ortig'i teskari yo'nalishdagi yangi qarz.
     * @see REQ-DEBT-05
     */
    suspend fun repay(debtId: Long, amountMinor: Long, accountId: Long?, date: LocalDate, policy: OverpaymentPolicy, note: String = "") {
        val now = clock.nowMs()
        db.withTransaction {
            val d = dao.debt(debtId) ?: throw AppError.NotFound("debt")
            val values = dao.eventsOf(debtId).map { DebtEventValue(DebtEventType.valueOf(it.type), it.amountMinor) }
            val outstanding = DebtMath.outstanding(d.principalMinor, values)
            var payNow = amountMinor
            var excess = 0L
            when (val check = DebtMath.checkRepayment(outstanding, amountMinor)) {
                DebtMath.RepaymentCheck.NonPositive -> throw AppError.Validation("amount_positive")
                is DebtMath.RepaymentCheck.Overpayment -> {
                    if (policy == OverpaymentPolicy.REJECT || outstanding <= 0) throw AppError.Conflict("overpayment")
                    payNow = outstanding; excess = check.excessMinor
                }
                DebtMath.RepaymentCheck.Ok -> Unit
            }
            val account = accountId?.let { db.ledger().account(it) ?: throw AppError.NotFound("account") }
            if (account != null && account.currency != d.currency) throw AppError.Validation("currency_mismatch")
            val lent = d.direction == DebtDirection.LENT.name
            val personName = dao.person(d.personId)?.name ?: ""
            val txId = account?.let {
                val type = if (lent) TxType.DEBT_REPAY_IN else TxType.DEBT_REPAY_OUT
                ledger.insertTx(type, listOf(it.id to if (lent) amountMinor else -amountMinor), null, date, personName, null)
            }
            dao.insertEvent(
                DebtEventEntity(uuid = Ids.uuid(), debtId = debtId, type = DebtEventType.REPAYMENT.name, amountMinor = payNow,
                    localDate = date.toString(), txId = txId, note = note.trim(), atMs = now)
            )
            if (excess > 0) {
                val reverseId = dao.insertDebt(
                    DebtEntity(
                        uuid = Ids.uuid(), personId = d.personId,
                        direction = if (lent) DebtDirection.BORROWED.name else DebtDirection.LENT.name,
                        principalMinor = excess, currency = d.currency, createdLocalDate = date.toString(),
                        note = "overpayment:${d.uuid}", createdAtMs = now,
                    )
                )
                dao.insertEvent(
                    DebtEventEntity(uuid = Ids.uuid(), debtId = reverseId, type = DebtEventType.CREATE.name, amountMinor = excess,
                        localDate = date.toString(), txId = null, note = "", atMs = now)
                )
            }
        }
        events.publish(DomainEvent.DebtsChanged); events.publish(DomainEvent.TransactionsChanged)
    }

    /** Kechirish / hisobdan chiqarish — pul harakati yo'q. */
    suspend fun forgive(debtId: Long, note: String) {
        db.withTransaction {
            val d = dao.debt(debtId) ?: throw AppError.NotFound("debt")
            val values = dao.eventsOf(debtId).map { DebtEventValue(DebtEventType.valueOf(it.type), it.amountMinor) }
            val outstanding = DebtMath.outstanding(d.principalMinor, values)
            if (outstanding <= 0) return@withTransaction
            dao.insertEvent(
                DebtEventEntity(uuid = Ids.uuid(), debtId = debtId, type = DebtEventType.FORGIVE.name, amountMinor = outstanding,
                    localDate = clock.today().toString(), txId = null, note = note.trim(), atMs = clock.nowMs())
            )
        }
        events.publish(DomainEvent.DebtsChanged)
    }

    /** Qoldiqni tuzatish (± summa, sabab bilan). */
    suspend fun adjust(debtId: Long, signedMinor: Long, note: String) {
        if (signedMinor == 0L) throw AppError.Validation("amount_positive")
        if (note.isBlank()) throw AppError.Validation("reason_required")
        db.withTransaction {
            dao.debt(debtId) ?: throw AppError.NotFound("debt")
            dao.insertEvent(
                DebtEventEntity(uuid = Ids.uuid(), debtId = debtId, type = DebtEventType.ADJUST.name, amountMinor = signedMinor,
                    localDate = clock.today().toString(), txId = null, note = note.trim(), atMs = clock.nowMs())
            )
        }
        events.publish(DomainEvent.DebtsChanged)
    }

    suspend fun setDue(debtId: Long, due: LocalDate?) {
        val d = dao.debt(debtId) ?: throw AppError.NotFound("debt")
        dao.updateDebt(d.copy(dueLocalDate = due?.toString()))
        events.publish(DomainEvent.DebtsChanged)
    }
}
