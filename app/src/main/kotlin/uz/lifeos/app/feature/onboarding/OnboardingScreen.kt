package uz.lifeos.app.feature.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.launch
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.AmountField
import uz.lifeos.app.core.ui.ChoiceDropdown
import uz.lifeos.app.core.ui.errorRes
import uz.lifeos.app.core.ui.parseAmountInput
import uz.lifeos.app.domain.AccountType
import uz.lifeos.app.feature.root.LocalContainer
import uz.lifeos.engine.money.Currencies

/**
 * Birinchi ishga tushirish (S01, J24): ≤ 4 qadam, istalgan joyda o'tkazib yuborish mumkin.
 * Ruxsatlar kontekstda tushuntiriladi; soxta ma'lumot yaratilmaydi.
 */
@Composable
fun OnboardingScreen() {
    val c = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var currency by rememberSaveable { mutableStateOf("UZS") }
    var accountName by rememberSaveable { mutableStateOf(ctx.getString(R.string.default_cash_name)) }
    var opening by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 3 }

    fun finish() = scope.launch { c.settings.update { it.copy(onboardingDone = true, baseCurrency = currency) } }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        Text(stringResource(R.string.onb_step, step + 1, 4), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (step) {
            0 -> {
                Text(stringResource(R.string.onb_lang_title), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("uz" to "O'zbek", "ru" to "Русский", "en" to "English").forEach { (tag, label) ->
                        FilterChip(selected = false, onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }, label = { Text(label) })
                    }
                }
                Text(stringResource(R.string.onb_intro), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.continue_)) }
            }
            1 -> {
                Text(stringResource(R.string.onb_account_title), style = MaterialTheme.typography.titleLarge)
                ChoiceDropdown(stringResource(R.string.base_currency), Currencies.all.map { it.code }, currency, { it }, { currency = it })
                OutlinedTextField(accountName, { accountName = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(opening, { opening = it }, stringResource(R.string.opening_balance))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = {
                    val minor = if (opening.isBlank()) 0L else parseAmountInput(opening, currency)
                    if (minor == null) { error = ctx.getString(R.string.err_amount_positive); return@Button }
                    scope.launch {
                        try {
                            c.ledger.createAccount(accountName, AccountType.CASH, currency, minor, true, null)
                            error = null
                            step = 2
                        } catch (e: Exception) {
                            error = ctx.getString(errorRes(e))
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.continue_)) }
                TextButton(onClick = { step = 2 }) { Text(stringResource(R.string.later)) }
            }
            2 -> {
                Text(stringResource(R.string.onb_notif_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.onb_notif_text), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else step = 3
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.allow)) }
                TextButton(onClick = { step = 3 }) { Text(stringResource(R.string.later)) }
            }
            else -> {
                Text(stringResource(R.string.onb_done_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.onb_done_text), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.start)) }
            }
        }
        if (step < 3) TextButton(onClick = { finish() }) { Text(stringResource(R.string.skip_all)) }
    }
}
