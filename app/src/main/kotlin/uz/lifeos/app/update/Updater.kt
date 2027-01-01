package uz.lifeos.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import uz.lifeos.app.BuildConfig
import uz.lifeos.app.LifeOsApp
import uz.lifeos.app.data.backup.BackupManager
import uz.lifeos.app.data.repo.SettingsRepository
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** GitHub Release'dagi version.json. */
data class Release(val versionCode: Int, val versionName: String, val sha256: String, val size: Long, val notes: String) {
    companion object {
        fun parse(text: String): Release? = try {
            val o = JSONObject(text)
            Release(o.getInt("versionCode"), o.getString("versionName"), o.getString("sha256").lowercase(), o.optLong("size"), o.optString("notes"))
                .takeIf { it.versionCode > 0 && it.sha256.matches(Regex("[0-9a-f]{64}")) }
        } catch (e: org.json.JSONException) {
            null
        }
    }
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data object Installing : UpdateState
    /** Yangi versiya bor, lekin yuklab yoki o'rnatib bo'lmadi. */
    data class Failed(val offline: Boolean) : UpdateState
}

/**
 * O'zi yangilanish. Internetga faqat shu sinf chiqadi va faqat GitHub Releases'dagi ikki faylni o'qiydi;
 * ilovadagi ma'lumot hech qayerga yuborilmaydi (ArchitectureRulesTest tekshiradi).
 */
class Updater(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val backup: () -> BackupManager,
) {
    private val flow = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> get() = flow
    private var ready: UpdateState.Ready? = null
    private var silentTried = false
    private val dir get() = File(context.cacheDir, "update").apply { mkdirs() }

    /** Ochilganda ko'pi bilan 6 soatda bir marta; [manual] - Sozlamalardagi tugma. */
    fun check(manual: Boolean) {
        val s = flow.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.Ready || s is UpdateState.Installing) return
        scope.launch(Dispatchers.IO) {
            if (!manual && System.currentTimeMillis() - settings.current().updateCheckedAtMs < 6 * 3_600_000L) return@launch
            if (!flow.compareAndSet(s, UpdateState.Checking)) return@launch
            try {
                val release = Release.parse(open("$BASE/version.json").use { it.readText() }) ?: throw java.io.IOException("version.json")
                settings.update { it.copy(updateCheckedAtMs = System.currentTimeMillis()) }
                if (release.versionCode <= BuildConfig.VERSION_CODE) { dir.listFiles()?.forEach { it.delete() }; flow.value = UpdateState.UpToDate }
                else download(release)
            } catch (e: Exception) {
                flow.value = if (manual) UpdateState.Failed(offline = true) else UpdateState.Idle
            }
        }
    }

    private class Conn(val c: HttpURLConnection) : AutoCloseable {
        fun readText() = c.inputStream.bufferedReader().readText()
        override fun close() = c.disconnect()
    }

    private fun open(url: String): Conn {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "LifeOS")
        c.useCaches = false
        if (c.responseCode != 200) { c.disconnect(); throw java.io.IOException("HTTP ${c.responseCode}") }
        return Conn(c)
    }

    private fun download(r: Release) {
        val file = File(dir, "LifeOS-${r.versionCode}.apk")
        if (file.exists() && sha256(file) == r.sha256) { setReady(r, file); return }
        dir.listFiles()?.forEach { it.delete() }
        flow.value = UpdateState.Downloading(r, 0)
        open("$BASE/LifeOS.apk").use { conn ->
            val total = conn.c.contentLengthLong.takeIf { it > 0 } ?: r.size
            conn.c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) flow.value = UpdateState.Downloading(r, (done * 100 / total).toInt().coerceIn(0, 100))
                    }
                }
            }
        }
        if (sha256(file) != r.sha256) { file.delete(); throw java.io.IOException("sha256") }
        setReady(r, file)
    }

    private fun setReady(r: Release, file: File) { UpdateState.Ready(r, file).let { ready = it; flow.value = it } }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Ilova fonga o'tganda: Android 12+ da so'ramasdan o'rnatishga urinadi. */
    fun installInBackground() {
        if (Build.VERSION.SDK_INT < 31 || silentTried || flow.value !is UpdateState.Ready || !canInstall()) return
        silentTried = true
        install(silent = true)
    }

    /** Avval ma'lumotdan nusxa olinadi, keyin o'rnatiladi. */
    fun install(silent: Boolean = false) {
        val s = flow.value as? UpdateState.Ready ?: return
        if (!flow.compareAndSet(s, UpdateState.Installing)) return
        scope.launch(Dispatchers.IO) {
            try {
                backup().autoBackup(force = true)
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setSize(s.file.length())
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("LifeOS.apk", 0, s.file.length()).use { out -> s.file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
                    val intent = Intent(context, InstallReceiver::class.java).putExtra(InstallReceiver.EXTRA_SILENT, silent)
                    // Tizim natijani shu intent'ga qo'shib yuboradi, shuning uchun o'zgaruvchan bo'lishi shart
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
                }
            } catch (e: Exception) {
                flow.value = s
                if (!silent) flow.value = UpdateState.Failed(offline = false)
            }
        }
    }

    internal fun onInstallResult(ok: Boolean, silent: Boolean) {
        if (ok) return
        flow.value = ready?.takeIf { silent && it.file.exists() } ?: UpdateState.Failed(offline = false)
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input -> val b = ByteArray(64 * 1024); while (true) { val n = input.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
    }

    companion object {
        const val BASE = "https://github.com/Abdulaziz0110/lifeos/releases/latest/download"
    }
}

/** O'rnatish natijasi. Tizim baribir tasdiq so'rasa, uning oynasi ochiladi. */
class InstallReceiver : BroadcastReceiver() {
    companion object { const val EXTRA_SILENT = "silent" }

    override fun onReceive(context: Context, intent: Intent) {
        val updater = LifeOsApp.container(context).updater
        val silent = intent.getBooleanExtra(EXTRA_SILENT, false)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                updater.onInstallResult(ok = false, silent = true) // oyna yopilsa, tugma yana chiqsin
                if (!silent && ask != null) context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> updater.onInstallResult(ok = true, silent = silent)
            else -> updater.onInstallResult(ok = false, silent = silent)
        }
    }
}
