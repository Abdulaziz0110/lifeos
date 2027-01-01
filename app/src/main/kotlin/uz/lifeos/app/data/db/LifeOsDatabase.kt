package uz.lifeos.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

@Database(
    entities = [
        AccountEntity::class, CategoryEntity::class, TransactionEntity::class, PostingEntity::class,
        PersonEntity::class, DebtEntity::class, DebtEventEntity::class,
        EmployerEntity::class, SalaryContractEntity::class, SalaryPeriodEntity::class, SalaryPaymentEntity::class,
        AllowanceRuleEntity::class, AllowanceAccrualEntity::class,
        ActivityEntity::class, TimeEventEntity::class, TimeSessionEntity::class,
        TaskEntity::class, HabitEntity::class, HabitLogEntity::class,
        PresetEntity::class, FormulaEntity::class,
        AuditLogEntity::class, DiagnosticsLogEntity::class, AppMetaEntity::class,
    ],
    version = LifeOsDatabase.VERSION,
    exportSchema = true,
)
abstract class LifeOsDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun meta(): MetaDao
    abstract fun salary(): SalaryDao
    abstract fun debts(): DebtDao
    abstract fun time(): TimeDao
    abstract fun plan(): PlanDao

    companion object {
        const val VERSION = 2
        const val NAME = "lifeos.db"

        /** Barcha jadvallar (backup tartibi: ota jadvallar avval). */
        val TABLES_IN_ORDER = listOf(
            "app_meta", "accounts", "categories", "transactions", "postings",
            "people", "debts", "debt_events",
            "employers", "salary_contracts", "salary_periods", "salary_payments",
            "allowance_rules", "allowance_accruals",
            "activities", "time_events", "time_sessions",
            "tasks", "habits", "habit_logs",
            "action_presets", "formulas", "audit_log", "diagnostics_log",
        )

        /** Migratsiyalar ro'yxati — hech qachon fallbackToDestructiveMigration ishlatilmaydi (17.3). */
        val MIGRATIONS = arrayOf<Migration>(
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `debt_events` ADD COLUMN `voided` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `debt_events` ADD COLUMN `groupId` TEXT")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_events_txId` ON `debt_events` (`txId`)")
                }
            },
        )

        fun build(context: Context): LifeOsDatabase =
            Room.databaseBuilder(context, LifeOsDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()

        /**
         * Ochishdan oldingi tekshiruv (17.3, 27):
         * - fayl versiyasi koddan yuqori → [Guard.Newer] (eski APK; ma'lumotga tegilmaydi)
         * - pastroq → migratsiyadan oldin snapshot nusxa
         */
        fun preOpenCheck(context: Context): Guard {
            val dbFile = context.getDatabasePath(NAME)
            if (!dbFile.exists()) return Guard.Ok
            val version = try {
                SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
            } catch (e: Exception) {
                return Guard.Unreadable(e.javaClass.simpleName)
            }
            if (version > VERSION) return Guard.Newer(version)
            if (version in 1 until VERSION) snapshot(context, dbFile, version)
            return Guard.Ok
        }

        private fun snapshot(context: Context, dbFile: File, version: Int) {
            val dir = File(context.filesDir, "pre_migration").apply { mkdirs() }
            val target = File(dir, "lifeos-v$version-${System.currentTimeMillis()}.db")
            dbFile.copyTo(target, overwrite = true)
            listOf("-wal", "-shm").forEach { suffix ->
                val f = File(dbFile.path + suffix)
                if (f.exists()) f.copyTo(File(target.path + suffix), overwrite = true)
            }
            dir.listFiles()?.filter { it.name.endsWith(".db") }?.sortedByDescending { it.lastModified() }
                ?.drop(3)?.forEach { old ->
                    old.delete(); File(old.path + "-wal").delete(); File(old.path + "-shm").delete()
                }
        }
    }

    sealed interface Guard {
        object Ok : Guard
        data class Newer(val fileVersion: Int) : Guard
        data class Unreadable(val reason: String) : Guard
    }
}
