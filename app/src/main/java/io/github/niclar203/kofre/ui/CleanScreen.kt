package io.github.niclar203.kofre.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.ToolsState
import io.github.niclar203.kofre.core.CleanReport
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.SpaceCheck

/** Groups of things that are usually unneeded. [marked]: whether everything comes already chosen when opened; personal things, never. */
private enum class CleanGroup(
    @param:StringRes val title: Int, @param:StringRes val text: Int, val icon: ImageVector, val marked: Boolean, val items: (CleanReport) -> List<FileEntry>,
) {
    UNFINISHED(R.string.clean_unfinished, R.string.clean_unfinished_text, Icons.Rounded.Downloading, true, { it.unfinished }),
    APPS(R.string.clean_apps, R.string.clean_apps_text, Icons.Rounded.Android, true, { it.apps }),
    EMPTY(R.string.clean_empty, R.string.clean_empty_text, Icons.Rounded.FolderOff, true, { it.emptyFolders }),
    SCREENSHOTS(R.string.clean_screenshots, R.string.clean_screenshots_text, Icons.Rounded.Screenshot, false, { it.screenshots }),
    VIDEOS(R.string.clean_videos, R.string.clean_videos_text, Icons.Rounded.Movie, false, { r -> r.videos.map { it.entry } }),
}

/** Guided cleanup: everything that can be freed in one place. Nothing is deleted without seeing and confirming it. */
@Composable
fun CleanScreen(
    state: ToolsState, onBack: () -> Unit, onOpen: (FileEntry) -> Unit, onTrash: () -> Unit, onDuplicates: () -> Unit, onDelete: (List<FileEntry>) -> Unit,
    onEmpty: (List<FileEntry>) -> Unit, onCompress: (List<FileEntry>) -> Unit,
) {
    var group by rememberSaveable { mutableStateOf<CleanGroup?>(null) }
    val report = state.clean
    val open = group
    if (open != null && report != null && open.items(report).isNotEmpty()) {
        BackHandler { group = null }
        GroupScreen(open, report, { group = null }, onOpen) { chosen ->
            when (open) {
                CleanGroup.EMPTY -> onEmpty(chosen)
                CleanGroup.VIDEOS -> onCompress(chosen)
                else -> onDelete(chosen)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.clean_title), onBack)
        if (report == null) {
            Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(stringResource(R.string.clean_searching))
            }
            return@Column
        }
        val copies = state.duplicates.orEmpty()
        val total = report.bytes + state.trashBytes + copies.sumOf { it.wasted }
        val groups = CleanGroup.entries.filter { it.items(report).isNotEmpty() }
        val searching = state.duplicatesProgress != null
        if (total == 0L && groups.isEmpty() && !searching) {
            EmptyState(Icons.Rounded.TaskAlt, stringResource(R.string.clean_done), stringResource(R.string.clean_free, Format.size(state.freeBytes)))
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.padding(bottom = 8.dp)) {
                    Text(stringResource(R.string.clean_possible, Format.size(total)), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.clean_free, Format.size(state.freeBytes)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.trashBytes > 0) item(key = "papelera") {
                GroupCard(Icons.Rounded.DeleteOutline, stringResource(R.string.trash), stringResource(R.string.clean_trash_text), Format.size(state.trashBytes), onTrash)
            }
            if (searching || copies.isNotEmpty()) item(key = "copias") {
                GroupCard(
                    Icons.Rounded.FileCopy, stringResource(R.string.duplicates), if (searching) stringResource(R.string.duplicates_searching) else stringResource(R.string.duplicates_intro),
                    if (searching) "" else Format.size(copies.sumOf { it.wasted }), onDuplicates,
                ) { state.duplicatesProgress?.let { p -> LinearProgressIndicator({ p }, Modifier.fillMaxWidth().padding(top = 8.dp)) } }
            }
            items(groups, key = { it.name }) { g ->
                val list = g.items(report)
                val bytes = if (g == CleanGroup.VIDEOS) report.videos.sumOf { it.saving } else list.sumOf { it.size }
                val count = pluralStringResource(R.plurals.elements, list.size, list.size)
                GroupCard(
                    g.icon, stringResource(g.title), stringResource(g.text) + " · " + count,
                    when { g == CleanGroup.EMPTY -> ""; g == CleanGroup.VIDEOS -> "≈ " + Format.size(bytes); else -> Format.size(bytes) },
                    { group = g },
                )
            }
        }
    }
}

@Composable
private fun GroupCard(icon: ImageVector, title: String, text: String, size: String, onClick: () -> Unit, extra: @Composable () -> Unit = {}) {
    Surface(onClick, Modifier.fillMaxWidth(), shape = corner(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = oledBorder()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                extra()
            }
            if (size.isNotEmpty()) Text(size, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GroupScreen(group: CleanGroup, report: CleanReport, onBack: () -> Unit, onOpen: (FileEntry) -> Unit, onAction: (List<FileEntry>) -> Unit) {
    val list = group.items(report)
    // The choice is kept by exclusion or inclusion depending on the group, so after deleting something the rest stays as it was.
    var selection by remember(group) { mutableStateOf(if (group.marked) list.map { it.path }.toSet() else emptySet()) }
    val chosen = list.filter { it.path in selection }
    val savings = remember(report) { report.videos.associate { it.entry.path to it.saving } }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(group.title), onBack) {
            TextButton({ selection = if (chosen.size == list.size) emptySet() else list.map { it.path }.toSet() }) {
                Text(stringResource(if (chosen.size == list.size) R.string.unselect else R.string.clean_mark_all))
            }
        }
        Text(
            stringResource(group.text) + if (group == CleanGroup.VIDEOS) ". " + stringResource(R.string.clean_keep_originals) else "",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(list, key = { it.path }) { e ->
                CheckRow(e, e.path in selection, { onOpen(e) }, savings[e.path]?.let { stringResource(R.string.clean_saving, Format.size(it)) }) {
                    selection = if (e.path in selection) selection - e.path else selection + e.path
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    val bytes = if (group == CleanGroup.VIDEOS) chosen.sumOf { savings[it.path] ?: 0 } else chosen.sumOf { it.size }
                    Text(pluralStringResource(R.plurals.elements, chosen.size, chosen.size) + if (bytes > 0) " · " + Format.size(bytes) else "")
                }
                Button({ onAction(chosen) }, enabled = chosen.isNotEmpty()) {
                    Text(stringResource(when (group) { CleanGroup.VIDEOS -> R.string.reduce_size; CleanGroup.EMPTY -> R.string.clean_go; else -> R.string.delete }))
                }
            }
        }
    }
}

/** Before a conversion that may not fit. It can go ahead anyway: the estimate is approximate. */
@Composable
fun LowSpaceDialog(space: SpaceCheck.Shortage, onDismiss: () -> Unit, onClean: () -> Unit, onContinue: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(stringResource(R.string.low_space)) },
    text = { Text(stringResource(R.string.low_space_text, Format.size(space.needed), Format.size(space.free))) },
    confirmButton = { TextButton(onClean) { Text(stringResource(R.string.clean_title)) } },
    dismissButton = { TextButton(onContinue) { Text(stringResource(R.string.low_space_go)) } },
)
