package uz.lifeos.app.data.repo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import uz.lifeos.app.data.db.AccountEntity
import uz.lifeos.app.data.db.AuditLogEntity
import uz.lifeos.app.data.db.CategoryEntity
import uz.lifeos.app.data.db.CurrencyTotal
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.data.db.PostingEntity
import uz.lifeos.app.data.db.TransactionEntity
import uz.lifeos.app.data.db.TxListRow
import uz.lifeos.app.domain.Account
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.domain.AppError
import uz.lifeos.app.domain.Category
import uz.lifeos.app.domain.CategoryKind
import uz.lifeos.app.domain.Clock
import uz.lifeos.app.domain.Dates
import uz.lifeos.app.domain.Ids
import uz.lifeos.app.domain.TxStatus
import uz.lifeos.app.domain.TxType
import java.time.LocalDate

/**
 * Moliya: "double-entry-lite" (L10). Har bir yozish bitta DB tranzaksiyasida (REQ-FIN-05, T23).
 * Balans — postinglar yig'indisi (POSTED); void qilingan yozuvlar balansdan chiqadi, lekin o'chmaydi.
 * @see REQ-FIN-01..06
 */
class LedgerRepository(
    private val db: LifeOsDatabase,
    private val clock: Clock,
    private val events: DomainEvents,
) {
    private val dao = db.ledger()

    // ---------------- o'qish ----------------

    fun observeAccounts(): Flow<List<Account>> =
        combine(dao.observeAccounts(), dao.observeBalances()) { accounts, balances ->
            val byId = balances.associate { it.accountId to it.balance }
            accounts.map { it.toDomain(byId[it.id] ?: 0L) }
        }

    fun observeCategories(): Flow<List<Category>> = dao.observeCategories().map { list -> list.map { it.toDomain() } }

    fun observeTxList(from: LocalDate, to: LocalDate, limit: Int = 500): Flow<List<TxListRow>> =
        dao.observeTxList(from.toString(), to.toString(), limit)

    fun observeIncome(from: LocalDate, to: LocalDate): Flow<List<CurrencyTotal>> =
        dao.observeTotals(TxType.INCOME_TYPES, from.toString(), to.toString())

    /** Net xarajat (musbat son): −Σ(EXPENSE + REFUND). */
    fun observeExpense(from: LocalDate, to: LocalDate): Flow<List<CurrencyTotal>> =
        dao.observeTotals(TxType.EXPENSE_TYPES, from.toString(), to.toString())
            .map { list -> list.map { it.copy(total = -it.total) } }

    fun observeCategoryExpense(from: LocalDate, to: LocalDate) =
        dao.observeCategoryTotals(TxType.EXPENSE_TYPES, from.toString(), to.toString())

    fun observeCategoryIncome(from: LocalDate, to: LocalDate) =
        dao.observeCategoryTotals(TxType.INCOME_TYPES, from.toString(), to.toString())

    fun observeDailyExpense(from: LocalDate, to: LocalDate) = dao.observeDailyExpense(from.toString(), to.toString())

    fun observeCategoryUse() = dao.observeCategoryUse(clock.today().minusDays(90).toString())

    suspend fun category(id: Long): CategoryEntity? = dao.category(id)

    suspend fun addCategory(name: String, kind: CategoryKind, colorHex: String): Long {
        val clean = name.trim()
        if (clean.isEmpty()) throw AppError.Validation("name_empty")
        dao.allCategories().firstOrNull { it.kind == kind.name && it.name.equals(clean, ignoreCase = true) }?.let {
            if (it.archived) dao.updateCategory(it.copy(archived = false))
            return it.id
        }
        return dao.insertCategory(CategoryEntity(uuid = Ids.uuid(), name = clean, kind = kind.name, colorHex = colorHex, sortOrder = 500))
    }

    suspend fun updateCategory(id: Long, name: String, archived: Boolean) {
        val c = dao.category(id) ?: throw AppError.NotFound("category")
        if (name.isBlank()) throw AppError.Validation("name_empty")
        dao.updateCategory(c.copy(name = name.trim(), archived = archived))
    }

    suspend fun expenseTotals(from: LocalDate, to: LocalDate): List<CurrencyTotal> =
        dao.totals(TxType.EXPENSE_TYPES, from.toString(), to.toString()).map { it.copy(total = -it.total) }

    /** Oxirgi [days] kun kunlik xarajatlari (asosiy valyutada) — Runway uchun. */
    suspend fun dailyExpenses(currency: String, days: Int): List<Long> {
        val today = clock.today()
        val rows = dao.dailyExpense(today.minusDays(days.toLong()).toString(), today.minusDays(1).toString())
            .filter { it.currency == currency }.associate { it.localDate to -it.total }
        return (1..days).map { rows[today.minusDays(it.toLong()).toString()] ?: 0L }
    }

    suspend fun activeAccounts(): List<AccountEntity> = dao.activeAccounts()

    suspend fun categoryByKey(key: String): CategoryEntity? = dao.categoryByKey(key)

    suspend fun tx(id: Long) = dao.tx(id)

    suspend fun postingsOf(txId: Long) = dao.postingsOf(txId)

    suspend fun balanceOf(accountId: Long) = dao.balanceOf(accountId)

    // ---------------- hisoblar ----------------

    suspend fun createAccount(
        name: String,
        type: AccountType,
        currency: String,
        openingMinor: Long,
        liquid: Boolean,
        last4: String?,
    ): Long {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) throw AppError.Validation("name_empty")
        if (last4 != null && !Regex("\\d{4}").matches(last4)) throw AppError.Validation("last4_invalid")
        val now = clock.nowMs()
        return db.withTransaction {
            val id = dao.insertAccount(
                AccountEntity(
                    uuid = Ids.uuid(), name = cleanName, type = type.name, currency = currency, liquid = liquid,
                    last4 = last4, createdAtMs = now, updatedAtMs = now,
                )
            )
            if (openingMinor != 0L) {
                insertTx(TxType.OPENING, listOf(id to openingMinor), null, clock.today(), "", null)
            }
            id
        }
    }

    suspend fun updateAccount(id: Long, name: String, liquid: Boolean, archived: Boolean, last4: String?) {
        val a = dao.account(id) ?: throw AppError.NotFound("account")
        if (name.isBlank()) throw AppError.Validation("name_empty")
        if (last4 != null && !Regex("\\d{4}").matches(last4)) throw AppError.Validation("last4_invalid")
        dao.updateAccount(a.copy(name = name.trim(), liquid = liquid, archived = archived, last4 = last4, updatedAtMs = clock.nowMs()))
    }

    // ---------------- tranzaksiyalar ----------------

    /**
     * Oddiy xarajat/daromad/qaytarish. [amountMinor] musbat. Agar [idempotencyKey] avval ishlatilgan bo'lsa,
     * mavjud tranzaksiya ID qaytariladi (ikkinchi yozuv yaratilmaydi).
     */
    suspend fun record(
        type: TxType,
        accountId: Long,
        amountMinor: Long,
        categoryId: Long?,
        date: LocalDate = clock.today(),
        note: String = "",
        idempotencyKey: String? = null,
    ): Long {
        require(type in setOf(TxType.EXPENSE, TxType.INCOME, TxType.REFUND, TxType.SALARY_RECEIPT)) { "record() turi: $type" }
        if (amountMinor <= 0) throw AppError.Validation("amount_positive")
        val signed = if (type == TxType.EXPENSE) -amountMinor else amountMinor
        val id = db.withTransaction {
            if (idempotencyKey != null) dao.txByKey(idempotencyKey)?.let { return@withTransaction it.id }
            requireAccount(accountId)
            insertTx(type, listOf(accountId to signed), categoryId, date, note, idempotencyKey)
        }
        events.publish(DomainEvent.TransactionsChanged)
        return id
    }

    /** Bir valyutali yoki valyutalararo o'tkazma. Komissiya alohida EXPENSE. @see REQ-FIN-02 */
    suspend fun transfer(
        fromId: Long,
        toId: Long,
        amountFromMinor: Long,
        amountToMinor: Long,
        feeMinor: Long,
        date: LocalDate,
        note: String,
    ): Long {
        if (fromId == toId) throw AppError.Validation("transfer_same_account")
        if (amountFromMinor <= 0 || amountToMinor <= 0) throw AppError.Validation("amount_positive")
        if (feeMinor < 0) throw AppError.Validation("amount_positive")
        val id = db.withTransaction {
            val from = requireAccount(fromId)
            val to = requireAccount(toId)
            if (from.currency == to.currency && amountFromMinor != amountToMinor) throw AppError.Validation("transfer_amount_mismatch")
            val rate = if (from.currency != to.currency) {
                java.math.BigDecimal.valueOf(amountToMinor).divide(java.math.BigDecimal.valueOf(amountFromMinor), java.math.MathContext.DECIMAL64).toPlainString()
            } else null
            val txId = insertTx(TxType.TRANSFER, listOf(fromId to -amountFromMinor, toId to amountToMinor), null, date, note, null, rate)
            if (feeMinor > 0) {
                val feeCat = dao.categoryByKey("fees")?.id
                insertTx(TxType.EXPENSE, listOf(fromId to -feeMinor), feeCat, date, note, null)
            }
            txId
        }
        events.publish(DomainEvent.TransactionsChanged)
        return id
    }

    /** Yozuvni tahrirlash: eskisi bekor qilinadi, o'rniga yangisi yoziladi (bitta DB tranzaksiyada). */
    suspend fun replace(txId: Long, type: TxType, accountId: Long, amountMinor: Long, categoryId: Long?, date: LocalDate, note: String): Long {
        val id = db.withTransaction {
            val old = dao.tx(txId) ?: throw AppError.NotFound("tx")
            if (old.type !in EDITABLE) throw AppError.Conflict("tx_edit")
            void(txId, "edited")
            val newId = record(type, accountId, amountMinor, categoryId, date, note)
            // Shu kunning o'zida o'zgartirilsa, ro'yxatdagi o'rni saqlansin
            if (old.localDate == date.toString()) dao.tx(newId)?.let { dao.updateTx(it.copy(atMs = old.atMs)) }
            newId
        }
        events.publish(DomainEvent.TransactionsChanged)
        return id
    }

    /**
     * Cho'ntakdagi haqiqiy pulni kiritish. Kam chiqsa va [lossIsExpense] bo'lsa, farq sarf bo'lib yoziladi
     * (yozish esdan chiqqan sarf), aks holda faqat balans to'g'rilanadi.
     */
    suspend fun setActual(accountId: Long, actualMinor: Long, lossIsExpense: Boolean, note: String): Long? {
        val diff = actualMinor - dao.balanceOf(accountId)
        return when {
            diff == 0L -> null
            diff < 0 && lossIsExpense -> record(TxType.EXPENSE, accountId, -diff, null, note = note)
            else -> reconcile(accountId, actualMinor, note)
        }
    }

    /** Haqiqiy balans bilan solishtirish: farq ADJUSTMENT sifatida (sabab majburiy). @see F06 */
    suspend fun reconcile(accountId: Long, actualMinor: Long, reason: String): Long? {
        if (reason.isBlank()) throw AppError.Validation("reason_required")
        val id = db.withTransaction {
            requireAccount(accountId)
            val computed = dao.balanceOf(accountId)
            val diff = actualMinor - computed
            if (diff == 0L) null
            else insertTx(TxType.ADJUSTMENT, listOf(accountId to diff), dao.categoryByKey("adjustment")?.id, clock.today(), reason.trim(), null)
        }
        events.publish(DomainEvent.TransactionsChanged)
        return id
    }

    /** Ichki: boshqa repozitoriylar o'z DB tranzaksiyasi ichida chaqiradi. */
    internal suspend fun insertTx(
        type: TxType,
        postings: List<Pair<Long, Long>>,
        categoryId: Long?,
        date: LocalDate,
        note: String,
        idempotencyKey: String?,
        rate: String? = null,
    ): Long {
        val now = clock.nowMs()
        val zone = clock.zone()
        val atMs = if (date == clock.today()) now else Dates.startOfDayMs(date, zone) + 12 * 3_600_000L
        val txId = dao.insertTx(
            TransactionEntity(
                uuid = Ids.uuid(), type = type.name, status = TxStatus.POSTED.name, localDate = date.toString(),
                atMs = atMs, zoneId = zone.id, note = note.trim(), categoryId = categoryId,
                idempotencyKey = idempotencyKey, createdAtMs = now, updatedAtMs = now,
            )
        )
        val rows = postings.map { (accountId, amount) ->
            val acc = dao.account(accountId) ?: throw AppError.NotFound("account")
            PostingEntity(txId = txId, accountId = accountId, amountMinor = amount, currency = acc.currency, rate = rate)
        }
        dao.insertPostings(rows)
        return txId
    }

    /**
     * Void: qator o'chmaydi, balansdan chiqadi, audit log yoziladi.
     * Qarz tranzaksiyalari bu yerda void qilinmaydi — qarz sahifasidan tuzatiladi.
     */
    suspend fun void(txId: Long, reason: String = "") {
        db.withTransaction {
            val t = dao.tx(txId) ?: throw AppError.NotFound("tx")
            if (t.status == TxStatus.VOIDED.name) return@withTransaction
            if (t.type.startsWith("DEBT_")) throw AppError.Conflict("debt_tx_void")
            val now = clock.nowMs()
            dao.updateTx(
                t.copy(
                    status = TxStatus.VOIDED.name, voidedAtMs = now, voidReason = reason,
                    idempotencyKey = t.idempotencyKey?.let { "$it:void:${t.id}" },
                    revision = t.revision + 1, updatedAtMs = now,
                )
            )
            db.salary().paymentByTx(txId)?.let { p ->
                db.salary().updatePayment(p.copy(voided = true, idempotencyKey = "${p.idempotencyKey}:void:${p.id}"))
            }
            db.meta().audit(AuditLogEntity(entityType = "transaction", entityId = txId, action = "VOID", beforeJson = auditJson(t), atMs = now))
        }
        events.publish(DomainEvent.TransactionsChanged)
    }

    /** Void'ni bekor qilish (Undo). Idempotentlik kaliti band bo'lsa — Conflict. */
    suspend fun unvoid(txId: Long) {
        db.withTransaction {
            val t = dao.tx(txId) ?: throw AppError.NotFound("tx")
            if (t.status != TxStatus.VOIDED.name) return@withTransaction
            val originalKey = t.idempotencyKey?.substringBefore(":void:")
            if (originalKey != null && dao.txByKey(originalKey) != null) throw AppError.Conflict("duplicate")
            val now = clock.nowMs()
            dao.updateTx(t.copy(status = TxStatus.POSTED.name, voidedAtMs = null, voidReason = null, idempotencyKey = originalKey, revision = t.revision + 1, updatedAtMs = now))
            db.salary().paymentByTx(txId)?.let { p ->
                db.salary().updatePayment(p.copy(voided = false, idempotencyKey = p.idempotencyKey.substringBefore(":void:")))
            }
            db.meta().audit(AuditLogEntity(entityType = "transaction", entityId = txId, action = "UNVOID", atMs = now))
        }
        events.publish(DomainEvent.TransactionsChanged)
    }

    /** Ehtimoliy dublikat (bir xil hisob+summa 2 daqiqa ichida). */
    suspend fun looksDuplicate(accountId: Long, signedAmountMinor: Long): Boolean {
        val now = clock.nowMs()
        return dao.similarCount(accountId, signedAmountMinor, now - 120_000, now + 1) > 0
    }

    companion object {
        val EDITABLE = setOf(TxType.EXPENSE.name, TxType.INCOME.name, TxType.REFUND.name)
    }

    private suspend fun requireAccount(id: Long): AccountEntity {
        val a = dao.account(id) ?: throw AppError.NotFound("account")
        if (a.archived) throw AppError.Validation("account_archived")
        return a
    }

    private fun auditJson(t: TransactionEntity): String = JSONObject()
        .put("type", t.type).put("status", t.status).put("localDate", t.localDate)
        .put("categoryId", t.categoryId ?: JSONObject.NULL).put("revision", t.revision)
        .toString()
}

internal fun AccountEntity.toDomain(balance: Long) = Account(
    id = id, name = name,
    type = AccountType.entries.firstOrNull { it.name == type } ?: AccountType.OTHER,
    currency = currency, liquid = liquid, archived = archived, last4 = last4, balanceMinor = balance,
)

internal fun CategoryEntity.toDomain() = Category(
    id = id, name = name, kind = if (kind == CategoryKind.INCOME.name) CategoryKind.INCOME else CategoryKind.EXPENSE,
    systemKey = systemKey, colorHex = colorHex,
)
