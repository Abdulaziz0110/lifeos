package uz.lifeos.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import uz.lifeos.app.data.repo.ImportedDebt
import uz.lifeos.engine.money.Currencies
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipInputStream

/**
 * Debitum (F-Droid, org.ebur.debitum) zaxira faylini o'qish: zip ichida `debitum.db` va `debitum-preferences.xml`.
 * Debitum'da musbat summa - men qarzdorman, bizda teskari, shuning uchun belgi almashtiriladi.
 * Pul bo'lmagan yozuvlar (berilgan buyumlar) o'tkazilmaydi, soni [Result.items] da aytiladi.
 */
object DebitumImport {
    data class Result(val rows: List<ImportedDebt>, val items: Int)

    private const val MAX = 64L * 1024 * 1024

    fun read(context: Context, input: InputStream, currency: String): Result {
        val dir = File(context.cacheDir, "debitum").apply { deleteRecursively(); mkdirs() }
        try {
            val db = File(dir, "debitum.db")
            var decimals = 2
            var total = 0L
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val target = when (e.name) { "debitum.db" -> db; "debitum-preferences.xml" -> File(dir, "prefs.xml"); else -> continue }
                    target.outputStream().use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX) throw BackupException.TooLarge()
                            out.write(buf, 0, n)
                        }
                    }
                }
            }
            if (!db.exists()) throw BackupException.Corrupt("debitum.db")
            File(dir, "prefs.xml").takeIf { it.exists() }?.let { f ->
                Regex("""<entry key="decimals">\s*(\d)\s*</entry>""").find(f.readText())?.let { decimals = it.groupValues[1].toInt() }
            }
            return query(db, decimals, currency)
        } catch (e: android.database.sqlite.SQLiteException) {
            throw BackupException.Corrupt("debitum.db")
        } catch (e: java.io.IOException) {
            throw BackupException.Corrupt("zip")
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun query(file: File, decimals: Int, currency: String): Result {
        val shift = Currencies.of(currency).fractionDigits - decimals
        fun minor(v: Long): Long {
            var r = v
            repeat(Math.abs(shift)) { r = if (shift > 0) Math.multiplyExact(r, 10L) else r / 10 }
            return r
        }
        val zone = ZoneId.systemDefault()
        val rows = ArrayList<ImportedDebt>()
        var items = 0
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("SELECT p.name, t.amount, t.timestamp, t.description, t.is_monetary FROM txn t JOIN person p ON p.id_person = t.id_person ORDER BY t.timestamp, t.id_transaction", null).use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(4) == 0) { items++; continue }
                    val date = if (c.isNull(2)) LocalDate.now() else Instant.ofEpochMilli(c.getLong(2)).atZone(zone).toLocalDate()
                    rows.add(ImportedDebt(c.getString(0) ?: "", -minor(c.getLong(1)), date, c.getString(3) ?: ""))
                }
            }
        }
        return Result(rows, items)
    }
}
