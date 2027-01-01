package uz.lifeos.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uz.lifeos.app.R

/** Ichki ekranlar karkasi: yashil muqovali sarlavha va orqaga tugmasi. */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CoverBar(title, onBack, actions, Modifier.background(LocalDaftar.current.cover).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp))
        Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) { content(PaddingValues(0.dp)) }
    }
}

/** Muqovadagi sarlavha qatori. */
@Composable
fun CoverBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}, modifier: Modifier = Modifier) {
    val d = LocalDaftar.current
    CompositionLocalProvider(LocalContentColor provides d.onCover) {
        Row(modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), modifier = Modifier.size(24.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = d.onCover, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 12.dp))
            actions()
        }
    }
}

/** Muqova ustidagi matnli tugma. */
@Composable
fun CoverAction(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(text, color = LocalDaftar.current.onCover, style = MaterialTheme.typography.labelLarge) }
}
