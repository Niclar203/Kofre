package io.github.niclar203.kofre.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.Operation
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.Incoming
import io.github.niclar203.kofre.core.MediaKind

enum class ShareAction { SAVE, CHOOSE, AUDIO, COMPRESS, VAULT, OPEN_APP }

/** What to do with what another app sent. While copying it shows the progress instead of the options. */
@Composable
fun ShareForm(items: List<Incoming.Item>, operation: Operation?, hasAccess: Boolean, onCancel: () -> Unit, onAction: (ShareAction) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(
            items.singleOrNull()?.name ?: pluralStringResource(R.plurals.elements, items.size, items.size), Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        val size = items.sumOf { it.size.coerceAtLeast(0) }
        if (size > 0) Text(Format.size(size), Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            operation != null -> OperationBar(operation, onCancel)
            !hasAccess -> Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.share_no_access))
                Button({ onAction(ShareAction.OPEN_APP) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_open_app)) }
            }
            else -> {
                Choice(Icons.Rounded.Download, R.string.share_save, R.string.share_save_text) { onAction(ShareAction.SAVE) }
                Choice(Icons.Rounded.FolderOpen, R.string.share_choose, null) { onAction(ShareAction.CHOOSE) }
                if (items.all { it.kind == MediaKind.VIDEO }) {
                    Choice(Icons.Rounded.Audiotrack, R.string.to_audio, null) { onAction(ShareAction.AUDIO) }
                    Choice(Icons.Rounded.Compress, R.string.reduce_size, null) { onAction(ShareAction.COMPRESS) }
                }
                Choice(Icons.Rounded.Lock, R.string.share_vault, R.string.share_vault_text) { onAction(ShareAction.VAULT) }
            }
        }
    }
}

@Composable
private fun Choice(icon: ImageVector, @StringRes title: Int, @StringRes text: Int?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
    Column {
        Text(stringResource(title))
        if (text != null) Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
