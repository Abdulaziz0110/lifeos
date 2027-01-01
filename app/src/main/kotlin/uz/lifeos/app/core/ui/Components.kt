package uz.lifeos.app.core.ui

import androidx.compose.foundation.layout.defaultMinSize
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** Pul matni. So'm belgisi yozilmaydi (asosiy pul), boshqa valyutada belgisi turadi. */
@Composable
fun formatMoney(minor: Long, currency: String, showPlus: Boolean = false): String {
    val symbol = if (currency == "UZS") null else currencySymbol(currency)
    if (LocalHideAmounts.current) return "••••" + (symbol?.let { " $it" } ?: "")
    return MoneyFormat.format(minor, currency, symbol, showPlus = showPlus)
}

/** Pul qiymati: belgi (+/−) va rang; TalkBack uchun to'liq o'qiladi. */
@Composable
fun MoneyText(
    minor: Long,
    currency: String,
    modifier: Modifier = Modifier,
    colored: Boolean = false,
    showPlus: Boolean = false,
    style: TextStyle = LifeType.amount,
    color: Color? = null,
) {
    val fin = LocalFinanceColors.current
    val c = color ?: when {
        !colored -> MaterialTheme.colorScheme.onSurface
        minor > 0 -> fin.income
        minor < 0 -> fin.expense
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(formatMoney(minor, currency, showPlus), modifier = modifier, style = style, color = c, maxLines = 1, softWrap = false, textAlign = TextAlign.End)
}

/** Katta son: sig'masa kesilmaydi, kichrayadi. */
@Composable
fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start, minSp: Int = 16) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val max = constraints.maxWidth
        val fitted = remember(text, max, style) {
            var size = style.fontSize.value
            while (size > minSp && measurer.measure(text, style.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width > max) size -= 1f
            size
        }
        Text(text, style = style.copy(fontSize = fitted.sp, lineHeight = (fitted * 1.2f).sp), color = color, maxLines = 1, softWrap = false,
            textAlign = align, modifier = Modifier.fillMaxWidth())
    }
}

/** Yashil muqova: har ekranning tepasi, holat qatori ostidan boshlanadi. */
@Composable
fun Cover(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val d = LocalDaftar.current
    Column(modifier.fillMaxWidth().background(d.cover).statusBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp), content = content)
}

/** Muqovadagi oq yorliq: asosiy son shu yerga "yozib qo'yilgan". */
@Composable
fun CoverLabel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val d = LocalDaftar.current
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(d.label)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .drawBehind {
                val x = 14.dp.toPx()
                drawLine(d.margin, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            }
            .padding(start = 28.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        content = content,
    )
}

/** Yorliqdagi chiziq. */
@Composable
fun RuleLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalDaftar.current.rule))
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    action: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null || action != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title ?: "", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                action?.invoke()
            }
        }
        content()
    }
}

/** Bo'lim sarlavhasi (kartasiz). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action, color = linkColor()) }
    }
}

/** Havola rangidagi matn: qorong'i mavzuda ham o'qiladi. */
@Composable
fun linkColor(): Color = LocalFinanceColors.current.receivable

@Composable
fun EmptyState(@StringRes text: Int, @StringRes cta: Int? = null, onCta: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (cta != null && onCta != null) MainButton(stringResource(cta), onClick = onCta, modifier = Modifier.width(240.dp))
    }
}

/** Asosiy tugma: 54 dp, bosilganda sal kichrayadi. */
@Composable
fun MainButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null,
    container: Color = LocalDaftar.current.button, content: Color = Color.White, enabled: Boolean = true,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    val bg = if (enabled) container else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (enabled) content else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.defaultMinSize(minHeight = 54.dp).clip(MaterialTheme.shapes.medium).background(bg)
            .clickable(interactionSource = src, indication = ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Belgisi tepada turadigan tugma: uchtasi yonma-yon sig'adi. */
@Composable
fun StackButton(text: String, @DrawableRes icon: Int, container: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    Column(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.heightIn(min = 66.dp).clip(MaterialTheme.shapes.medium).background(container)
            .clickable(interactionSource = src, indication = ripple(), role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, softWrap = false)
    }
}

/** Ikkinchi darajali tugma: oq qog'ozda chiziqli. */
@Composable
fun PlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, color: Color = MaterialTheme.colorScheme.onSurface) {
    MainButton(text, onClick, modifier.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium), icon,
        container = MaterialTheme.colorScheme.surfaceContainerLow, content = color)
}

/** Bo'linma tanlagich. [onCover] - yashil muqova ustida turganda. */
@Composable
fun <T> SegmentBar(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, onCover: Boolean = false) {
    val d = LocalDaftar.current
    val track = if (onCover) d.coverDeep else MaterialTheme.colorScheme.surfaceVariant
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(track).padding(3.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(MaterialTheme.shapes.small)
                    .background(if (on) d.label else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onSelect(o) }.padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    color = when { on -> MaterialTheme.colorScheme.onSurface; onCover -> d.onCoverSoft; else -> MaterialTheme.colorScheme.onSurfaceVariant })
            }
        }
    }
}

/** Tanlanadigan kichik tugma (hisob, sana, odam). */
@Composable
fun PickChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    val scheme = MaterialTheme.colorScheme
    val fg = if (selected) Color.White else scheme.onSurface
    Row(
        modifier.heightIn(min = 44.dp).clip(MaterialTheme.shapes.small).background(if (selected) LocalDaftar.current.button else scheme.surfaceContainerLow)
            .border(1.dp, if (selected) LocalDaftar.current.button else scheme.outlineVariant, MaterialTheme.shapes.small)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

@Composable
fun ColorDot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

/** Bo'lim belgisi: o'z rangidagi kvadratcha. */
@Composable
fun CategoryBadge(systemKey: String?, colorHex: String?, size: Int = 42, selected: Boolean = false) {
    val base = colorHex?.let { parseHex(it) } ?: Color(0xFF6B7480)
    val shape = RoundedCornerShape((size / 5).dp)
    Box(Modifier.size(size.dp).clip(shape).background(if (selected) Color.White else base), contentAlignment = Alignment.Center) {
        Icon(painterResource(categoryIcon(systemKey)), null, tint = if (selected) base else Color.White, modifier = Modifier.size((size * 0.56f).dp))
    }
}

@DrawableRes
fun categoryIcon(key: String?): Int = when (key) {
    "food" -> R.drawable.ic_c_food
    "transport" -> R.drawable.ic_c_transport
    "housing" -> R.drawable.ic_c_housing
    "communication" -> R.drawable.ic_c_communication
    "clothes" -> R.drawable.ic_c_clothes
    "health" -> R.drawable.ic_c_health
    "education" -> R.drawable.ic_c_education
    "leisure" -> R.drawable.ic_c_leisure
    "gifts" -> R.drawable.ic_c_gifts
    "work_expenses" -> R.drawable.ic_briefcase
    "taxes" -> R.drawable.ic_c_taxes
    "fees" -> R.drawable.ic_c_fees
    "salary" -> R.drawable.ic_salary
    "bonus" -> R.drawable.ic_star
    "allowance" -> R.drawable.ic_c_allowance
    "side_income" -> R.drawable.ic_coins
    "refund_income" -> R.drawable.ic_c_refund
    "other_expense", "other_income", "adjustment" -> R.drawable.ic_c_other
    else -> R.drawable.ic_c_tag
}

/** Odamning bosh harfi. */
@Composable
fun PersonBadge(name: String, color: Color, size: Int = 44) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleLarge.copy(fontFamily = NumFont), color = color)
    }
}

@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    titleLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(10.dp)); trailing() }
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
        "debt_tx_void" -> R.string.err_debt_tx_void
        "activity_running" -> R.string.err_activity_running
        "already_paid" -> R.string.err_already_paid
        "person_exists" -> R.string.err_person_exists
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
