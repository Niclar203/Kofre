package io.github.niclar203.kofre.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.ArchiveState
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaTypes

/** What is inside an archive, to extract just a part. [onExtract] receives null if everything is wanted. */
@Composable
fun ArchiveScreen(state: ArchiveState, onBack: () -> Unit, onExtract: (Set<String>?) -> Unit, onTest: () -> Unit) {
    var dir by rememberSaveable { mutableStateOf("") }
    var selection by remember(state.file) { mutableStateOf(emptySet<String>()) }
    val rows = remember(state.items, dir) { state.items?.let { Archives.level(it, dir) }.orEmpty() }
    BackHandler(dir.isNotEmpty()) { dir = dir.substringBeforeLast('/', "") }
    BackHandler(selection.isNotEmpty()) { selection = emptySet() }
    Column(Modifier.fillMaxSize()) {
        BackBar(if (dir.isEmpty()) state.file.name else dir.substringAfterLast('/'), { if (dir.isEmpty()) onBack() else dir = dir.substringBeforeLast('/', "") }) {
            IconButton(onTest) { Icon(Icons.Rounded.Verified, stringResource(R.string.archive_test)) }
        }
        when {
            state.problem != null -> EmptyState(Icons.Rounded.ErrorOutline, stringResource(R.string.archive_unreadable), state.problem.text(LocalContext.current))
            state.items == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            else -> {
                // Inside a folder that is already chosen there is nothing loose to mark: it all goes with it.
                val free = rows.filter { !Archives.wanted(it.path, selection) || it.path in selection }.map { it.path }
                val list = rememberLazyListState()
                LazyColumn(Modifier.weight(1f).dragToSelect(list.dragArea(), free, selection) { selection = it }, list, PaddingValues(bottom = 16.dp)) {
                    items(rows, key = { it.path }) { row ->
                        // A chosen folder includes everything inside it, even when entering it.
                        val inherited = Archives.wanted(row.path, selection) && row.path !in selection
                        EntryRow(row, row.path in selection || inherited, !inherited, { selection = if (row.path in selection) selection - row.path else selection + row.path }) {
                            if (row.isDirectory) dir = row.path else if (!inherited) selection = if (row.path in selection) selection - row.path else selection + row.path
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, border = oledBorder()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val chosen = remember(state.items, selection) { state.items.filter { !it.isDirectory && Archives.wanted(it.path, selection.ifEmpty { null }) } }
                        Text(
                            pluralStringResource(R.plurals.elements, chosen.size, chosen.size) + sizeText(chosen.sumOf { it.size.coerceAtLeast(0) }),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        )
                        Button({ onExtract(selection.ifEmpty { null }); selection = emptySet() }) {
                            Text(stringResource(if (selection.isEmpty()) R.string.archive_extract_all else R.string.archive_extract_some))
                        }
                    }
                }
            }
        }
    }
}

private fun sizeText(bytes: Long) = if (bytes > 0) " · " + Format.size(bytes) else ""

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(row: Archives.Row, checked: Boolean, enabled: Boolean, onToggle: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick)
            .then(if (enabled) Modifier.selectableItem(stringResource(R.string.select), onToggle) else Modifier)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val kind = MediaTypes.kindOf(row.name)
        val (back, front) = if (row.isDirectory) MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer else tileColors(kind)
        Box(Modifier.size(44.dp).clip(corner(8.dp)).background(back, RoundedCornerShape(0.dp)), Alignment.Center) { Icon(kindIcon(kind, row.isDirectory), null, Modifier.size(24.dp), tint = front) }
        Column(Modifier.weight(1f)) {
            Text(row.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = if (row.isDirectory) pluralStringResource(R.plurals.elements, row.count, row.count) + sizeText(row.size) else sizeText(row.size).removePrefix(" · ")
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val label = stringResource(R.string.select) + " " + row.name
        Checkbox(checked, { onToggle() }, Modifier.semantics { contentDescription = label }, enabled = enabled)
    }
}
