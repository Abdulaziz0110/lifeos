package uz.lifeos.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * LIFE OS ma'lumotlar bazasi sxemasi (v2). Qoidalar (17-bo'lim):
 * - pul: *Minor (Long) + currency; Double yo'q
 * - kalendar sanalar: 'yyyy-MM-dd' matn (localDate)
 * - asosiy entity'larda barqaror uuid (backup/merge uchun)
 * - moliyaviy yozuvlar o'chirilmaydi — void/arxiv
 */

@Entity(tableName = "accounts", indices = [Index(value = ["uuid"], unique = true)])
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    /** CASH, CARD, BANK, SAVINGS, OTHER */
    val type: String,
    val currency: String,
    val liquid: Boolean = true,
    val institution: String? = null,
    /** Faqat oxirgi 4 raqam (ixtiyoriy). To'liq raqam, CVV, PIN hech qachon saqlanmaydi. */
    val last4: String? = null,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "categories", indices = [Index(value = ["uuid"], unique = true), Index(value = ["systemKey"])])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    /** INCOME yoki EXPENSE */
    val kind: String,
    /** Barqaror kalit (seed kategoriyalar uchun): transport, food, salary, allowance, adjustment ... */
    val systemKey: String? = null,
    val colorHex: String,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["localDate"]),
        Index(value = ["categoryId", "localDate"]),
        Index(value = ["type", "localDate"]),
        Index(value = ["status"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    /** TxType nomi */
    val type: String,
    /** POSTED, VOIDED */
    val status: String,
    val localDate: String,
    val atMs: Long,
    val zoneId: String,
    val note: String = "",
    val categoryId: Long? = null,
    val refundOfId: Long? = null,
    val reversalOfId: Long? = null,
    val idempotencyKey: String? = null,
    val revision: Int = 1,
    val voidedAtMs: Long? = null,
    val voidReason: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "postings",
    foreignKeys = [
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["txId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index(value = ["accountId", "txId"]), Index(value = ["txId"])],
)
data class PostingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val txId: Long,
    val accountId: Long,
    /** Ishorali: + kirim, − chiqim */
    val amountMinor: Long,
    val currency: String,
    /** Valyutalararo transfer kursi (BigDecimal matn) */
    val rate: String? = null,
)

@Entity(tableName = "people", indices = [Index(value = ["uuid"], unique = true)])
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    val phone: String? = null,
    val note: String = "",
    val createdAtMs: Long,
)

@Entity(
    tableName = "debts",
    foreignKeys = [ForeignKey(entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["uuid"], unique = true), Index(value = ["personId"])],
)
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val personId: Long,
    /** LENT (menga qarzdor) yoki BORROWED (men qarzdorman) */
    val direction: String,
    val principalMinor: Long,
    val currency: String,
    val createdLocalDate: String,
    val dueLocalDate: String? = null,
    val note: String = "",
    val createdAtMs: Long,
)

@Entity(
    tableName = "debt_events",
    foreignKeys = [ForeignKey(entity = DebtEntity::class, parentColumns = ["id"], childColumns = ["debtId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["debtId"]), Index(value = ["uuid"], unique = true), Index(value = ["txId"])],
)
data class DebtEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val debtId: Long,
    /** DebtEventType nomi */
    val type: String,
    val amountMinor: Long,
    val localDate: String,
    val txId: Long? = null,
    val note: String = "",
    val atMs: Long,
    /** v2: bekor qilingan yozuv hisobga kirmaydi, lekin o'chmaydi. */
    @ColumnInfo(defaultValue = "0") val voided: Boolean = false,
    /** v2: bitta amalda yozilgan hodisalar (to'lov bir nechta qarzga bo'linganda) bitta guruh. */
    val groupId: String? = null,
)

@Entity(tableName = "employers", indices = [Index(value = ["uuid"], unique = true)])
data class EmployerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    val currency: String,
    val defaultAccountId: Long? = null,
    val graceDays: Int = 2,
)

@Entity(
    tableName = "salary_contracts",
    foreignKeys = [ForeignKey(entity = EmployerEntity::class, parentColumns = ["id"], childColumns = ["employerId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["employerId"])],
)
data class SalaryContractEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val employerId: Long,
    val baseMinor: Long,
    val effectiveFrom: String,
    val payDay: Int,
    /** PayDayRule nomi */
    val payDayRule: String,
    val note: String = "",
    val createdAtMs: Long,
)

@Entity(
    tableName = "salary_periods",
    foreignKeys = [ForeignKey(entity = EmployerEntity::class, parentColumns = ["id"], childColumns = ["employerId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["employerId", "periodKey"], unique = true)],
)
data class SalaryPeriodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val employerId: Long,
    val periodKey: String,
    val contractId: Long,
    /** Davr yaratilganda snapshot — keyingi shartnoma o'zgarishi ta'sir qilmaydi. */
    val expectedMinor: Long,
    val dueLocalDate: String,
    val skipped: Boolean = false,
    val skipReason: String? = null,
)

@Entity(
    tableName = "salary_payments",
    foreignKeys = [ForeignKey(entity = SalaryPeriodEntity::class, parentColumns = ["id"], childColumns = ["periodId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["periodId"]), Index(value = ["idempotencyKey"], unique = true)],
)
data class SalaryPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val periodId: Long,
    /** PaymentKind nomi */
    val kind: String,
    val amountMinor: Long,
    val receivedAtMs: Long,
    val txId: Long? = null,
    val idempotencyKey: String,
    val voided: Boolean = false,
)

@Entity(tableName = "allowance_rules")
data class AllowanceRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountMinor: Long,
    val currency: String,
    /** AllowanceMode nomi */
    val mode: String,
    val weekdayMask: Int = 0b0011111,
    val minMinutes: Int = 120,
    val accountId: Long? = null,
    val active: Boolean = true,
)

@Entity(
    tableName = "allowance_accruals",
    indices = [Index(value = ["ruleId", "localDate"], unique = true)],
)
data class AllowanceAccrualEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ruleId: Long,
    val localDate: String,
    /** PENDING, CONFIRMED, PAID, SKIPPED */
    val status: String,
    val amountMinor: Long,
    val txId: Long? = null,
)

@Entity(tableName = "activities", indices = [Index(value = ["uuid"], unique = true)])
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    /** WORK, REST, TRANSIT, OTHER */
    val type: String,
    val colorHex: String,
    val systemKey: String? = null,
    val maxExpectedMinutes: Int = 720,
    val favorite: Boolean = true,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "time_events",
    indices = [Index(value = ["eventId"], unique = true), Index(value = ["atMs"]), Index(value = ["activityId", "atMs"])],
)
data class TimeEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: String,
    /** TimeEventType nomi */
    val type: String,
    val activityId: Long?,
    val atMs: Long,
    val endMs: Long? = null,
    val zoneId: String,
    /** UI, WIDGET, TILE, NOTIF, EDIT */
    val source: String,
    val undone: Boolean = false,
    val note: String = "",
    val createdAtMs: Long,
)

/** Projection: time_events'dan qayta quriladi (TimeProjector). */
@Entity(tableName = "time_sessions", indices = [Index(value = ["startMs"]), Index(value = ["activityId", "startMs"])])
data class TimeSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val activityId: Long,
    val startMs: Long,
    val endMs: Long?,
    val pausedMs: Long,
    /** SessionFlag nomlari vergul bilan */
    val flags: String,
)

@Entity(tableName = "tasks", indices = [Index(value = ["uuid"], unique = true), Index(value = ["status", "dueLocalDate"])])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val title: String,
    val note: String = "",
    val dueLocalDate: String? = null,
    /** HH:mm */
    val dueTime: String? = null,
    val priority: Int = 0,
    /** OPEN, DONE */
    val status: String,
    val completedAtMs: Long? = null,
    val createdAtMs: Long,
    val deletedAtMs: Long? = null,
)

@Entity(tableName = "habits", indices = [Index(value = ["uuid"], unique = true)])
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    val targetPerWeek: Int = 7,
    val archived: Boolean = false,
    val createdAtMs: Long,
)

@Entity(
    tableName = "habit_logs",
    foreignKeys = [ForeignKey(entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["habitId", "localDate"], unique = true)],
)
data class HabitLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val localDate: String,
    /** DONE, SKIPPED */
    val status: String,
)

@Entity(tableName = "action_presets")
data class PresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** EXPENSE yoki INCOME */
    val type: String,
    val amountMinor: Long,
    val currency: String,
    val accountId: Long,
    val categoryId: Long? = null,
    val sortOrder: Int = 0,
)

@Entity(tableName = "formulas", indices = [Index(value = ["uuid"], unique = true)])
data class FormulaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    val source: String,
    val createdAtMs: Long,
)

@Entity(tableName = "audit_log", indices = [Index(value = ["atMs"])])
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: Long,
    val action: String,
    val beforeJson: String? = null,
    val afterJson: String? = null,
    val atMs: Long,
)

/** Lokal diagnostika. Summa, ism, telefon, izoh YOZILMAYDI (19.2-10). */
@Entity(tableName = "diagnostics_log", indices = [Index(value = ["atMs"])])
data class DiagnosticsLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val level: String,
    val tag: String,
    val message: String,
    @ColumnInfo(name = "stack") val stack: String? = null,
    val atMs: Long,
)

@Entity(tableName = "app_meta")
data class AppMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)
