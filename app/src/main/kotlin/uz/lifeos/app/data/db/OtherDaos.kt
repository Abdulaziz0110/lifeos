package uz.lifeos.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SalaryDao {
    @Query("SELECT * FROM employers ORDER BY id")
    fun observeEmployers(): Flow<List<EmployerEntity>>

    @Query("SELECT * FROM employers ORDER BY id")
    suspend fun employers(): List<EmployerEntity>

    @Query("SELECT * FROM employers WHERE id = :id")
    suspend fun employer(id: Long): EmployerEntity?

    @Insert
    suspend fun insertEmployer(e: EmployerEntity): Long

    @Update
    suspend fun updateEmployer(e: EmployerEntity)

    @Query("SELECT * FROM salary_contracts WHERE employerId = :employerId ORDER BY effectiveFrom, id")
    suspend fun contracts(employerId: Long): List<SalaryContractEntity>

    @Query("SELECT * FROM salary_contracts WHERE employerId = :employerId ORDER BY effectiveFrom DESC, id DESC")
    fun observeContracts(employerId: Long): Flow<List<SalaryContractEntity>>

    @Insert
    suspend fun insertContract(c: SalaryContractEntity): Long

    @Query("SELECT * FROM salary_periods WHERE employerId = :employerId ORDER BY periodKey DESC")
    fun observePeriods(employerId: Long): Flow<List<SalaryPeriodEntity>>

    @Query("SELECT * FROM salary_periods ORDER BY periodKey DESC")
    fun observeAllPeriods(): Flow<List<SalaryPeriodEntity>>

    @Query("SELECT * FROM salary_periods WHERE id = :id")
    suspend fun period(id: Long): SalaryPeriodEntity?

    /** UNIQUE(employerId, periodKey) — mavjud davr qayta yaratilmaydi (snapshot saqlanadi). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPeriodIfAbsent(p: SalaryPeriodEntity): Long

    @Update
    suspend fun updatePeriod(p: SalaryPeriodEntity)

    @Query("SELECT * FROM salary_payments ORDER BY receivedAtMs DESC")
    fun observePayments(): Flow<List<SalaryPaymentEntity>>

    @Query("SELECT * FROM salary_payments WHERE periodId = :periodId")
    suspend fun paymentsOf(periodId: Long): List<SalaryPaymentEntity>

    @Query("SELECT * FROM salary_payments WHERE idempotencyKey = :key LIMIT 1")
    suspend fun paymentByKey(key: String): SalaryPaymentEntity?

    @Insert
    suspend fun insertPayment(p: SalaryPaymentEntity): Long

    @Update
    suspend fun updatePayment(p: SalaryPaymentEntity)

    @Query("SELECT * FROM salary_payments WHERE txId = :txId LIMIT 1")
    suspend fun paymentByTx(txId: Long): SalaryPaymentEntity?

    // ---- yo'lkira ----
    @Query("SELECT * FROM allowance_rules ORDER BY id")
    fun observeAllowanceRules(): Flow<List<AllowanceRuleEntity>>

    @Query("SELECT * FROM allowance_rules WHERE active = 1 ORDER BY id")
    suspend fun activeAllowanceRules(): List<AllowanceRuleEntity>

    @Insert
    suspend fun insertAllowanceRule(r: AllowanceRuleEntity): Long

    @Update
    suspend fun updateAllowanceRule(r: AllowanceRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccrualIfAbsent(a: AllowanceAccrualEntity): Long

    @Query("SELECT * FROM allowance_accruals WHERE ruleId = :ruleId AND localDate = :date LIMIT 1")
    suspend fun accrual(ruleId: Long, date: String): AllowanceAccrualEntity?

    @Update
    suspend fun updateAccrual(a: AllowanceAccrualEntity)

    @Query("SELECT * FROM allowance_accruals WHERE localDate BETWEEN :from AND :to ORDER BY localDate DESC")
    fun observeAccruals(from: String, to: String): Flow<List<AllowanceAccrualEntity>>

    @Query("SELECT * FROM allowance_accruals WHERE ruleId = :ruleId AND status = 'CONFIRMED' ORDER BY localDate")
    suspend fun confirmedUnpaid(ruleId: Long): List<AllowanceAccrualEntity>
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM people ORDER BY name COLLATE NOCASE")
    fun observePeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun personByName(name: String): PersonEntity?

    @Query("SELECT * FROM people WHERE id = :id")
    suspend fun person(id: Long): PersonEntity?

    @Insert
    suspend fun insertPerson(p: PersonEntity): Long

    @Update
    suspend fun updatePerson(p: PersonEntity)

    @Query("SELECT * FROM debts ORDER BY createdLocalDate DESC, id DESC")
    fun observeDebts(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts")
    suspend fun debts(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun debt(id: Long): DebtEntity?

    @Query("SELECT * FROM debts WHERE personId = :personId AND currency = :currency ORDER BY createdLocalDate, id")
    suspend fun debtsOf(personId: Long, currency: String): List<DebtEntity>

    @Query("SELECT d.personId FROM debts d JOIN debt_events e ON e.debtId = d.id WHERE e.txId = :txId LIMIT 1")
    suspend fun personOfTx(txId: Long): Long?

    @Insert
    suspend fun insertDebt(d: DebtEntity): Long

    @Update
    suspend fun updateDebt(d: DebtEntity)

    @Query("SELECT * FROM debt_events WHERE voided = 0 ORDER BY localDate, atMs, id")
    fun observeAllEvents(): Flow<List<DebtEventEntity>>

    @Query("SELECT * FROM debt_events WHERE debtId = :debtId AND voided = 0 ORDER BY localDate, atMs, id")
    suspend fun eventsOf(debtId: Long): List<DebtEventEntity>

    @Insert
    suspend fun insertEvent(e: DebtEventEntity): Long

    @Query("SELECT * FROM debt_events WHERE id IN (:ids)")
    suspend fun eventsByIds(ids: List<Long>): List<DebtEventEntity>

    @Query("UPDATE debt_events SET voided = :voided WHERE id IN (:ids)")
    suspend fun setVoided(ids: List<Long>, voided: Boolean)
}

@Dao
interface TimeDao {
    @Query("SELECT * FROM activities WHERE archived = 0 ORDER BY sortOrder, id")
    fun observeActivities(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities ORDER BY sortOrder, id")
    suspend fun activities(): List<ActivityEntity>

    @Query("SELECT * FROM activities WHERE id = :id")
    suspend fun activity(id: Long): ActivityEntity?

    @Query("SELECT * FROM activities WHERE systemKey = :key LIMIT 1")
    suspend fun activityByKey(key: String): ActivityEntity?

    @Insert
    suspend fun insertActivity(a: ActivityEntity): Long

    @Update
    suspend fun updateActivity(a: ActivityEntity)

    @Insert
    suspend fun insertEvent(e: TimeEventEntity): Long

    @Query("SELECT * FROM time_events ORDER BY atMs, id")
    suspend fun allEvents(): List<TimeEventEntity>

    @Query("SELECT * FROM time_events WHERE atMs >= :fromMs ORDER BY atMs, id")
    suspend fun allEventsSince(fromMs: Long): List<TimeEventEntity>

    @Query("DELETE FROM time_sessions WHERE startMs >= :fromMs")
    suspend fun deleteSessionsFrom(fromMs: Long)

    @Query("SELECT * FROM time_events WHERE undone = 0 ORDER BY atMs DESC, id DESC LIMIT 1")
    suspend fun lastEvent(): TimeEventEntity?

    @Query("SELECT * FROM time_events WHERE undone = 0 AND source != 'SYSTEM' ORDER BY createdAtMs DESC, id DESC LIMIT 1")
    suspend fun lastUserEvent(): TimeEventEntity?

    @Query("UPDATE time_events SET undone = 1 WHERE id = :id")
    suspend fun markUndone(id: Long)

    @Query("SELECT atMs FROM time_events WHERE undone = 0 AND type IN ('START','SWITCH') AND activityId = :activityId AND atMs < :beforeMs ORDER BY atMs DESC LIMIT :limit")
    suspend fun recentStarts(activityId: Long, beforeMs: Long, limit: Int): List<Long>

    @Query("DELETE FROM time_sessions")
    suspend fun clearSessions()

    @Insert
    suspend fun insertSessions(s: List<TimeSessionEntity>)

    @Query("SELECT * FROM time_sessions WHERE endMs IS NULL ORDER BY startMs DESC LIMIT 1")
    fun observeRunning(): Flow<TimeSessionEntity?>

    @Query("SELECT * FROM time_sessions WHERE endMs IS NULL ORDER BY startMs DESC LIMIT 1")
    suspend fun running(): TimeSessionEntity?

    /** [from, to) oralig'i bilan kesishgan sessiyalar. */
    @Query("SELECT * FROM time_sessions WHERE startMs < :toMs AND (endMs IS NULL OR endMs > :fromMs) ORDER BY startMs")
    fun observeSessionsBetween(fromMs: Long, toMs: Long): Flow<List<TimeSessionEntity>>

    @Query("SELECT * FROM time_sessions WHERE startMs < :toMs AND (endMs IS NULL OR endMs > :fromMs) ORDER BY startMs")
    suspend fun sessionsBetween(fromMs: Long, toMs: Long): List<TimeSessionEntity>

    @Query("SELECT MAX(endMs) FROM time_sessions WHERE endMs IS NOT NULL AND endMs <= :beforeMs")
    suspend fun lastClosedEndBefore(beforeMs: Long): Long?

    @Query("SELECT COUNT(*) FROM time_events")
    suspend fun eventCount(): Int
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM tasks WHERE deletedAtMs IS NULL ORDER BY status DESC, CASE WHEN dueLocalDate IS NULL THEN 1 ELSE 0 END, dueLocalDate, priority DESC, id DESC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAtMs IS NULL AND status = 'OPEN' AND (dueLocalDate IS NULL OR dueLocalDate <= :today) ORDER BY dueLocalDate, priority DESC, id LIMIT :limit")
    fun observeTodayTasks(today: String, limit: Int): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: Long): TaskEntity?

    @Insert
    suspend fun insertTask(t: TaskEntity): Long

    @Update
    suspend fun updateTask(t: TaskEntity)

    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY id")
    fun observeHabits(): Flow<List<HabitEntity>>

    @Insert
    suspend fun insertHabit(h: HabitEntity): Long

    @Update
    suspend fun updateHabit(h: HabitEntity)

    @Query("SELECT * FROM habit_logs WHERE localDate BETWEEN :from AND :to")
    fun observeHabitLogs(from: String, to: String): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY localDate DESC")
    suspend fun logsOf(habitId: Long): List<HabitLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(l: HabitLogEntity)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND localDate = :date")
    suspend fun deleteLog(habitId: Long, date: String)
}
