package uz.lifeos.app.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.lifeos.app.data.repo.ThemeMode

/* "Aniq Ko'k-Yashil" (Calm Precision) dizayn tizimi — 7-bo'lim, aniq HEX qiymatlar. */

private val LightColors = lightColorScheme(
    primary = Color(0xFF0F6B6E), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEFF0), onPrimaryContainer = Color(0xFF00353A),
    secondary = Color(0xFF8A5A00), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE3B8), onSecondaryContainer = Color(0xFF2B1A00),
    tertiary = Color(0xFF4F46C8), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE3E0FF), onTertiaryContainer = Color(0xFF14105A),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF14181F),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF14181F),
    surfaceVariant = Color(0xFFEAEDF1), onSurfaceVariant = Color(0xFF4A5361),
    outline = Color(0xFF7A8493), outlineVariant = Color(0xFFD5D9E0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F2F5),
    surfaceContainer = Color(0xFFEAEDF1),
    surfaceContainerHigh = Color(0xFFE2E6EB),
    surfaceContainerHighest = Color(0xFFDADFE5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5FD0D4), onPrimary = Color(0xFF00363A),
    primaryContainer = Color(0xFF004F52), onPrimaryContainer = Color(0xFFB9F0F2),
    secondary = Color(0xFFF2B144), onSecondary = Color(0xFF2B1A00),
    secondaryContainer = Color(0xFF4A3300), onSecondaryContainer = Color(0xFFFFE3B8),
    tertiary = Color(0xFFB8B3FF), onTertiary = Color(0xFF14105A),
    tertiaryContainer = Color(0xFF363090), onTertiaryContainer = Color(0xFFE3E0FF),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1116), onBackground = Color(0xFFE6EAF0),
    surface = Color(0xFF12161C), onSurface = Color(0xFFE6EAF0),
    surfaceVariant = Color(0xFF1C222B), onSurfaceVariant = Color(0xFFA3ACBA),
    outline = Color(0xFF7B8594), outlineVariant = Color(0xFF323B48),
    surfaceContainerLowest = Color(0xFF0B0E12),
    surfaceContainerLow = Color(0xFF171C23),
    surfaceContainer = Color(0xFF1C222B),
    surfaceContainerHigh = Color(0xFF242B36),
    surfaceContainerHighest = Color(0xFF2C3440),
)

/** Moliyaviy semantik ranglar (7.2). Holat faqat rang bilan emas — belgi/matn ham. */
@Immutable
data class FinanceColors(
    val income: Color, val expense: Color, val transfer: Color,
    val receivable: Color, val payable: Color, val expected: Color,
    val warning: Color, val success: Color, val info: Color,
)

val LightFinance = FinanceColors(
    income = Color(0xFF18864A), expense = Color(0xFFC8392F), transfer = Color(0xFF2F63CC),
    receivable = Color(0xFF0E7C86), payable = Color(0xFFA8590F), expected = Color(0xFF6B7480),
    warning = Color(0xFFB26A00), success = Color(0xFF18864A), info = Color(0xFF2F6FDE),
)

val DarkFinance = FinanceColors(
    income = Color(0xFF4CD08A), expense = Color(0xFFFF7B72), transfer = Color(0xFF7FA8FF),
    receivable = Color(0xFF58D0DA), payable = Color(0xFFF0A25C), expected = Color(0xFF98A2B0),
    warning = Color(0xFFF2B144), success = Color(0xFF4CD08A), info = Color(0xFF7FB2FF),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinance }

/** Pul/vaqt raqamlari uchun tabular raqamlar. */
private const val TNUM = "tnum"

object LifeType {
    val displayMoney = TextStyle(fontFamily = FontFamily.Default, fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = TNUM)
    val monoTime = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = TNUM)
    val amount = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = TNUM)
    val bigTimer = TextStyle(fontFamily = FontFamily.Default, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = TNUM)
}

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun LifeOsTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    CompositionLocalProvider(LocalFinanceColors provides if (dark) DarkFinance else LightFinance) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** Faoliyat/kategoriya rangini matndan o'qish. */
fun parseHex(hex: String, fallback: Color = Color(0xFF6B7480)): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: IllegalArgumentException) {
    fallback
}
