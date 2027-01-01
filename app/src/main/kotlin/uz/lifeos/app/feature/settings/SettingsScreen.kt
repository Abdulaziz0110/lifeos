package uz.lifeos.app.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import uz.lifeos.app.update.UpdateState
import uz.lifeos.app.update.UpdateCard
import uz.lifeos.app.core.ui.PlainButton
import uz.lifeos.app.core.ui.LocalSnack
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.ScreenScaffold
import uz.lifeos.app.core.ui.SectionCard
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.data.repo.ThemeMode
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.app.work.Notifications
import uz.lifeos.engine.money.Currencies

/** Sozlamalar (S54). */
@Composable
fun SettingsScreen(onBack: () -> Unit, onDoctor: () -> Unit) {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = LocalSnack.current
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
            }
            SectionCard(title = stringResource(R.string.notifications)) {
                SwitchRow(stringResource(R.string.ongoing_notif), stringResource(R.string.ongoing_notif_sub), s.ongoingNotification) { v ->
                    update { it.copy(ongoingNotification = v) }
                    scope.launch { Notifications.refreshOngoing(ctx, c) }
                }
                Text(stringResource(if (Notifications.canPost(ctx)) R.string.notif_enabled else R.string.notif_disabled), style = MaterialTheme.typography.bodyMedium)
                PlainButton(stringResource(R.string.open_notification_settings), { openNotificationSettings(ctx) }, Modifier.fillMaxWidth(), R.drawable.ic_bell)
            }
            SectionCard(title = stringResource(R.string.about)) {
                Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyLarge)
                val upd by c.updater.state.collectAsStateWithLifecycle()
                if (upd !is UpdateState.Idle) UpdateCard(upd, c.updater)
                if (upd !is UpdateState.Ready && upd !is UpdateState.Downloading) PlainButton(stringResource(R.string.upd_check), { c.updater.check(manual = true) }, Modifier.fillMaxWidth(), R.drawable.ic_download)
                PlainButton(stringResource(R.string.copy_problem), {
                    scope.launch {
                        val log = c.db.meta().recentDiagnostics().take(5).joinToString("\n\n") { "${it.tag}: ${it.message}\n${it.stack ?: ""}" }
                        val text = "LIFE OS ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA}), Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n\n$log"
                        ctx.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("LIFE OS", text))
                        snack?.show(ctx.getString(R.string.copied))
                    }
                }, Modifier.fillMaxWidth(), R.drawable.ic_copy)
                PlainButton(stringResource(R.string.data_doctor), onDoctor, Modifier.fillMaxWidth(), R.drawable.ic_shield)
                PlainButton(stringResource(R.string.open_app_settings), { openAppDetails(ctx) }, Modifier.fillMaxWidth(), R.drawable.ic_gear)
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
