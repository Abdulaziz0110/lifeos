package uz.lifeos.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class AccountBalanceRow(val accountId: Long, val balance: Long)

data class CurrencyTotal(val currency: String, val total: Long)

data class CategoryTotalRow(val categoryId: Long?, val name: String?, val systemKey: String?, val colorHex: String?, val currency: String, val total: Long)

data class DayTotalRow(val localDate: String, val currency: String, val total: Long)

data class CsvRow(
    val localDate: String,
    val type: String,
    val status: String,
    val account: String,
    val amountMinor: Long,
    val currency: String,
    val category: String?,
    val note: String,
)

data class CategoryUse(val categoryId: Long, val n: Int)

data class TxListRow(
    val id: Long,
    val type: String,
    val status: String,
    val localDate: String,
    val atMs: Long,
    val note: String,
    val categoryId: Long?,
    val categoryName: String?,
    val categoryKey: String?,
    val categoryColor: String?,
    val firstAmount: Long?,
    val currency: String?,
    val accounts: String?,
)

/**
 * Moliya DAO. Agregatlar SQL tomonida (26.2), hisobotlar doimiy jadvallar ustida sana filtri bilan
 * (oy almashganda hech narsa nollanmaydi — REQ tamoyil A).
 */
@Dao
interface LedgerDao {
    // ---- hisoblar ----
    @Query("SELECT * FROM accounts ORDER BY archived ASC, sortOrder ASC, id ASC")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun account(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY sortOrder, id")
    suspend fun activeAccounts(): List<AccountEntity>

    @Insert
    suspend fun insertAccount(a: AccountEntity): Long

    @Update
    suspend fun updateAccount(a: AccountEntity)

    @Query(
        """
        SELECT a.id AS accountId,
               COALESCE(SUM(CASE WHEN t.status = 'POSTED' THEN p.amountMinor ELSE 0 END), 0) AS balance
        FROM accounts a
        LEFT JOIN postings p ON p.accountId = a.id
        LEFT JOIN transactions t ON t.id = p.txId
        GROUP BY a.id
        """
    )
    fun observeBalances(): Flow<List<AccountBalanceRow>>

    @Query(
        """
        SELECT COALESCE(SUM(p.amountMinor), 0) FROM postings p
        JOIN transactions t ON t.id = p.txId
        WHERE p.accountId = :accountId AND t.status = 'POSTED'
        """
    )
    suspend fun balanceOf(accountId: Long): Long

    // ---- kategoriyalar ----
    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY kind, sortOrder, id")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY kind, sortOrder, id")
    suspend fun allCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE systemKey = :key LIMIT 1")
    suspend fun categoryByKey(key: String): CategoryEntity?

    @Insert
    suspend fun insertCategory(c: CategoryEntity): Long

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun category(id: Long): CategoryEntity?

    @Update
    suspend fun updateCategory(c: CategoryEntity)

    /** Ko'p ishlatilgan bo'lim oldinda tursin. */
    @Query("SELECT categoryId AS categoryId, COUNT(*) AS n FROM transactions WHERE status = 'POSTED' AND categoryId IS NOT NULL AND localDate >= :from GROUP BY categoryId")
    fun observeCategoryUse(from: String): Flow<List<CategoryUse>>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun categoryCount(): Int

    // ---- tranzaksiyalar ----
    @Insert
    suspend fun insertTx(t: TransactionEntity): Long

    @Insert
    suspend fun insertPostings(p: List<PostingEntity>)

    @Update
    suspend fun updateTx(t: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun tx(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE idempotencyKey = :key LIMIT 1")
    suspend fun txByKey(key: String): TransactionEntity?

    @Query("SELECT * FROM postings WHERE txId = :txId ORDER BY id")
    suspend fun postingsOf(txId: Long): List<PostingEntity>

    @Query(
        """
        SELECT t.id, t.type, t.status, t.localDate, t.atMs, t.note, t.categoryId, c.name AS categoryName, c.systemKey AS categoryKey, c.colorHex AS categoryColor,
               (SELECT p.amountMinor FROM postings p WHERE p.txId = t.id ORDER BY p.id LIMIT 1) AS firstAmount,
               (SELECT p.currency FROM postings p WHERE p.txId = t.id ORDER BY p.id LIMIT 1) AS currency,
               (SELECT GROUP_CONCAT(a.name, ' → ') FROM postings p JOIN accounts a ON a.id = p.accountId WHERE p.txId = t.id) AS accounts
        FROM transactions t
        LEFT JOIN categories c ON c.id = t.categoryId
        WHERE t.status = 'POSTED' AND t.localDate BETWEEN :from AND :to
        ORDER BY t.localDate DESC, t.atMs DESC, t.id DESC
        LIMIT :limit
        """
    )
    fun observeTxList(from: String, to: String, limit: Int): Flow<List<TxListRow>>

    /** Ikki marta kiritish ogohlantirishi: bir xil hisob+summa 2 daqiqa ichida. */
    @Query(
        """
        SELECT COUNT(*) FROM postings p JOIN transactions t ON t.id = p.txId
        WHERE p.accountId = :accountId AND p.amountMinor = :amountMinor AND t.status = 'POSTED'
          AND t.atMs BETWEEN :fromMs AND :toMs
        """
    )
    suspend fun similarCount(accountId: Long, amountMinor: Long, fromMs: Long, toMs: Long): Int

    // ---- hisobotlar ----
    @Query(
        """
        SELECT p.currency AS currency, COALESCE(SUM(p.amountMinor), 0) AS total
        FROM postings p JOIN transactions t ON t.id = p.txId
        WHERE t.status = 'POSTED' AND t.type IN (:types) AND t.localDate BETWEEN :from AND :to
        GROUP BY p.currency
        """
    )
    fun observeTotals(types: List<String>, from: String, to: String): Flow<List<CurrencyTotal>>

    @Query(
        """
        SELECT p.currency AS currency, COALESCE(SUM(p.amountMinor), 0) AS total
        FROM postings p JOIN transactions t ON t.id = p.txId
        WHERE t.status = 'POSTED' AND t.type IN (:types) AND t.localDate BETWEEN :from AND :to
        GROUP BY p.currency
        """
    )
    suspend fun totals(types: List<String>, from: String, to: String): List<CurrencyTotal>

    @Query(
        """
        SELECT t.categoryId AS categoryId, c.name AS name, c.systemKey AS systemKey, c.colorHex AS colorHex, p.currency AS currency, SUM(p.amountMinor) AS total
        FROM postings p JOIN transactions t ON t.id = p.txId
        LEFT JOIN categories c ON c.id = t.categoryId
        WHERE t.status = 'POSTED' AND t.type IN (:types) AND t.localDate BETWEEN :from AND :to
        GROUP BY t.categoryId, p.currency
        ORDER BY ABS(SUM(p.amountMinor)) DESC
        """
    )
    fun observeCategoryTotals(types: List<String>, from: String, to: String): Flow<List<CategoryTotalRow>>

    @Query(
        """
        SELECT t.localDate AS localDate, p.currency AS currency, SUM(p.amountMinor) AS total
        FROM postings p JOIN transactions t ON t.id = p.txId
        WHERE t.status = 'POSTED' AND t.type IN ('EXPENSE', 'REFUND') AND t.localDate BETWEEN :from AND :to
        GROUP BY t.localDate, p.currency
        """
    )
    suspend fun dailyExpense(from: String, to: String): List<DayTotalRow>

    @Query(
        """
        SELECT t.localDate AS localDate, p.currency AS currency, SUM(p.amountMinor) AS total
        FROM postings p JOIN transactions t ON t.id = p.txId
        WHERE t.status = 'POSTED' AND t.type IN ('EXPENSE', 'REFUND') AND t.localDate BETWEEN :from AND :to
        GROUP BY t.localDate, p.currency
        """
    )
    fun observeDailyExpense(from: String, to: String): Flow<List<DayTotalRow>>

    // ---- eksport (CSV) ----
    @Query(
        """
        SELECT t.localDate AS localDate, t.type AS type, t.status AS status, a.name AS account,
               p.amountMinor AS amountMinor, p.currency AS currency, c.name AS category, t.note AS note
        FROM postings p
        JOIN transactions t ON t.id = p.txId
        JOIN accounts a ON a.id = p.accountId
        LEFT JOIN categories c ON c.id = t.categoryId
        ORDER BY t.localDate, t.atMs, p.id
        """
    )
    suspend fun exportRows(): List<CsvRow>

    // ---- Data Doctor ----
    @Query(
        """
        SELECT t.id FROM transactions t
        WHERE t.type = 'TRANSFER'
          AND (SELECT COUNT(DISTINCT currency) FROM postings WHERE txId = t.id) = 1
          AND (SELECT SUM(amountMinor) FROM postings WHERE txId = t.id) != 0
        """
    )
    suspend fun unbalancedTransfers(): List<Long>

    @Query("SELECT id FROM transactions WHERE id NOT IN (SELECT txId FROM postings)")
    suspend fun txWithoutPostings(): List<Long>

    @Query("SELECT p.id FROM postings p JOIN accounts a ON a.id = p.accountId WHERE p.currency != a.currency")
    suspend fun postingCurrencyMismatch(): List<Long>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun txCount(): Int

    @Query("SELECT MIN(localDate) FROM transactions")
    suspend fun oldestTxDate(): String?
}

@Dao
interface MetaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(m: AppMetaEntity)

    @Query("SELECT value FROM app_meta WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Insert
    suspend fun audit(a: AuditLogEntity)

    @Insert
    suspend fun diag(d: DiagnosticsLogEntity)

    @Query("SELECT * FROM diagnostics_log ORDER BY atMs DESC LIMIT 200")
    suspend fun recentDiagnostics(): List<DiagnosticsLogEntity>

    @Query("DELETE FROM diagnostics_log WHERE atMs < :beforeMs")
    suspend fun pruneDiagnostics(beforeMs: Long)

    // ---- presetlar ----
    @Query("SELECT * FROM action_presets ORDER BY sortOrder, id")
    fun observePresets(): Flow<List<PresetEntity>>

    @Query("SELECT * FROM action_presets ORDER BY sortOrder, id")
    suspend fun presets(): List<PresetEntity>

    @Query("SELECT * FROM action_presets WHERE id = :id")
    suspend fun preset(id: Long): PresetEntity?

    @Insert
    suspend fun insertPreset(p: PresetEntity): Long

    @Query("DELETE FROM action_presets WHERE id = :id")
    suspend fun deletePreset(id: Long)

    // ---- formulalar ----
    @Query("SELECT * FROM formulas ORDER BY name")
    fun observeFormulas(): Flow<List<FormulaEntity>>

    @Insert
    suspend fun insertFormula(f: FormulaEntity): Long

    @Query("DELETE FROM formulas WHERE id = :id")
    suspend fun deleteFormula(id: Long)
}
