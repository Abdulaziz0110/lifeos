package uz.lifeos.app.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.MainButton

/** Bosh ekranda faqat kerak bo'lganda chiqadi: yuklanmoqda yoki o'rnatishga tayyor. */
@Composable
fun UpdateBanner(updater: Updater, modifier: Modifier = Modifier) {
    val s by updater.state.collectAsStateWithLifecycle()
    if (s is UpdateState.Downloading || s is UpdateState.Ready) UpdateCard(s, updater, modifier)
}

@Composable
fun UpdateCard(s: UpdateState, updater: Updater, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (s) {
            is UpdateState.Downloading -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.upd_downloading), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.percent, s.percent), style = MaterialTheme.typography.labelLarge)
                }
                LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp), color = LocalFinanceColors.current.receivable, trackColor = MaterialTheme.colorScheme.surfaceVariant)
            }
            is UpdateState.Ready -> {
                Text(stringResource(R.string.upd_ready, s.release.versionName), style = MaterialTheme.typography.titleSmall)
                if (s.release.notes.isNotBlank()) Text(s.release.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!updater.canInstall()) Text(stringResource(R.string.upd_permission), style = MaterialTheme.typography.bodyMedium)
                MainButton(stringResource(R.string.upd_install), { if (updater.canInstall()) updater.install() else updater.openInstallPermission() }, Modifier.fillMaxWidth(), R.drawable.ic_download)
            }
            UpdateState.Checking -> Text(stringResource(R.string.upd_checking), style = MaterialTheme.typography.bodyLarge)
            UpdateState.UpToDate -> Text(stringResource(R.string.upd_latest), style = MaterialTheme.typography.bodyLarge)
            UpdateState.Installing -> Text(stringResource(R.string.upd_installing), style = MaterialTheme.typography.bodyLarge)
            is UpdateState.Failed -> Text(stringResource(if (s.offline) R.string.upd_offline else R.string.upd_failed), style = MaterialTheme.typography.bodyLarge, color = LocalFinanceColors.current.warning)
            UpdateState.Idle -> Unit
        }
    }
}
