package uz.lifeos.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uz.lifeos.app.core.ui.AmountKeys
import uz.lifeos.app.data.backup.BackupException
import uz.lifeos.app.data.backup.BackupManager
import uz.lifeos.app.data.backup.DebitumImport
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.update.Release
import uz.lifeos.engine.debt.DebtDirection.BORROWED
import uz.lifeos.engine.debt.DebtDirection.LENT
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Yangi pul va qarz amallari. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34], qualifiers = "uz")
class MoneyFlowsTest {
    private val env = TestEnv("2026-12-23T12:00")
    private val today get() = env.clock.today()

    @get:Rule
    val migration = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LifeOsDatabase::class.java)

    @After fun tearDown() = env.close()

    private suspend fun cash(sum: Long = 1_000_000_00) = env.ledger.createAccount("Naqd", AccountType.CASH, "UZS", sum, true, null)
    private suspend fun person(name: String = "Ali") = env.debts.observePersons().first().first { it.name == name }

    @Test
    fun person_has_one_net_sum_across_directions() = runBlocking {
        val a = cash()
        env.debts.create("Ali", LENT, 300_000_00, "UZS", a, today, null, "")
        env.debts.create("ali", BORROWED, 100_000_00, "UZS", a, today, null, "")
        assertEquals(200_000_00L, person().netMinor)
        assertEquals(800_000_00L, env.ledger.balanceOf(a))
        env.debts.settle(person().personId, LENT, 200_000_00, "UZS", a, today, "")
        assertEquals(0L, person().netMinor)
        assertEquals(1_000_000_00L, env.ledger.balanceOf(a))
    }

    @Test
    fun overpayment_turns_into_my_debt_and_is_one_entry() = runBlocking {
        val a = cash()
        env.debts.create("Ali", LENT, 50_000_00, "UZS", a, today.minusDays(3), null, "")
        env.debts.create("Ali", LENT, 30_000_00, "UZS", a, today.minusDays(2), null, "")
        val ids = env.debts.settle(person().personId, LENT, 100_000_00, "UZS", a, today, "")
        assertEquals(-20_000_00L, person().netMinor)
        assertEquals(3, person().entries.size)
        assertEquals(-100_000_00L, person().entries.first().signedMinor)
        // o'chirish hammasini (pulni ham) qaytaradi, «Qaytarish» esa yana tiklaydi
        env.debts.setVoided(ids, true)
        assertEquals(80_000_00L, person().netMinor)
        assertEquals(920_000_00L, env.ledger.balanceOf(a))
        env.debts.setVoided(ids, false)
        assertEquals(-20_000_00L, person().netMinor)
        assertEquals(1_020_000_00L, env.ledger.balanceOf(a))
    }

    @Test
    fun deleting_the_loan_keeps_repayment_history_consistent() = runBlocking {
        val loan = env.debts.create("Ali", LENT, 100_00, "UZS", null, today, null, "")
        env.debts.settle(person().personId, LENT, 40_00, "UZS", null, today, "")
        env.debts.setVoided(loan, true)
        assertEquals(-40_00L, person().netMinor)
        env.debts.setVoided(loan, false)
        assertEquals(60_00L, person().netMinor)
        assertEquals(1, env.debts.forgive(person().personId, "UZS", "").size)
        assertEquals(0L, person().netMinor)
    }

    @Test
    fun due_date_marks_overdue_until_paid() = runBlocking {
        env.debts.create("Ali", LENT, 100_00, "UZS", null, today.minusDays(20), today.minusDays(5), "")
        assertTrue(person().overdue)
        env.debts.settle(person().personId, LENT, 100_00, "UZS", null, today, "")
        assertNull(person().due)
        env.debts.create("Ali", LENT, 10_00, "UZS", null, today, null, "")
        env.debts.setDue(person().personId, "UZS", today.plusDays(7))
        assertEquals(today.plusDays(7), person().due)
    }

    @Test
    fun editing_keeps_single_entry_and_balance() = runBlocking {
        env.seed()
        val a = cash()
        val food = env.ledger.categoryByKey("food")?.id
        val id = env.ledger.record(TxType.EXPENSE, a, 25_000_00, food)
        val id2 = env.ledger.replace(id, TxType.EXPENSE, a, 35_000_00, food, today, "non")
        assertEquals(965_000_00L, env.ledger.balanceOf(a))
        assertEquals(listOf(id2), env.ledger.observeTxList(today, today).first().filter { it.type == "EXPENSE" }.map { it.id })
        // «Qaytarish»: yangisi bekor, eskisi tiklanadi
        env.ledger.void(id2, "undo"); env.ledger.unvoid(id)
        assertEquals(975_000_00L, env.ledger.balanceOf(a))
    }

    @Test
    fun actual_money_writes_difference_as_spending() = runBlocking {
        val a = cash()
        env.ledger.setActual(a, 940_000_00, true, "farq")
        assertEquals(940_000_00L, env.ledger.balanceOf(a))
        assertEquals(60_000_00L, env.ledger.observeExpense(today, today).first().single().total)
        env.ledger.setActual(a, 950_000_00, true, "farq")
        assertEquals(950_000_00L, env.ledger.balanceOf(a))
        assertEquals(60_000_00L, env.ledger.observeExpense(today, today).first().single().total)
        assertNull(env.ledger.setActual(a, 950_000_00, true, "farq"))
    }

    @Test
    fun migration_1_to_2_keeps_debts() {
        migration.createDatabase("m.db", 1).apply {
            execSQL("INSERT INTO people(id,uuid,name,note,createdAtMs) VALUES(1,'p','Ali','',0)")
            execSQL("INSERT INTO debts(id,uuid,personId,direction,principalMinor,currency,createdLocalDate,note,createdAtMs) VALUES(1,'d',1,'LENT',5000,'UZS','2026-10-10','',0)")
            execSQL("INSERT INTO debt_events(id,uuid,debtId,type,amountMinor,localDate,note,atMs) VALUES(1,'e',1,'CREATE',5000,'2026-10-10','',0)")
            close()
        }
        migration.runMigrationsAndValidate("m.db", 2, true, *LifeOsDatabase.MIGRATIONS).query("SELECT amountMinor, voided, groupId FROM debt_events").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(5000L, c.getLong(0)); assertEquals(0, c.getInt(1)); assertTrue(c.isNull(2))
        }
    }

    @Test
    fun old_backup_rows_without_new_columns_still_load() = runBlocking {
        env.debts.create("Ali", LENT, 50_00, "UZS", null, today, null, "")
        env.db.openHelper.writableDatabase.insert("debt_events", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
            put("uuid", "x"); put("debtId", 1L); put("type", "REPAYMENT"); put("amountMinor", 20_00L); put("localDate", "2026-12-23"); put("note", ""); put("atMs", 1L)
        })
        assertEquals(30_00L, person().netMinor)
    }

    private fun debitumZip(decimals: Int?): ByteArray {
        val f = File.createTempFile("deb", ".db")
        SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            db.execSQL("CREATE TABLE person (id_person INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT, note TEXT, linked_contact_uri TEXT)")
            db.execSQL("CREATE TABLE txn (id_transaction INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, amount INTEGER NOT NULL, id_person INTEGER NOT NULL, description TEXT, is_monetary INTEGER NOT NULL, timestamp INTEGER, timestamp_returned INTEGER, has_images INTEGER NOT NULL)")
            db.execSQL("INSERT INTO person(name) VALUES('Sardor'),('Olim')")
            val ms = 1_790_000_000_000L
            // Debitum: musbat - men qarzdorman, manfiy - menga qarzdor
            db.execSQL("INSERT INTO txn(amount,id_person,description,is_monetary,timestamp,has_images) VALUES(-150000,1,'telefon',1,$ms,0),(50000,1,'',1,$ms,0),(50000,1,'',1,$ms,0),(70000,2,NULL,1,$ms,0),(1,2,'kitob',0,$ms,0)")
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("debitum.db")); z.write(f.readBytes()); z.closeEntry()
            if (decimals != null) {
                z.putNextEntry(ZipEntry("debitum-preferences.xml"))
                z.write("<?xml version=\"1.0\"?><properties><entry key=\"decimals\">$decimals</entry></properties>".toByteArray()); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun debitum_import_keeps_signs_and_is_idempotent() = runBlocking {
        val a = cash()
        val r = DebitumImport.read(env.context, debitumZip(0).inputStream(), "UZS")
        assertEquals(1, r.items)
        assertEquals(4, env.debts.import(r.rows, "UZS"))
        assertEquals(50_000_00L, person("Sardor").netMinor)
        assertEquals(-70_000_00L, person("Olim").netMinor)
        assertEquals(0, env.debts.import(r.rows, "UZS"))
        assertEquals(1_000_000_00L, env.ledger.balanceOf(a))
        // sozlamasiz eski zaxirada 2 xona kasr
        assertEquals(1500_00L, DebitumImport.read(env.context, debitumZip(null).inputStream(), "UZS").rows.first().signedMinor)
        assertTrue(runCatching { DebitumImport.read(env.context, "abc".byteInputStream(), "UZS") }.exceptionOrNull() is BackupException.Corrupt)
    }

    @Test
    fun auto_backup_restores() = runBlocking {
        val a = cash()
        val m = BackupManager(env.context, env.db)
        assertTrue(m.autoBackup())
        assertTrue(!m.autoBackup())
        env.ledger.record(TxType.EXPENSE, a, 500_00, null)
        m.restoreReplace(m.validate(m.autoBackups().first().readBytes(), null))
        assertEquals(1_000_000_00L, env.ledger.balanceOf(a))
    }

    @Test
    fun keypad_builds_amounts() {
        fun type(vararg k: String) = k.fold("") { t, x -> AmountKeys.press(t, x) }
        assertEquals("25000", type("2", "5", "000"))
        assertEquals("0", type("000", "0"))
        assertEquals("5", type("0", "5"))
        assertEquals("25000+3000", type("+", "2", "5", "000", "+", "+", "3", "000"))
        assertEquals("1,5", type("1", ",", ",", "5"))
        assertEquals("2", type("2", "5", AmountKeys.BACK))
        assertEquals("1 250 000 + 3 000", AmountKeys.pretty("1250000+3000"))
    }

    @Test
    fun release_json_is_validated() {
        val sha = "a".repeat(64)
        assertEquals(120, Release.parse("""{"versionCode":120,"versionName":"2.0.120","sha256":"$sha","size":10,"notes":"x"}""")?.versionCode)
        assertNull(Release.parse("""{"versionCode":120,"versionName":"2","sha256":"zz"}"""))
        assertNull(Release.parse("<html>"))
    }

    @Test
    fun dates_are_human() {
        val d = LocalDate.parse("2026-12-23")
        assertEquals("5-yanvar 2027", uz.lifeos.app.core.ui.DateText.exact(env.context, LocalDate.parse("2027-01-05"), d))
    }
}
