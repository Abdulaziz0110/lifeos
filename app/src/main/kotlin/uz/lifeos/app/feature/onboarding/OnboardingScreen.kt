package uz.lifeos.app.feature.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.launch
import uz.lifeos.app.BuildConfig
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountKeys
import uz.lifeos.app.core.ui.Cover
import uz.lifeos.app.core.ui.CoverLabel
import uz.lifeos.app.core.ui.FitText
import uz.lifeos.app.core.ui.Keypad
import uz.lifeos.app.core.ui.LifeType
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.MainButton
import uz.lifeos.app.core.ui.PickChip
import uz.lifeos.app.core.ui.errorRes
import uz.lifeos.app.core.ui.linkColor
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.feature.root.LocalContainer

/** Birinchi ochilish: bitta savol (cho'ntagingizda qancha bor?), keyin bildirishnoma ruxsati. */
@Composable
fun OnboardingScreen() {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val d = LocalDaftar.current
    var ask by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun finish() { scope.launch { c.settings.update { it.copy(onboardingDone = true, seenVersion = BuildConfig.VERSION_CODE) } } }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }

    fun next() {
        scope.launch {
            try {
                if (c.ledger.activeAccounts().isEmpty()) {
                    c.ledger.createAccount(ctx.getString(R.string.default_cash_name), AccountType.CASH, "UZS", parseAmountInput(text.trimEnd('+'), "UZS") ?: 0L, true, null)
                }
                if (Build.VERSION.SDK_INT >= 33) ask = true else finish()
            } catch (e: Exception) { error = ctx.getString(errorRes(e)) }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Cover {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge, color = d.onCover, modifier = Modifier.padding(top = 20.dp))
            Spacer(Modifier.height(16.dp))
            CoverLabel {
                Text(stringResource(if (ask) R.string.onb_notif_title else R.string.onb_how_much), style = MaterialTheme.typography.titleMedium)
                if (!ask) FitText(if (text.isEmpty()) "0" else AmountKeys.pretty(text), LifeType.displayMoney, if (text.isEmpty()) d.labelSoft else MaterialTheme.colorScheme.onSurface, align = TextAlign.End)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (ask) Text(stringResource(R.string.onb_notif_text), style = MaterialTheme.typography.bodyLarge)
            else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val lang = ctx.resources.configuration.locales[0].language
                    listOf("uz" to "O'zbek", "ru" to "Русский", "en" to "English").forEach { (tag, label) ->
                        PickChip(label, lang == tag, { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) })
                    }
                }
                Text(stringResource(R.string.onb_intro), style = MaterialTheme.typography.bodyLarge)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
        }
        Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            if (ask) Column(Modifier.padding(16.dp)) {
                MainButton(stringResource(R.string.allow), { if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth(), R.drawable.ic_bell)
                TextButton(onClick = ::finish, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.later), color = linkColor(), style = MaterialTheme.typography.labelLarge) }
            } else Keypad({ text = AmountKeys.press(text, it) }, decimals = false, saveEnabled = true, saveText = stringResource(R.string.continue_), saveColor = d.button, onSave = ::next)
        }
    }
}
