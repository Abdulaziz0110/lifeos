package uz.lifeos.app.core.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import uz.lifeos.app.R

/** Summa matnini tugmalar bilan yig'ish (sof mantiq - testlangan). */
object AmountKeys {
    const val BACK = "<"
    const val CLEAR = "C"
    private const val MAX = 40

    fun press(text: String, key: String): String {
        val lastPart = text.substringAfterLast('+')
        return when (key) {
            BACK -> text.dropLast(1)
            CLEAR -> ""
            "+" -> if (text.isEmpty() || text.endsWith('+')) text else "$text+"
            "," -> if (',' in lastPart) text else if (lastPart.isEmpty()) text + "0," else "$text,"
            else -> when {
                text.length + key.length > MAX -> text
                key.all { it == '0' } && (lastPart.isEmpty() || lastPart == "0") -> if (lastPart.isEmpty()) text + "0" else text
                lastPart == "0" -> text.dropLast(1) + key
                lastPart.substringBefore(',').length + key.length > 13 -> text
                else -> text + key
            }
        }
    }

    /** `25000+3000` -> `25 000 + 3 000` */
    fun pretty(text: String): String = text.split('+').joinToString(" + ") { part ->
        val whole = part.substringBefore(',')
        val grouped = whole.reversed().chunked(3).joinToString(" ").reversed()
        if (',' in part) grouped + "," + part.substringAfter(',') else grouped
    }.trimEnd().let { if (text.endsWith('+')) "$it " else it }
}

/** Katta raqamli klaviatura: bosh barmoq yetadigan joyda, «Saqlash» ham shu yerda. */
@Composable
fun Keypad(onKey: (String) -> Unit, decimals: Boolean, saveEnabled: Boolean, saveText: String, saveColor: Color, onSave: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    fun hit(k: String) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onKey(k) }
    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEachIndexed { i, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k -> Key({ hit(k) }) { KeyText(k) } }
                when (i) {
                    0 -> Key({ hit(AmountKeys.BACK) }, soft = true) { KeyIcon(R.drawable.ic_backspace, stringResource(R.string.delete)) }
                    1 -> Key({ hit("+") }, soft = true) { KeyIcon(R.drawable.ic_plus, stringResource(R.string.key_plus)) }
                    else -> Key({ hit(AmountKeys.CLEAR) }, soft = true) { KeyText("C") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key({ hit("0") }) { KeyText("0") }
            if (decimals) Key({ hit(",") }) { KeyText(",") } else Key({ hit("000") }) { KeyText("000") }
            MainButton(saveText, onSave, Modifier.weight(2f).height(keyHeight()), R.drawable.ic_check, container = saveColor, enabled = saveEnabled)
        }
    }
}

/** Past ekranda tugmalar sal pastroq: bo'limlar ham ko'rinib tursin. */
@Composable
private fun keyHeight() = if (LocalConfiguration.current.screenHeightDp < 640) 44.dp else 54.dp

@Composable
private fun RowScope.Key(onClick: () -> Unit, soft: Boolean = false, content: @Composable () -> Unit) {
    Box(
        Modifier.weight(1f).height(keyHeight()).clip(MaterialTheme.shapes.small)
            .background(if (soft) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun KeyText(text: String) = Text(text, style = LifeType.key, color = MaterialTheme.colorScheme.onSurface)

@Composable
private fun KeyIcon(@DrawableRes icon: Int, label: String) =
    Icon(painterResource(icon), label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
