package uz.lifeos.app.data.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.util.Base64
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import uz.lifeos.app.BuildConfig
import uz.lifeos.app.data.db.LifeOsDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupInfo(
    val formatVersion: Int,
    val dbSchemaVersion: Int,
    val createdAtMs: Long,
    val appVersionName: String,
    val rowCounts: Map<String, Int>,
)

sealed class BackupException(code: String) : Exception(code) {
    class Corrupt(val detail: String) : BackupException("corrupt")
    class FutureFormat(val version: Int) : BackupException("future_format")
    class NeedsPassword : BackupException("needs_password")
    class WrongPassword : BackupException("wrong_password")
    class TooLarge : BackupException("too_large")
}

/**
 * `.lifeosbak` (ZIP): manifest.json + data/<jadval>.ndjson + checksums.sha256 (20-bo'lim).
 * Eksport bitta DB tranzaksiyasi ichida (izchil snapshot). Tiklash: avval to'liq validatsiya (hech narsa yozmasdan),
 * so'ng pre-restore nusxa va bitta atomik tranzaksiyada almashtirish.
 * @see REQ-BAK-01..05
 */
class BackupManager(private val context: Context, private val db: LifeOsDatabase) {

    companion object {
        const val FORMAT_VERSION = 1
        private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
        private const val MAX_ENTRY_BYTES = 256L * 1024 * 1024
    }

    // ---------------- eksport ----------------

    suspend fun createBackupBytes(): ByteArray {
        val tables = LinkedHashMap<String, ByteArray>()
        val counts = LinkedHashMap<String, Int>()
        db.withTransaction {
            val sdb = db.openHelper.writableDatabase
            for (table in LifeOsDatabase.TABLES_IN_ORDER) {
                val bos = ByteArrayOutputStream()
                var n = 0
                sdb.query("SELECT * FROM `$table` ORDER BY rowid").use { c ->
                    while (c.moveToNext()) {
                        bos.write(rowToJson(c).toString().toByteArray(Charsets.UTF_8))
                        bos.write('\n'.code)
                        n++
                    }
                }
                tables[table] = bos.toByteArray()
                counts[table] = n
            }
        }
        val manifest = JSONObject()
            .put("formatVersion", FORMAT_VERSION)
            .put("appVersionName", BuildConfig.VERSION_NAME)
            .put("appVersionCode", BuildConfig.VERSION_CODE)
            .put("dbSchemaVersion", LifeOsDatabase.VERSION)
            .put("createdAtMs", System.currentTimeMillis())
            .put("deviceSdk", Build.VERSION.SDK_INT)
            .put("encrypted", false)
            .put("tables", JSONObject().apply {
                tables.forEach { (name, bytes) -> put(name, JSONObject().put("rows", counts[name]).put("sha256", sha256(bytes))) }
            })
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            put("manifest.json", manifest.toString(2).toByteArray(Charsets.UTF_8))
            val checksums = StringBuilder()
            tables.forEach { (name, bytes) ->
                val path = "data/$name.ndjson"
                put(path, bytes)
                checksums.append(sha256(bytes)).append("  ").append(path).append('\n')
            }
            put("checksums.sha256", checksums.toString().toByteArray(Charsets.UTF_8))
        }
        return out.toByteArray()
    }

    /** Fayl yozish: shifrlangan yoki ochiq. Chaqiruvchi SAF oqimini beradi. */
    suspend fun writeBackup(out: OutputStream, password: CharArray?) {
        val zip = createBackupBytes()
        if (password != null && password.isNotEmpty()) BackupCrypto.encrypt(zip, password, out) else out.write(zip)
        out.flush()
    }

    private val autoDir get() = File(context.filesDir, "auto_backup").apply { mkdirs() }

    /** O'zi olinadigan nusxa: kuniga bitta, oxirgi 7 tasi turadi. [force] - yangilanishdan oldin. */
    suspend fun autoBackup(force: Boolean = false): Boolean {
        val target = File(autoDir, "lifeos-${java.time.LocalDate.now()}.lifeosbak")
        if (target.exists() && !force) return false
        if (db.ledger().txCount() == 0 && db.debts().debts().isEmpty()) return false
        val tmp = File(autoDir, "tmp").apply { writeBytes(createBackupBytes()) }
        if (!tmp.renameTo(target)) return false
        autoBackups().drop(7).forEach { it.delete() }
        return true
    }

    /** Yangisi birinchi. */
    fun autoBackups(): List<File> = autoDir.listFiles()?.filter { it.name.endsWith(".lifeosbak") }?.sortedByDescending { it.name }.orEmpty()

    private fun rowToJson(c: Cursor): JSONObject {
        val o = JSONObject()
        for (i in 0 until c.columnCount) {
            val name = c.getColumnName(i)
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                Cursor.FIELD_TYPE_BLOB -> o.put(name, JSONObject().put("\$b64", Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP)))
                else -> o.put(name, c.getString(i))
            }
        }
        return o
    }

    // ---------------- tiklash ----------------

    /** Parsed, validatsiyadan o'tgan backup (hali hech narsa yozilmagan). */
    class Validated internal constructor(val info: BackupInfo, internal val tables: Map<String, List<JSONObject>>)

    fun readHead(bytes: ByteArray): Boolean = BackupCrypto.isEncrypted(bytes)

    /** To'liq dry-run validatsiya. @see REQ-BAK-02 @see REQ-BAK-03 */
    fun validate(raw: ByteArray, password: CharArray?): Validated {
        val zipBytes = if (BackupCrypto.isEncrypted(raw)) {
            if (password == null || password.isEmpty()) throw BackupException.NeedsPassword()
            try { BackupCrypto.decrypt(raw.inputStream(), password) } catch (e: BackupCrypto.WrongPasswordOrCorrupt) { throw BackupException.WrongPassword() }
        } else raw
        val entries = unzip(zipBytes.inputStream())
        val manifestBytes = entries["manifest.json"] ?: throw BackupException.Corrupt("manifest.json")
        val manifest = try { JSONObject(String(manifestBytes, Charsets.UTF_8)) } catch (e: Exception) { throw BackupException.Corrupt("manifest.json") }
        val format = manifest.optInt("formatVersion", -1)
        if (format < 1) throw BackupException.Corrupt("formatVersion")
        if (format > FORMAT_VERSION) throw BackupException.FutureFormat(format)
        val schema = manifest.optInt("dbSchemaVersion", -1)
        if (schema > LifeOsDatabase.VERSION) throw BackupException.FutureFormat(schema)
        val tablesMeta = manifest.optJSONObject("tables") ?: throw BackupException.Corrupt("tables")
        val parsed = LinkedHashMap<String, List<JSONObject>>()
        val counts = LinkedHashMap<String, Int>()
        for (name in tablesMeta.keys()) {
            if (name !in LifeOsDatabase.TABLES_IN_ORDER) continue // noma'lum jadval — e'tiborsiz (kelajak versiyalar)
            val meta = tablesMeta.getJSONObject(name)
            val bytes = entries["data/$name.ndjson"] ?: throw BackupException.Corrupt("data/$name.ndjson")
            if (sha256(bytes) != meta.optString("sha256")) throw BackupException.Corrupt("sha256 $name")
            val rows = ArrayList<JSONObject>()
            String(bytes, Charsets.UTF_8).lineSequence().forEachIndexed { idx, line ->
                if (line.isNotBlank()) {
                    try { rows.add(JSONObject(line)) } catch (e: Exception) { throw BackupException.Corrupt("$name:${idx + 1}") }
                }
            }
            if (rows.size != meta.optInt("rows", -1)) throw BackupException.Corrupt("rows $name")
            parsed[name] = rows
            counts[name] = rows.size
        }
        verifyIntegrity(parsed)
        val info = BackupInfo(format, schema, manifest.optLong("createdAtMs"), manifest.optString("appVersionName"), counts)
        return Validated(info, parsed)
    }

    /** Ma'lumot yaxlitligi: postinglar mavjud tranzaksiya/hisobga ishora qiladi. */
    private fun verifyIntegrity(t: Map<String, List<JSONObject>>) {
        val txIds = t["transactions"].orEmpty().map { it.optLong("id") }.toHashSet()
        val accIds = t["accounts"].orEmpty().map { it.optLong("id") }.toHashSet()
        t["postings"].orEmpty().forEach { p ->
            if (p.optLong("txId") !in txIds || p.optLong("accountId") !in accIds) throw BackupException.Corrupt("postings fk")
        }
        val debtIds = t["debts"].orEmpty().map { it.optLong("id") }.toHashSet()
        t["debt_events"].orEmpty().forEach { e -> if (e.optLong("debtId") !in debtIds) throw BackupException.Corrupt("debt_events fk") }
    }

    /**
     * Almashtirish rejimi: avval joriy holatning nusxasi `files/pre_restore/` ga, so'ng bitta tranzaksiyada
     * barcha jadvallar tozalanib qayta yoziladi. Xato bo'lsa — to'liq rollback. @see REQ-BAK-04
     */
    suspend fun restoreReplace(v: Validated) {
        val preDir = File(context.filesDir, "pre_restore").apply { mkdirs() }
        File(preDir, "pre-restore-${System.currentTimeMillis()}.lifeosbak").writeBytes(createBackupBytes())
        preDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }

        val marker = File(context.filesDir, "restore_in_progress")
        marker.writeText(System.currentTimeMillis().toString())
        try {
            db.withTransaction {
                val sdb = db.openHelper.writableDatabase
                sdb.execSQL("PRAGMA defer_foreign_keys = ON")
                for (table in LifeOsDatabase.TABLES_IN_ORDER.reversed()) sdb.execSQL("DELETE FROM `$table`")
                for (table in LifeOsDatabase.TABLES_IN_ORDER) {
                    val rows = v.tables[table] ?: continue
                    val columns = columnsOf(table)
                    for (row in rows) {
                        val cv = ContentValues()
                        for (col in columns) {
                            if (!row.has(col)) continue
                            when (val value = row.get(col)) {
                                JSONObject.NULL -> cv.putNull(col)
                                is Int -> cv.put(col, value.toLong())
                                is Long -> cv.put(col, value)
                                is Double -> cv.put(col, value)
                                is Boolean -> cv.put(col, if (value) 1L else 0L)
                                is JSONObject -> cv.put(col, Base64.decode(value.optString("\$b64"), Base64.NO_WRAP))
                                is JSONArray -> cv.put(col, value.toString())
                                else -> cv.put(col, value.toString())
                            }
                        }
                        sdb.insert(table, SQLiteDatabase.CONFLICT_ABORT, cv)
                    }
                }
            }
        } finally {
            marker.delete()
        }
    }

    private fun columnsOf(table: String): List<String> {
        val out = ArrayList<String>()
        db.openHelper.writableDatabase.query("PRAGMA table_info(`$table`)").use { c ->
            val idx = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) out.add(c.getString(idx))
        }
        return out
    }

    fun restoreWasInterrupted(): Boolean = File(context.filesDir, "restore_in_progress").exists()
    fun clearInterruptedFlag() { File(context.filesDir, "restore_in_progress").delete() }

    /** Zip-slip va hajm himoyasi bilan ochish. @see REQ-SEC-05 */
    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(input).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    val name = e.name
                    if (name.contains("..") || name.startsWith("/") || name.contains('\\')) throw BackupException.Corrupt("path $name")
                    if (e.isDirectory) continue
                    val bos = ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var entryTotal = 0L
                    while (true) {
                        val n = zis.read(buf)
                        if (n < 0) break
                        entryTotal += n; total += n
                        if (entryTotal > MAX_ENTRY_BYTES || total > MAX_TOTAL_BYTES) throw BackupException.TooLarge()
                        bos.write(buf, 0, n)
                    }
                    out[name] = bos.toByteArray()
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException.Corrupt("zip")
        }
        if (out.isEmpty()) throw BackupException.Corrupt("zip")
        return out
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
}
