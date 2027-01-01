package uz.lifeos.app.data.repo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import uz.lifeos.app.data.db.AccountEntity
import uz.lifeos.app.data.db.AuditLogEntity
import uz.lifeos.app.data.db.DebtEntity
import uz.lifeos.app.data.db.DebtEventEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.db.PersonEntity
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.domain.Ids
import uz.lifeos.app.domain.TxStatus
import uz.lifeos.app.domain.TxType
import uz.lifeos.engine.debt.DebtDirection
import uz.lifeos.engine.debt.DebtEventType
import uz.lifeos.engine.debt.DebtEventValue
import uz.lifeos.engine.debt.DebtLine
import uz.lifeos.engine.debt.DebtMath
import uz.lifeos.engine.debt.PersonLedger
import java.time.LocalDate

/** Shaxs daftaridagi bitta qator (bitta amal). */
data class PersonEntry(
    val eventIds: List<Long>,
    val type: DebtEventType,
    val direction: DebtDirection,
    /** Shaxs qoldig'iga ta'siri: + u menga qarzdor bo'ladi, − men qarzdor bo'laman. */
    val signedMinor: Long,
    val date: LocalDate,
    val atMs: Long,
    val note: String,
    val due: LocalDate?,
    /** Cho'ntakdagi pulga ta'sir qilganmi. */
    val touchesMoney: Boolean,
)

/** Debitum uslubi: har odamda (va valyutada) bitta aniq summa. */
data class PersonDebt(
    val personId: Long,
    val name: String,
    val phone: String?,
    val currency: String,
    /** + haqqim, − qarzim. */
    val netMinor: Long,
    val due: LocalDate?,
    val overdue: Boolean,
    val lastDate: LocalDate,
    /** Yangisi birinchi. */
    val entries: List<PersonEntry>,
)

/** Debitum zaxirasidan olingan bitta yozuv. [signedMinor] belgisi [PersonEntry] bilan bir xil. */
data class ImportedDebt(val person: String, val signedMinor: Long, val date: LocalDate, val note: String)

/**
 * Qarzlar: har bir yozuv hisob tranzaksiyasi bilan bitta atomik DB tranzaksiyada (REQ-DEBT-02).
 * DEBT_* tranzaksiyalar oylik daromad/xarajatga kirmaydi (REQ-DEBT-03).
 */
class DebtRepository(
    private val db: LifeOsDatabase,
    private val ledger: LedgerRepository,
    private val clock: Clock,
    private val events: DomainEvents,
) {
    private val dao = db.debts()

    fun observePeople(): Flow<List<PersonEntity>> = dao.observePeople()

    /** Hamma odamlar (qoldig'i nol bo'lganlari ham). Avval muddati o'tgani, keyin oxirgi yozuv bo'yicha. */
    fun observePersons(): Flow<List<PersonDebt>> =
        combine(dao.observeDebts(), dao.observeAllEvents(), dao.observePeople()) { debts, evs, people ->
            val today = clock.today()
            val byDebt = evs.groupBy { it.debtId }
            val byPerson = people.associateBy { it.id }
            debts.groupBy { it.personId to it.currency }.mapNotNull { (key, list) ->
                val person = byPerson[key.first] ?: return@mapNotNull null
                val entries = entriesOf(list, byDebt)
                if (entries.isEmpty()) return@mapNotNull null
                val lines = list.map { line(it, byDebt[it.id].orEmpty()) }
                val net = PersonLedger.net(lines)
                val due = PersonLedger.nextDue(lines)
                PersonDebt(
                    personId = person.id, name = person.name, phone = person.phone, currency = key.second, netMinor = net,
                    due = due, overdue = due != null && due.isBefore(today), lastDate = entries.first().date, entries = entries,
                )
            }.sortedWith(compareBy<PersonDebt> { it.netMinor == 0L }.thenByDescending { it.overdue }.thenByDescending { it.entries.first().atMs }.thenBy { it.name })
        }

    fun observePerson(personId: Long): Flow<List<PersonDebt>> = observePersons().map { l -> l.filter { it.personId == personId } }

    private fun entriesOf(debts: List<DebtEntity>, byDebt: Map<Long, List<DebtEventEntity>>): List<PersonEntry> {
        val rows = debts.flatMap { d -> byDebt[d.id].orEmpty().map { d to it } }
        return rows.groupBy { (_, e) -> e.groupId ?: "e${e.id}" }.values.map { group ->
            val (debt, first) = group.minBy { it.second.id }
            PersonEntry(
                eventIds = group.map { it.second.id },
                type = DebtEventType.valueOf(first.type),
                direction = DebtDirection.valueOf(debt.direction),
                signedMinor = group.sumOf { (d, e) -> PersonLedger.signed(DebtDirection.valueOf(d.direction), DebtEventType.valueOf(e.type), e.amountMinor) },
                date = LocalDate.parse(first.localDate), atMs = first.atMs, note = first.note.takeUnless { it.startsWith("overpayment:") } ?: "",
                due = debt.dueLocalDate?.takeIf { first.type == DebtEventType.CREATE.name }?.let(LocalDate::parse),
                touchesMoney = group.any { it.second.txId != null },
            )
        }.sortedWith(compareByDescending<PersonEntry> { it.date }.thenByDescending { it.atMs }.thenByDescending { it.eventIds.max() })
    }

    /** Ochilish yozuvi bekor qilingan qarzning asosiy summasi nol hisoblanadi; to'lovlari o'z kuchida qoladi. */
    private fun line(d: DebtEntity, evs: List<DebtEventEntity>): DebtLine {
        val opened = if (evs.any { it.type == DebtEventType.CREATE.name }) d.principalMinor else 0L
        return DebtLine(
            id = d.id, direction = DebtDirection.valueOf(d.direction), openedMinor = opened,
            outstandingMinor = DebtMath.outstanding(opened, evs.map { DebtEventValue(DebtEventType.valueOf(it.type), it.amountMinor) }),
            date = LocalDate.parse(d.createdLocalDate), due = d.dueLocalDate?.let(LocalDate::parse),
        )
    }

    private suspend fun linesOf(personId: Long, currency: String): List<DebtLine> =
        dao.debtsOf(personId, currency).map { line(it, dao.eventsOf(it.id)) }

    private suspend fun account(id: Long?, currency: String): AccountEntity? {
        val a = id?.let { db.ledger().account(it) ?: throw AppError.NotFound("account") } ?: return null
        if (a.archived) throw AppError.Validation("account_archived")
        if (a.currency != currency) throw AppError.Validation("currency_mismatch")
        return a
    }

    private fun changed() { events.publish(DomainEvent.DebtsChanged); events.publish(DomainEvent.TransactionsChanged) }

    /** Yangi qarz: berdim ([DebtDirection.LENT]) yoki oldim. [accountId] null - cho'ntakdagi pulga tegmaydi. Hodisa ID'larini qaytaradi. */
    suspend fun create(
        personName: String,
        direction: DebtDirection,
        amountMinor: Long,
        currency: String,
        accountId: Long?,
        date: LocalDate,
        due: LocalDate?,
        note: String,
    ): List<Long> {
        val name = personName.trim()
        if (name.isEmpty()) throw AppError.Validation("person_required")
        if (amountMinor <= 0) throw AppError.Validation("amount_positive")
        val id = db.withTransaction {
            val acc = account(accountId, currency)
            val personId = personId(name)
            val txId = acc?.let {
                val lent = direction == DebtDirection.LENT
                ledger.insertTx(if (lent) TxType.DEBT_LEND else TxType.DEBT_BORROW, listOf(it.id to if (lent) -amountMinor else amountMinor), null, date, name, null)
            }
            insertDebt(personId, direction, amountMinor, currency, date, due, note, txId, null)
        }
        changed()
        return listOf(id)
    }

    private suspend fun personId(name: String): Long =
        dao.personByName(name)?.id ?: dao.insertPerson(PersonEntity(uuid = Ids.uuid(), name = name, createdAtMs = clock.nowMs()))

    private suspend fun insertDebt(
        personId: Long, direction: DebtDirection, amountMinor: Long, currency: String, date: LocalDate, due: LocalDate?, note: String,
        txId: Long?, groupId: String?,
    ): Long {
        val now = clock.nowMs()
        val debtId = dao.insertDebt(
            DebtEntity(uuid = Ids.uuid(), personId = personId, direction = direction.name, principalMinor = amountMinor, currency = currency,
                createdLocalDate = date.toString(), dueLocalDate = due?.toString(), note = note.trim(), createdAtMs = now)
        )
        return dao.insertEvent(
            DebtEventEntity(uuid = Ids.uuid(), debtId = debtId, type = DebtEventType.CREATE.name, amountMinor = amountMinor,
                localDate = date.toString(), txId = txId, note = note.trim(), atMs = now, groupId = groupId)
        )
    }

    /**
     * To'lov: [direction] LENT - u menga qaytardi, BORROWED - men qaytardim. Eski qarzdan boshlab yopiladi,
     * ortig'i teskari qarz bo'lib qoladi (bitta amal, bitta pul harakati).
     */
    suspend fun settle(personId: Long, direction: DebtDirection, amountMinor: Long, currency: String, accountId: Long?, date: LocalDate, note: String): List<Long> {
        if (amountMinor <= 0) throw AppError.Validation("amount_positive")
        val ids = db.withTransaction {
            val person = dao.person(personId) ?: throw AppError.NotFound("person")
            val acc = account(accountId, currency)
            val lent = direction == DebtDirection.LENT
            val txId = acc?.let {
                ledger.insertTx(if (lent) TxType.DEBT_REPAY_IN else TxType.DEBT_REPAY_OUT, listOf(it.id to if (lent) amountMinor else -amountMinor), null, date, person.name, null)
            }
            val group = Ids.uuid()
            val plan = PersonLedger.allocate(linesOf(personId, currency), direction, amountMinor)
            val out = plan.shares.map { s -> insertShare(s.debtId, DebtEventType.REPAYMENT, s.amountMinor, date, txId, note, group) }.toMutableList()
            if (plan.excessMinor > 0) {
                val reverse = if (lent) DebtDirection.BORROWED else DebtDirection.LENT
                out.add(insertDebt(personId, reverse, plan.excessMinor, currency, date, null, note, txId, group))
            }
            out
        }
        changed()
        return ids
    }

    /** Qolganidan kechish: pul harakati yo'q. */
    suspend fun forgive(personId: Long, currency: String, note: String): List<Long> {
        val ids = db.withTransaction {
            val lines = linesOf(personId, currency)
            val net = PersonLedger.net(lines)
            if (net == 0L) return@withTransaction emptyList()
            val group = Ids.uuid()
            PersonLedger.allocate(lines, if (net > 0) DebtDirection.LENT else DebtDirection.BORROWED, Math.abs(net)).shares
                .map { s -> insertShare(s.debtId, DebtEventType.FORGIVE, s.amountMinor, clock.today(), null, note, group) }
        }
        changed()
        return ids
    }

    private suspend fun insertShare(debtId: Long, type: DebtEventType, amount: Long, date: LocalDate, txId: Long?, note: String, group: String): Long =
        dao.insertEvent(DebtEventEntity(uuid = Ids.uuid(), debtId = debtId, type = type.name, amountMinor = amount, localDate = date.toString(),
            txId = txId, note = note.trim(), atMs = clock.nowMs(), groupId = group))

    /** Yozuvni o'chirish (yoki [voided] = false bilan qaytarish): pul harakati ham birga bekor bo'ladi. */
    suspend fun setVoided(eventIds: List<Long>, voided: Boolean) {
        db.withTransaction {
            val evs = dao.eventsByIds(eventIds)
            if (evs.isEmpty()) throw AppError.NotFound("debt")
            dao.setVoided(eventIds, voided)
            val now = clock.nowMs()
            evs.mapNotNull { it.txId }.distinct().forEach { txId ->
                val t = db.ledger().tx(txId) ?: return@forEach
                db.ledger().updateTx(t.copy(status = if (voided) TxStatus.VOIDED.name else TxStatus.POSTED.name,
                    voidedAtMs = if (voided) now else null, voidReason = if (voided) "debt" else null, revision = t.revision + 1, updatedAtMs = now))
            }
            evs.forEach { db.meta().audit(AuditLogEntity(entityType = "debt_event", entityId = it.id, action = if (voided) "VOID" else "UNVOID", atMs = now)) }
        }
        changed()
    }

    /** Qaytarish muddati: qoldig'i bor hamma qarzlariga qo'yiladi. */
    suspend fun setDue(personId: Long, currency: String, due: LocalDate?) {
        db.withTransaction {
            val net = PersonLedger.net(linesOf(personId, currency))
            val dir = if (net >= 0) DebtDirection.LENT.name else DebtDirection.BORROWED.name
            dao.debtsOf(personId, currency).filter { it.direction == dir }.forEach { dao.updateDebt(it.copy(dueLocalDate = due?.toString())) }
        }
        events.publish(DomainEvent.DebtsChanged)
    }

    suspend fun updatePerson(personId: Long, name: String, phone: String) {
        val clean = name.trim()
        if (clean.isEmpty()) throw AppError.Validation("person_required")
        val p = dao.person(personId) ?: throw AppError.NotFound("person")
        dao.personByName(clean)?.let { if (it.id != personId) throw AppError.Conflict("person_exists") }
        dao.updatePerson(p.copy(name = clean, phone = phone.trim().ifEmpty { null }))
        events.publish(DomainEvent.DebtsChanged)
    }

    suspend fun personOfTx(txId: Long): Long? = dao.personOfTx(txId)

    /**
     * Debitum'dan ko'chirish. Cho'ntakdagi pulga tegmaydi. Bir faylni ikki marta tanlansa ham
     * takror yozilmaydi: barqaror kalit (uuid) bo'yicha borlari tashlab ketiladi. Yangi yozuvlar sonini qaytaradi.
     */
    suspend fun import(rows: List<ImportedDebt>, currency: String): Int {
        val n = db.withTransaction {
            val known = dao.debts().mapTo(HashSet()) { it.uuid }
            val seen = HashMap<String, Int>()
            var added = 0
            for (r in rows) {
                if (r.signedMinor == 0L || r.person.isBlank()) continue
                val base = "${r.person.trim().lowercase()}|${r.signedMinor}|${r.date}|${r.note.trim()}"
                val nth = (seen[base] ?: 0) + 1
                seen[base] = nth
                val uuid = "debitum-" + java.util.UUID.nameUUIDFromBytes("$base|$nth".toByteArray())
                if (uuid in known) continue
                val now = clock.nowMs() + added
                val debtId = dao.insertDebt(
                    DebtEntity(uuid = uuid, personId = personId(r.person.trim()),
                        direction = if (r.signedMinor > 0) DebtDirection.LENT.name else DebtDirection.BORROWED.name,
                        principalMinor = Math.abs(r.signedMinor), currency = currency, createdLocalDate = r.date.toString(), note = r.note.trim(), createdAtMs = now)
                )
                dao.insertEvent(DebtEventEntity(uuid = "$uuid-e", debtId = debtId, type = DebtEventType.CREATE.name, amountMinor = Math.abs(r.signedMinor),
                    localDate = r.date.toString(), note = r.note.trim(), atMs = now))
                added++
            }
            added
        }
        changed()
        return n
    }
}
