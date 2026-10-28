package uz.lifeos.app.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import uz.lifeos.app.BuildConfig
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.data.repo.ThemeMode
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.work.Notifications
import uz.lifeos.engine.money.Currencies
import uz.lifeos.engine.money.MoneyFormat

/** Sozlamalar (S54). */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by c.settings.settings.collectAsStateWithLifecycle(AppSettings())
    fun update(block: (AppSettings) -> AppSettings) { scope.launch { c.settings.update(block) } }

    val langs = listOf("" to R.string.lang_system, "uz" to R.string.lang_uz, "ru" to R.string.lang_ru, "en" to R.string.lang_en)
    val currentLang = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-').substringBefore(',')

    ScreenScaffold(stringResource(R.string.settings), onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = stringResource(R.string.appearance)) {
                ChoiceDropdown(stringResource(R.string.language), langs, langs.firstOrNull { it.first == currentLang } ?: langs.first(),
                    { ctx.getString(it.second) }, { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it.first)) })
                ChoiceDropdown(stringResource(R.string.theme), ThemeMode.entries, s.theme, { themeLabel(ctx, it) }, { m -> update { it.copy(theme = m) } })
                ChoiceDropdown(stringResource(R.string.base_currency), Currencies.all.map { it.code }, s.baseCurrency, { it }, { cur -> update { it.copy(baseCurrency = cur) } })
            }
            SectionCard(title = stringResource(R.string.privacy)) {
                SwitchRow(stringResource(R.string.secure_screen), stringResource(R.string.secure_screen_sub), s.secureScreen) { v -> update { it.copy(secureScreen = v) } }
                SwitchRow(stringResource(R.string.hide_amounts), stringResource(R.string.hide_amounts_sub), s.hideAmounts) { v -> update { it.copy(hideAmounts = v) } }
                Text(stringResource(R.string.no_network_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionCard(title = stringResource(R.string.money_settings)) {
                var reserveText by remember(s.baseCurrency) {
                    mutableStateOf(if (s.reserveMinor == 0L) "" else MoneyFormat.plain(s.reserveMinor, s.baseCurrency))
                }
                AmountField(reserveText, { t ->
                    reserveText = t
                    val v = if (t.isBlank()) 0L else parseAmountInput(t, s.baseCurrency)
                    if (v != null && v >= 0) update { it.copy(reserveMinor = v) }
                }, stringResource(R.string.reserve), supporting = stringResource(R.string.reserve_sub))
            }
            SectionCard(title = stringResource(R.string.notifications)) {
                SwitchRow(stringResource(R.string.ongoing_notif), stringResource(R.string.ongoing_notif_sub), s.ongoingNotification) { v ->
                    update { it.copy(ongoingNotification = v) }
                    scope.launch { Notifications.refreshOngoing(ctx, c) }
                }
                Text(stringResource(if (Notifications.canPost(ctx)) R.string.notif_enabled else R.string.notif_disabled), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { openNotificationSettings(ctx) }) { Text(stringResource(R.string.open_notification_settings)) }
            }
            SectionCard(title = stringResource(R.string.battery_title)) {
                Text(stringResource(R.string.battery_text, Build.MANUFACTURER), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { openAppDetails(ctx) }) { Text(stringResource(R.string.open_app_settings)) }
            }
            SectionCard(title = stringResource(R.string.about)) {
                Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.GIT_SHA), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun themeLabel(ctx: Context, m: ThemeMode) = ctx.getString(
    when (m) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }
)

private fun openNotificationSettings(ctx: Context) {
    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { openAppDetails(ctx) }
}

/** OEM batareya sozlamalari turlicha — har doim mavjud bo'lgan "Ilova ma'lumotlari" sahifasini ochamiz (14.3). */
private fun openAppDetails(ctx: Context) {
    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { }
}
