package uz.lifeos.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uz.lifeos.app.core.ui.DateText
import uz.lifeos.app.data.Seeder
import uz.lifeos.app.data.db.PresetEntity
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.di.StartupState
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.domain.TxType
import uz.lifeos.app.feature.root.LifeOsRoot
import uz.lifeos.app.widget.MoneyWidgets
import uz.lifeos.engine.debt.DebtDirection
import java.io.File

/**
 * Haqiqiy oynalar ustida yurish: har ekran ochiladi, asosiy amallar bosib bajariladi, natija bazadan tekshiriladi.
 * SHOTS berilsa, rasmlar ham saqlanadi. Ma'lumot - namuna.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [34], qualifiers = "uz-w392dp-h850dp-xxhdpi")
class ShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val clock = FakeClock(0L).also { it.set("2026-12-23T18:20") }
    private val c by lazy { AppContainer(rule.activity.applicationContext, clock) }
    private val out = System.getProperty("shots")?.let { File(it).apply { mkdirs() } }

    private fun shot(name: String) {
        rule.waitForIdle()
        val dir = out ?: return
        // Ochiq oynalar (asosiy + dialog) ustma-ust chiziladi
        val roots = org.robolectric.util.ReflectionHelpers.getField<List<View>>(
            org.robolectric.util.ReflectionHelpers.callStaticMethod(Class.forName("android.view.WindowManagerGlobal"), "getInstance"), "mViews")
        val base = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        roots.filter { it.width > 0 && it.visibility == View.VISIBLE }.forEach { v ->
            if (v !== base) {
                canvas.drawColor(0x66000000)
                canvas.save(); canvas.translate((base.width - v.width) / 2f, if (v.height < base.height) (base.height - v.height) / 2f else 0f)
                v.draw(canvas); canvas.restore()
            } else v.draw(canvas)
        }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun seed(rich: Boolean = true) = runBlocking {
        DateText.today = { clock.today() }
        Seeder.seedIfEmpty(c.context, c.db)
        c.settings.update { it.copy(onboardingDone = true, seenVersion = BuildConfig.VERSION_CODE, monthLimitMinor = if (rich) 2_500_000_00 else 0) }
        if (!rich) return@runBlocking
        val t = clock.today()
        val cash = c.ledger.createAccount("Naqd", AccountType.CASH, "UZS", 900_000_00, true, null)
        val card = c.ledger.createAccount("Karta", AccountType.CARD, "UZS", 1_450_000_00, true, null)
        suspend fun cat(k: String) = c.ledger.categoryByKey(k)?.id
        listOf(Triple("food", 46_000, 0L), Triple("transport", 6_000, 0L), Triple("food", 128_000, 1L), Triple("communication", 65_000, 2L), Triple("leisure", 54_000, 2L),
            Triple("housing", 310_000, 5L), Triple("food", 87_500, 6L), Triple("clothes", 289_000, 9L), Triple("transport", 24_000, 9L), Triple("education", 150_000, 12L), Triple("health", 42_000, 15L), Triple("food", 99_000, 17L), Triple("transport", 18_000, 20L))
            .forEach { (k, v, ago) -> c.ledger.record(TxType.EXPENSE, if (v > 100_000) card else cash, v * 100L, cat(k), t.minusDays(ago), if (k == "food" && ago == 0L) "Non, sut, tuxum" else "") }
        c.ledger.record(TxType.EXPENSE, cash, 720_000_00, cat("food"), t.minusMonths(1).minusDays(2))
        c.ledger.record(TxType.INCOME, cash, 200_000_00, cat("side_income"), t)
        c.debts.create("Sardor", DebtDirection.LENT, 500_000_00, "UZS", cash, t.minusDays(30), t.minusDays(3), "Telefon uchun")
        val s = c.debts.observePersons().first().first()
        c.debts.settle(s.personId, DebtDirection.LENT, 150_000_00, "UZS", cash, t.minusDays(8), "")
        c.debts.create("Otabek aka", DebtDirection.BORROWED, 320_000_00, "UZS", card, t.minusDays(4), t.plusDays(9), "")
        c.debts.create("Dilshod", DebtDirection.LENT, 75_000_00, "UZS", null, t.minusDays(1), null, "Tushlik")
        c.debts.create("Muhammadaminxon Abdurahmonov", DebtDirection.LENT, 12_450_000_00, "UZS", null, t.minusDays(60), null, "")
        c.db.meta().insertPreset(PresetEntity(name = "Avtobus", type = "EXPENSE", amountMinor = 2_000_00, currency = "UZS", accountId = cash, categoryId = cat("transport")))
        c.db.meta().insertPreset(PresetEntity(name = "Tushlik", type = "EXPENSE", amountMinor = 30_000_00, currency = "UZS", accountId = cash, categoryId = cat("food")))
    }

    private fun start(rich: Boolean = true) {
        seed(rich)
        c.startup.value = StartupState.READY
        rule.setContent { LifeOsRoot(c, false) }
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Cho'ntagimda").fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(400)
    }

    private fun tap(text: String, last: Boolean = false) {
        rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text).let { if (last) it.onLast() else it.onFirst() }.performClick()
        rule.waitForIdle(); Thread.sleep(250); rule.waitForIdle()
    }

    private fun go(route: String, name: String) {
        rule.runOnIdle { c.openRoute.value = route }
        rule.waitForIdle(); Thread.sleep(500); shot(name)
    }

    private fun waitText(t: String) = try {
        rule.waitUntil(20_000) { rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) { shot("xato_$t".filter { it.isLetterOrDigit() || it == '_' }); throw e }

    @Test
    fun walk_light() {
        start(); waitText("Haqqim"); shot("01_home")
        tap("Sarf"); waitText("Jami sarf"); shot("02_spend")
        tap("Qarz", last = true); waitText("Sardor"); shot("03_debts")
        tap("Sardor"); waitText("Menga qaytardi"); shot("04_person")
        // qarz qaytarish: ism va qoldiq o'zi tanlanadi
        val before = runBlocking { c.ledger.observeAccounts().first().sumOf { it.balanceMinor } }
        tap("Menga qaytardi"); waitText("Saqlash"); shot("05_repay_empty")
        listOf("1", "0", "0", "000").forEach { tap(it, last = true) }
        shot("06_repay"); tap("Saqlash"); waitText("Saqlandi"); shot("07_person_after")
        runBlocking {
            assertEquals(250_000_00L, c.debts.observePersons().first().first { it.name == "Sardor" }.netMinor)
            assertEquals(before + 100_000_00L, c.ledger.observeAccounts().first().sumOf { it.balanceMinor })
        }
        go("more", "08_more"); go("accounts", "09_accounts"); go("salary", "10_salary"); go("time", "11_time"); go("plan", "12_plan")
        go("presets", "13_presets"); go("formulas", "14_formulas"); go("backup", "15_backup"); go("settings", "16_settings"); go("doctor", "17_doctor")
        go("entry?mode=SPEND&person=&edit=0", "18_entry")
        listOf("4", "5", "000").forEach { tap(it, last = true) }
        tap("Transport"); shot("19_entry_filled"); tap("Saqlash"); waitText("Saqlandi")
        val rows = runBlocking { c.ledger.observeTxList(clock.today(), clock.today()).first() }
        assertTrue(rows.any { it.firstAmount == -45_000_00L && it.categoryKey == "transport" })
        go("entry?mode=TRANSFER&person=&edit=0", "20_transfer"); go("entry?mode=GAVE&person=&edit=0", "21_lend")
        go("entry?mode=SPEND&person=&edit=${rows.first { it.firstAmount == -45_000_00L }.id}", "22_edit")
    }

    @Test
    fun category_opens_its_records() {
        start(); waitText("Haqqim")
        tap("Oziq-ovqat"); waitText("Jami sarf")
        // tanlangan bo'limning yozuvlari pastda: ro'yxatni oxirigacha suramiz
        rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(durationMillis = 300) }
        waitText("Hammasini ko'rsatish"); shot("31_category")
        assertTrue(rule.onAllNodesWithText("Kiyim").fetchSemanticsNodes().size <= 1)
    }

    @Test
    @Config(qualifiers = "uz-w392dp-h850dp-night-xxhdpi")
    fun walk_dark() {
        start(); waitText("Haqqim"); shot("40_dark_home")
        go("spend?cat=0", "41_dark_spend"); go("debts?f=", "42_dark_debts"); go("person/1", "43_dark_person"); go("entry?mode=SPEND&person=&edit=0", "44_dark_entry"); go("settings", "45_dark_settings"); go("time", "46_dark_time"); go("salary", "47_dark_salary")
    }

    @Test
    @Config(qualifiers = "uz-w320dp-h568dp-xhdpi")
    fun small_big_font() {
        RuntimeEnvironment.setFontScale(1.3f)
        start(); waitText("Haqqim"); shot("50_small_home")
        go("spend?cat=0", "51_small_spend"); go("debts?f=", "52_small_debts"); go("person/4", "53_small_person"); go("entry?mode=SPEND&person=&edit=0", "54_small_entry"); go("entry?mode=GAVE&person=&edit=0", "55_small_lend")
    }

    @Test
    fun empty_and_onboarding() {
        start(rich = false); waitText("Haqqim"); shot("60_empty_home"); go("debts?f=", "61_empty_debts"); go("spend?cat=0", "62_empty_spend")
        runBlocking { c.settings.update { it.copy(onboardingDone = false) } }
        waitText("Davom etish"); shot("63_onboarding")
        listOf("2", "5", "0", "000").forEach { tap(it, last = true) }
        tap("Davom etish"); waitText("Eslatib turaymi?"); shot("64_onboarding_2")
        assertEquals(250_000_00L, runBlocking { c.ledger.observeAccounts().first().single().balanceMinor })
    }

    private fun widgets(suffix: String) {
        seed()
        val d = runBlocking { MoneyWidgets.load(c) }
        fun draw(name: String, v: RemoteViews, w: Int, h: Int) {
            val ctx = rule.activity; val k = ctx.resources.displayMetrics.density
            val parent = FrameLayout(ctx)
            val view = v.apply(ctx, parent)
            view.measure(View.MeasureSpec.makeMeasureSpec((w * k).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * k).toInt(), View.MeasureSpec.EXACTLY))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); view.draw(Canvas(bmp))
            out?.let { dir -> File(dir, "w_${name}_$suffix.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) } }
        }
        val ctx = rule.activity
        rule.runOnUiThread {
            draw("pocket", MoneyWidgets.pocket(ctx, d, SizeF(280f, 148f)), 340, 160)
            draw("pocket_tight", MoneyWidgets.pocket(ctx, d, SizeF(180f, 98f)), 250, 110)
            draw("pocket_big", MoneyWidgets.pocket(ctx, d, SizeF(280f, 205f)), 340, 250)
            draw("pocket_small", MoneyWidgets.pocket(ctx, d, SizeF(180f, 50f)), 340, 70)
            draw("debts", MoneyWidgets.debts(ctx, d, SizeF(160f, 220f)), 340, 240)
            draw("spend", MoneyWidgets.spend(ctx, d), 165, 165)
            draw("timer", RemoteViews(ctx.packageName, R.layout.widget_timer), 165, 165)
        }
    }

    @Test fun widgets_light() = widgets("light")
    @Test @Config(qualifiers = "uz-w392dp-h850dp-night-xxhdpi") fun widgets_dark() = widgets("dark")
}
