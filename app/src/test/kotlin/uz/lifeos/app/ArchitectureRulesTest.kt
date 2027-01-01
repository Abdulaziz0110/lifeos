package uz.lifeos.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Arxitektura va xavfsizlik qoidalari (25.1 oxirgi qator, T14, T29, REQ-SEC-01).
 * Sof JVM: manba fayllarni skanerlaydi.
 */
class ArchitectureRulesTest {
    private val main = File("src/main")
    private val kotlinFiles: List<File> by lazy {
        File(main, "kotlin").walkTopDown().filter { it.extension == "kt" }.toList()
            .also { assertTrue("Manba fayllar topilmadi (ishchi papka: ${File(".").absolutePath})", it.size > 20) }
    }

    @Test
    fun req_sec_01_internet_only_for_updates_and_backup_disabled() {
        val manifest = File(main, "AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:allowBackup=\"false\""))
        listOf("READ_SMS", "READ_CONTACTS", "ACCESS_FINE_LOCATION", "MANAGE_EXTERNAL_STORAGE", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "CAMERA")
            .forEach { assertTrue("$it bo'lmasligi kerak", !manifest.contains("android.permission.$it")) }
        // Internetga faqat yangilovchi chiqadi, faqat o'qiydi va faqat shu loyiha Release'idan
        val net = Regex("""java\.net\.(URL|HttpURLConnection|Socket)|openConnection|okhttp|WebView""")
        assertTrue(kotlinFiles.filter { net.containsMatchIn(it.readText()) }.map { it.name } == listOf("Updater.kt"))
        val updater = kotlinFiles.first { it.name == "Updater.kt" }.readText()
        assertTrue(Regex("https?://[^\"]+").findAll(updater).map { it.value }.toList() == listOf("https://github.com/Abdulaziz0110/lifeos/releases/latest/download"))
        assertTrue("faqat o'qish", !updater.contains("doOutput") && !updater.contains("requestMethod"))
    }

    /** Vidjet ranglari (XML) ilova ranglari (Compose) bilan bir xil bo'lsin. */
    @Test
    fun widget_colors_match_theme() {
        val theme = File(main, "kotlin/uz/lifeos/app/core/ui/Theme.kt").readText()
        listOf("values", "values-night").forEach { dir ->
            Regex("""<color name="widget_\w+">#(\w{6})<""").findAll(File(main, "res/$dir/colors.xml").readText()).forEach {
                assertTrue("$dir ${it.value}", theme.contains("0xFF${it.groupValues[1]}"))
            }
        }
    }

    @Test
    fun t29_domain_does_not_depend_on_android() {
        kotlinFiles.filter { it.path.replace('\\', '/').contains("/uz/lifeos/app/domain/") }.forEach { f ->
            val bad = f.readLines().filter { it.startsWith("import android.") || it.startsWith("import androidx.") }
            assertTrue("${f.name}: $bad", bad.isEmpty())
        }
    }

    @Test
    fun money_is_never_float_or_double_in_entities() {
        val entities = File(main, "kotlin/uz/lifeos/app/data/db/Entities.kt").readText()
        assertTrue("Entity'larda Double/Float bo'lmasin", !Regex(""":\s*(Double|Float)\b""").containsMatchIn(entities))
    }

    @Test
    fun no_hardcoded_ui_text_literals() {
        val literal = Regex("""\bText\(\s*"([^"]*)"""")
        val template = Regex("""\${'$'}\{[^}]*\}|\${'$'}\w+""")
        kotlinFiles.forEach { f ->
            val hits = f.readLines().filter { line ->
                literal.findAll(line).any { m -> m.groupValues[1].replace(template, "").any(Char::isLetter) }
            }
            assertTrue("${f.name}: qattiq yozilgan matn: $hits", hits.isEmpty())
        }
    }

    @Test
    fun no_double_bang_and_no_run_blocking_in_main() {
        kotlinFiles.forEach { f ->
            val lines = f.readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            assertTrue("${f.name}: '!!' taqiqlangan", lines.none { it.contains("!!") })
            assertTrue("${f.name}: runBlocking taqiqlangan", lines.none { it.contains("runBlocking") })
        }
    }

    @Test
    fun i18n_all_locales_have_same_keys() {
        fun keys(folder: String) = Regex("""<string name="([^"]+)"""").findAll(File(main, "res/$folder/strings.xml").readText()).map { it.groupValues[1] }.toSet()
        val uz = keys("values") - "app_name"
        assertTrue("ru: ${uz - keys("values-ru")}", keys("values-ru") == uz)
        assertTrue("en: ${uz - keys("values-en")}", keys("values-en") == uz)
    }
}
