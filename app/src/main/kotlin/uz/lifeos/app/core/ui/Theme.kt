package uz.lifeos.app.core.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import uz.lifeos.app.R
import uz.lifeos.app.data.repo.ThemeMode

/*
 * "Nasiya daftari" qiyofasi: yashil muqova, oq yorliq, sahifadagi qizil hoshiya chizig'i.
 * Ranglar res/values/colors.xml (vidjetlar) bilan bir xil bo'lsin - LookTest tekshiradi.
 */

/** Daftarning o'z ranglari (Material sxemasiga sig'maydiganlari). */
@Immutable
data class Daftar(
    val cover: Color, val coverDeep: Color, val onCover: Color, val onCoverSoft: Color,
    val label: Color, val labelSoft: Color, val rule: Color, val margin: Color,
    /** Asosiy tugma foni (ustida oq yozuv). */
    val button: Color,
)

val LightDaftar = Daftar(
    cover = Color(0xFF17594A), coverDeep = Color(0xFF0F4438), onCover = Color(0xFFFFFFFF), onCoverSoft = Color(0xFFBFD9CF),
    label = Color(0xFFFFFFFF), labelSoft = Color(0xFF50625B), rule = Color(0xFFD5E1DB), margin = Color(0xFFD9493F),
    button = Color(0xFF17594A),
)
val DarkDaftar = Daftar(
    cover = Color(0xFF1B5A4B), coverDeep = Color(0xFF134437), onCover = Color(0xFFFFFFFF), onCoverSoft = Color(0xFFBFD9CF),
    label = Color(0xFF22302B), labelSoft = Color(0xFF9FB1A9), rule = Color(0xFF35463F), margin = Color(0xFFD9655C),
    button = Color(0xFF287A64),
)
val LocalDaftar = staticCompositionLocalOf { LightDaftar }

private val LightColors = lightColorScheme(
    primary = Color(0xFF17594A), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E7DF), onPrimaryContainer = Color(0xFF0B3329),
    secondary = Color(0xFF24529E), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E7DF), onSecondaryContainer = Color(0xFF0B3329),
    tertiary = Color(0xFF24529E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCE6F8), onTertiaryContainer = Color(0xFF10305F),
    error = Color(0xFFBF3027), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE0DD), onErrorContainer = Color(0xFF6A130D),
    background = Color(0xFFF1F5F3), onBackground = Color(0xFF15211D),
    surface = Color(0xFFF1F5F3), onSurface = Color(0xFF15211D),
    surfaceVariant = Color(0xFFE3EBE7), onSurfaceVariant = Color(0xFF50625B),
    outline = Color(0xFF7B8C85), outlineVariant = Color(0xFFD5E1DB),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFE3EBE7),
    inverseSurface = Color(0xFF15211D), inverseOnSurface = Color(0xFFF1F5F3), inversePrimary = Color(0xFF8FD3BC),
    surfaceTint = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6CCBA8), onPrimary = Color(0xFF0B3329),
    primaryContainer = Color(0xFF244A3F), onPrimaryContainer = Color(0xFFD3E7DF),
    secondary = Color(0xFF9DBDF5), onSecondary = Color(0xFF10305F),
    secondaryContainer = Color(0xFF244A3F), onSecondaryContainer = Color(0xFFD3E7DF),
    tertiary = Color(0xFF9DBDF5), onTertiary = Color(0xFF10305F),
    tertiaryContainer = Color(0xFF223554), onTertiaryContainer = Color(0xFFDCE6F8),
    error = Color(0xFFFF9489), onError = Color(0xFF5A0F0A),
    errorContainer = Color(0xFF54211D), onErrorContainer = Color(0xFFFBE0DD),
    background = Color(0xFF101815), onBackground = Color(0xFFE4ECE8),
    surface = Color(0xFF101815), onSurface = Color(0xFFE4ECE8),
    surfaceVariant = Color(0xFF26342F), onSurfaceVariant = Color(0xFF9FB1A9),
    outline = Color(0xFF6F817A), outlineVariant = Color(0xFF2D3C36),
    surfaceContainerLowest = Color(0xFF1A2521), surfaceContainerLow = Color(0xFF1A2521), surfaceContainer = Color(0xFF1A2521),
    surfaceContainerHigh = Color(0xFF1F2B27), surfaceContainerHighest = Color(0xFF26342F),
    inverseSurface = Color(0xFFE4ECE8), inverseOnSurface = Color(0xFF15211D), inversePrimary = Color(0xFF17594A),
    surfaceTint = Color(0xFF1A2521),
)

/** Moliyaviy ranglar. Holat faqat rang bilan emas - belgi va so'z bilan ham bildiriladi. */
@Immutable
data class FinanceColors(
    val income: Color, val expense: Color, val transfer: Color,
    val receivable: Color, val payable: Color, val expected: Color,
    val warning: Color, val success: Color, val info: Color,
)

val LightFinance = FinanceColors(
    income = Color(0xFF0F7355), expense = Color(0xFFBF3027), transfer = Color(0xFF24529E),
    receivable = Color(0xFF0F7355), payable = Color(0xFFBF3027), expected = Color(0xFF50625B),
    warning = Color(0xFF8A5600), success = Color(0xFF0F7355), info = Color(0xFF24529E),
)

val DarkFinance = FinanceColors(
    income = Color(0xFF6CCBA8), expense = Color(0xFFFF9489), transfer = Color(0xFF9DBDF5),
    receivable = Color(0xFF6CCBA8), payable = Color(0xFFFF9489), expected = Color(0xFF9FB1A9),
    warning = Color(0xFFEDB759), success = Color(0xFF6CCBA8), info = Color(0xFF9DBDF5),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinance }

val TextFont = FontFamily(
    Font(R.font.text_regular, FontWeight.Normal), Font(R.font.text_regular, FontWeight.Medium),
    Font(R.font.text_semibold, FontWeight.SemiBold), Font(R.font.text_bold, FontWeight.Bold),
)
val NumFont = FontFamily(Font(R.font.num_semibold, FontWeight.SemiBold), Font(R.font.num_bold, FontWeight.ExtraBold))

/** Bir xil enli raqamlar: ustunlar tekis tushadi. */
private const val TNUM = "tnum"

object LifeType {
    private fun num(size: Int, line: Int, w: FontWeight = FontWeight.SemiBold) =
        TextStyle(fontFamily = NumFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, fontFeatureSettings = TNUM)
    val displayMoney = num(44, 52, FontWeight.ExtraBold)
    val headMoney = num(26, 32, FontWeight.ExtraBold)
    val rowMoney = num(19, 24)
    val amount = num(17, 24)
    val smallMoney = num(14, 18)
    val monoTime = num(16, 22)
    val bigTimer = num(38, 46, FontWeight.ExtraBold)
    val key = num(25, 30)
}

private fun txt(size: Int, line: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = TextFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = w)

private val AppTypography = Typography(
    displayLarge = txt(40, 48, FontWeight.Bold), displayMedium = txt(36, 44, FontWeight.Bold), displaySmall = txt(32, 40, FontWeight.Bold),
    headlineLarge = txt(28, 34, FontWeight.Bold), headlineMedium = txt(26, 32, FontWeight.Bold), headlineSmall = txt(22, 28, FontWeight.Bold),
    titleLarge = txt(21, 27, FontWeight.Bold), titleMedium = txt(18, 24, FontWeight.SemiBold), titleSmall = txt(16, 22, FontWeight.SemiBold),
    bodyLarge = txt(17, 24), bodyMedium = txt(15, 21), bodySmall = txt(14, 19),
    labelLarge = txt(16, 21, FontWeight.SemiBold), labelMedium = txt(14, 18, FontWeight.SemiBold), labelSmall = txt(13, 17),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(18.dp),
)

@Composable
fun LifeOsTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false // tepada doim yashil muqova
            isAppearanceLightNavigationBars = !dark
        }
    }
    // Tor ekranda juda katta yozuv so'zlarni bo'lib yuboradi: o'sish ekran eniga qarab cheklanadi
    val density = LocalDensity.current
    val maxScale = (LocalConfiguration.current.screenWidthDp / 290f).coerceAtLeast(1f)
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(maxScale)),
        LocalFinanceColors provides if (dark) DarkFinance else LightFinance,
        LocalDaftar provides if (dark) DarkDaftar else LightDaftar,
    ) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

/** Faoliyat/kategoriya rangini matndan o'qish. */
fun parseHex(hex: String, fallback: Color = Color(0xFF6B7480)): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: IllegalArgumentException) {
    fallback
}
