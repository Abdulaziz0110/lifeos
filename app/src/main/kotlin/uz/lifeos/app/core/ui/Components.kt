package uz.lifeos.app.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.domain.AppError
import uz.lifeos.engine.money.Currencies
import uz.lifeos.engine.money.MoneyFormat

/** Global snackbar: xabar + ixtiyoriy "Bekor qilish". */
class Snack(private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val r = host.showSnackbar(message, actionLabel, withDismissAction = actionLabel == null,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

val LocalSnack = staticCompositionLocalOf<Snack?> { null }

/** Summalarni yashirish (Privacy mode). */
val LocalHideAmounts = staticCompositionLocalOf { false }

/** Valyuta belgisi joriy tilda. */
@Composable
fun currencySymbol(code: String): String = when (code) {
    "UZS" -> stringResource(R.string.currency_uzs_symbol)
    else -> Currencies.of(code).symbol
}

@Composable
fun formatMoney(minor: Long, currency: String, showPlus: Boolean = false): String {
    if (LocalHideAmounts.current) return "•••• " + currencySymbol(currency)
    return MoneyFormat.format(minor, currency, currencySymbol(currency), showPlus = showPlus)
}

/** Pul qiymati: belgi (+/−) va rang; TalkBack uchun to'liq o'qiladi. */
@Composable
fun MoneyText(
    minor: Long,
    currency: String,
    modifier: Modifier = Modifier,
    colored: Boolean = false,
    showPlus: Boolean = false,
    style: androidx.compose.ui.text.TextStyle = LifeType.amount,
    color: Color? = null,
) {
    val fin = LocalFinanceColors.current
    val c = color ?: when {
        !colored -> MaterialTheme.colorScheme.onSurface
        minor > 0 -> fin.income
        minor < 0 -> fin.expense
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val text = formatMoney(minor, currency, showPlus)
    Text(text, modifier = modifier.semantics { contentDescription = text }, style = style, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    action: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth().let { if (onClick != null) it.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick) else it },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null || action != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    action?.invoke()
                }
            }
            content()
        }
    }
}

@Composable
fun EmptyState(@StringRes text: Int, @StringRes cta: Int? = null, onCta: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (cta != null && onCta != null) TextButton(onClick = onCta) { Text(stringResource(cta)) }
    }
}

@Composable
fun ColorDot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

val ScreenPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

/** Domain xatosini tushunarli matnga aylantirish (18.5). */
@StringRes
fun errorRes(e: Throwable): Int = when (e) {
    is AppError.Validation -> when (e.code) {
        "amount_positive" -> R.string.err_amount_positive
        "name_empty", "title_empty" -> R.string.err_name_empty
        "transfer_same_account" -> R.string.err_transfer_same
        "transfer_amount_mismatch" -> R.string.err_transfer_amount
        "reason_required" -> R.string.err_reason_required
        "person_required" -> R.string.err_person_required
        "currency_mismatch" -> R.string.err_currency_mismatch
        "account_archived" -> R.string.err_account_archived
        "pay_day_range" -> R.string.err_pay_day
        "last4_invalid" -> R.string.err_last4
        "time_range", "time_future" -> R.string.err_time_range
        else -> R.string.err_generic
    }
    is AppError.Conflict -> when (e.code) {
        "overpayment" -> R.string.err_overpayment
        "debt_tx_void" -> R.string.err_debt_tx_void
        "activity_running" -> R.string.err_activity_running
        "already_paid" -> R.string.err_already_paid
        else -> R.string.err_conflict
    }
    is AppError.NotFound -> R.string.err_not_found
    is ArithmeticException -> R.string.err_too_large
    else -> R.string.err_generic
}

@Composable
fun errorText(e: Throwable): String = stringResource(errorRes(e))

/** Context orqali xatolik matni (ViewModel effektlari uchun). */
@Composable
fun rememberErrorMessage(): (Throwable) -> String {
    val ctx = LocalContext.current
    return { e -> ctx.getString(errorRes(e)) }
}
