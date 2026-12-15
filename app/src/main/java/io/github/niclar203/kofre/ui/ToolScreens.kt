package io.github.niclar203.kofre.ui

import io.github.niclar203.kofre.core.DateFilter
import io.github.niclar203.kofre.core.SizeFilter
import io.github.niclar203.kofre.core.SearchFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.DropdownMenuItem
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.SearchState
import io.github.niclar203.kofre.ToolsState
import io.github.niclar203.kofre.core.DuplicateGroup
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.Trash
import java.io.File

// region Trash

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(entries: List<Trash.Entry>?, days: Int, onBack: () -> Unit, onRestore: (List<Trash.Entry>) -> Unit, onPurge: (List<Trash.Entry>) -> Unit) {
    var selection by remember { mutableStateOf(emptySet<String>()) }
    val rows = rememberLazyListState()
    var confirm by remember { mutableStateOf<List<Trash.Entry>?>(null) }
    val selected = entries.orEmpty().filter { it.id in selection }
    androidx.activity.compose.BackHandler(selected.isNotEmpty()) { selection = emptySet() }
    val toggle = { e: Trash.Entry -> selection = if (e.id in selection) selection - e.id else selection + e.id }

    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) TopAppBar(
            title = { Text("${selected.size}") },
            navigationIcon = { IconButton({ selection = emptySet() }) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel_selection)) } },
            actions = {
                IconButton({ onRestore(selected); selection = emptySet() }) { Icon(Icons.Rounded.RestoreFromTrash, stringResource(R.string.restore)) }
                IconButton({ confirm = selected }) { Icon(Icons.Rounded.DeleteForever, stringResource(R.string.delete_forever)) }
            },
        ) else BackBar(stringResource(R.string.trash), onBack) {
            if (!entries.isNullOrEmpty()) TextButton({ confirm = entries }) { Text(stringResource(R.string.trash_empty_action)) }
        }
        when {
            entries == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            entries.isEmpty() -> EmptyState(
                Icons.Rounded.DeleteOutline, stringResource(R.string.trash_empty),
                if (days == 0) stringResource(R.string.trash_empty_text_manual) else pluralStringResource(R.plurals.trash_empty_text, days, days),
            )
            else -> LazyColumn(
                Modifier.dragToSelect(rows.dragArea(), remember(entries) { entries.map { it.id } }, selection) { selection = it }, rows,
                PaddingValues(bottom = 24.dp),
            ) {
                item {
                    Text(
                        stringResource(R.string.trash_uses, Format.size(entries.sumOf { it.size })), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(entries, key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().background(if (e.id in selection) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .combinedClickable(onClick = { toggle(e) }).selectableItem(stringResource(R.string.select)) { toggle(e) }
                            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        EntryIcon(FileEntry(e.file, e.isDirectory, e.size, e.deletedAt, null), Modifier.size(48.dp).clip(corner(8.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val left = Trash.daysLeft(e, days)
                            Text(
                                Format.size(e.size) + " · " + if (days == 0) Format.date(e.deletedAt) else pluralStringResource(R.plurals.days_left, left, left),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                e.original.parent.orEmpty(), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                            )
                        }
                        IconButton({ onRestore(listOf(e)) }) { Icon(Icons.Rounded.RestoreFromTrash, stringResource(R.string.restore_item, e.name)) }
                    }
                }
            }
        }
    }
    confirm?.let { list ->
        ConfirmDialog(
            pluralStringResource(R.plurals.delete_many, list.size, list.size), stringResource(R.string.delete_forever_text),
            stringResource(R.string.delete_forever), danger = true, onDismiss = { confirm = null },
        ) {
            confirm = null
            selection = emptySet()
            onPurge(list)
        }
    }
}

// endregion
// region Storage

@Composable
fun StorageScreen(
    state: ToolsState, onBack: () -> Unit, onOpen: (FileEntry) -> Unit, onFolder: (File) -> Unit, onDelete: (List<FileEntry>) -> Unit,
    onClean: () -> Unit = {}, onDuplicates: () -> Unit,
) {
    var selection by remember { mutableStateOf(emptySet<String>()) }
    val report = state.report
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.storage_title), onBack)
        if (report == null) {
            Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(stringResource(R.string.analyzing))
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            item { KindBar(report.byKind) }
            item { Button(onClean, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(stringResource(R.string.clean_title)) } }
            item {
                Surface(
                    onDuplicates, Modifier.fillMaxWidth().padding(16.dp), shape = corner(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = oledBorder(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.duplicates), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.duplicates_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.biggest_files), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            items(report.largest, key = { "f:" + it.path }) { e ->
                CheckRow(e, e.path in selection, { onOpen(e) }) { selection = if (e.path in selection) selection - e.path else selection + e.path }
            }
            item { SectionTitle(stringResource(R.string.biggest_folders), Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)) }
            items(report.folders, key = { "d:" + it.folder.path }) { f ->
                Row(
                    Modifier.fillMaxWidth().clickable { onFolder(f.folder) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(f.folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            f.folder.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.StartEllipsis,
                        )
                    }
                    Text(Format.size(f.bytes), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        val chosen = report.largest.filter { it.path in selection }
        DeleteBar(chosen) { onDelete(chosen); selection = emptySet() }
    }
}

@Composable
private fun KindBar(byKind: Map<MediaKind, Long>) {
    val total = byKind.values.sum().coerceAtLeast(1)
    val names = mapOf(
        MediaKind.VIDEO to R.string.filter_videos, MediaKind.IMAGE to R.string.filter_photos,
        MediaKind.AUDIO to R.string.tab_music, MediaKind.OTHER to R.string.kind_other,
    )
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().height(20.dp).clip(corner(10.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            names.keys.forEach { kind ->
                val share = (byKind[kind] ?: 0).toFloat() / total
                if (share > 0.004f) Box(Modifier.weight(share).fillMaxHeight().background(kindColor(kind)))
            }
        }
        names.forEach { (kind, label) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(12.dp).background(kindColor(kind), RoundedCornerShape(3.dp)))
                Text(stringResource(label), Modifier.weight(1f))
                Text(Format.size(byKind[kind] ?: 0), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun CheckRow(entry: FileEntry, checked: Boolean, onOpen: () -> Unit, note: String? = null, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        EntryIcon(entry, Modifier.size(48.dp).clip(corner(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Text(describe(entry), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                entry.file.parent.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.StartEllipsis,
            )
        }
        Checkbox(checked, { onToggle() })
    }
}

@Composable
private fun DeleteBar(chosen: List<FileEntry>, onDelete: () -> Unit) {
    if (chosen.isEmpty()) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.elements, chosen.size, chosen.size) + " · " + Format.size(chosen.sumOf { it.size }), Modifier.weight(1f),
            )
            Button(onDelete) { Text(stringResource(R.string.delete)) }
        }
    }
}

// endregion
// region Duplicates

/** Marks every copy except the oldest in each group. */
internal fun extraCopies(groups: List<DuplicateGroup>): Set<String> = groups.flatMap { it.files.drop(1) }.map { it.path }.toSet()

@Composable
fun DuplicatesScreen(state: ToolsState, onBack: () -> Unit, onSearch: () -> Unit, onOpen: (FileEntry) -> Unit, onDelete: (List<FileEntry>) -> Unit) {
    var selection by remember(state.duplicates == null) { mutableStateOf(emptySet<String>()) }
    val groups = state.duplicates
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.duplicates), onBack)
        when {
            state.duplicatesProgress != null -> Column(
                Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.duplicates_searching), style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator({ state.duplicatesProgress }, Modifier.fillMaxWidth())
            }
            groups == null -> EmptyState(Icons.Rounded.Search, stringResource(R.string.duplicates), stringResource(R.string.duplicates_intro)) {
                Button(onSearch) { Text(stringResource(R.string.search)) }
            }
            groups.isEmpty() -> EmptyState(Icons.Rounded.TaskAlt, stringResource(R.string.duplicates_none), stringResource(R.string.duplicates_none_text))
            else -> {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.duplicates_wasted, Format.size(groups.sumOf { it.wasted })), Modifier.weight(1f))
                    TextButton({ selection = if (selection.isEmpty()) extraCopies(groups) else emptySet() }) {
                        Text(stringResource(if (selection.isEmpty()) R.string.mark_copies else R.string.unselect))
                    }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    groups.forEach { group ->
                        item(key = "g:" + group.files.first().path) {
                            SectionTitle(
                                pluralStringResource(R.plurals.copies, group.files.size, group.files.size, Format.size(group.size)),
                                Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(group.files, key = { it.path }) { e ->
                            CheckRow(e, e.path in selection, { onOpen(e) }) {
                                // At least one copy must always remain: the last one cannot be marked.
                                val othersKept = group.files.any { it.path != e.path && it.path !in selection }
                                if (e.path in selection) selection = selection - e.path else if (othersKept) selection = selection + e.path
                            }
                        }
                    }
                }
                val chosen = groups.flatMap { it.files }.filter { it.path in selection }
                DeleteBar(chosen) { onDelete(chosen); selection = emptySet() }
            }
        }
    }
}

// endregion
// region Global search

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchState, onQuery: (String) -> Unit, onBack: () -> Unit, onMedia: (MediaFile, List<MediaFile>) -> Unit,
    onSong: (List<MediaFile>, Int) -> Unit, onFile: (FileEntry) -> Unit, onFilter: (SearchFilter) -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf(state.query) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                TextField(
                    text, { text = it; onQuery(it) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_all)) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            },
            navigationIcon = {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
            },
            actions = { if (text.isNotEmpty()) IconButton({ text = ""; onQuery("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear_search)) } },
        )
        val filter = state.filter
        ChipRow {
            FilterMenu(R.string.select_type, SearchFilter.types, filter.type, { it.label }) { onFilter(filter.copy(type = it)) }
            FilterMenu(R.string.sort_size, SizeFilter.entries, filter.size, { it.label }) { onFilter(filter.copy(size = it)) }
            FilterMenu(R.string.sort_date, DateFilter.entries, filter.date, { it.label }) { onFilter(filter.copy(date = it)) }
        }
        if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        when {
            state.query.isBlank() && filter.isEmpty -> EmptyState(Icons.Rounded.Search, stringResource(R.string.search), stringResource(R.string.search_hint))
            state.isEmpty && !state.searching -> EmptyState(
                Icons.Rounded.Search, stringResource(R.string.no_results),
                if (filter.isEmpty) stringResource(R.string.search_none, state.query) else stringResource(R.string.search_none_filter),
            )
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                fun media(title: Int, list: List<MediaFile>, open: (Int) -> Unit) {
                    if (list.isEmpty()) return
                    item(key = "t:$title") { SectionTitle("${stringResource(title)} · ${list.size}", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)) }
                    items(list.size, key = { "m:" + list[it].path }) { i ->
                        val f = list[i]
                        ResultRow({ Thumbnail(f.path, f.modified, Modifier.size(48.dp).clip(corner(8.dp)), 24.dp) }, f.displayTitle,
                            listOf(f.artist, f.folderName, if (f.durationMs > 0) Format.duration(f.durationMs) else "").filter { it.isNotBlank() }.joinToString(" · "),
                            "${Format.size(f.size)} · ${Format.date(f.modified)}") { open(i) }
                    }
                }
                media(R.string.tab_music, state.songs) { onSong(state.songs, it) }
                media(R.string.filter_videos, state.videos) { onMedia(state.videos[it], state.videos) }
                media(R.string.filter_photos, state.photos) { onMedia(state.photos[it], state.photos) }
                if (state.files.isNotEmpty()) {
                    item(key = "t:archivos") { SectionTitle("${stringResource(R.string.files_and_folders)} · ${state.files.size}", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)) }
                    items(state.files, key = { "a:" + it.path }) { e ->
                        ResultRow({ EntryIcon(e, Modifier.size(48.dp).clip(corner(8.dp))) }, e.name, e.file.parent.orEmpty(), describe(e)) { onFile(e) }
                    }
                }
            }
        }
    }
}

/** A filter: closed it shows what was chosen, and tapping it shows the options. "Any" removes it. */
@Composable
private fun <T> FilterMenu(@StringRes name: Int, options: List<T>, value: T?, label: (T) -> Int, onPick: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(value != null, { open = true }, { Text(stringResource(if (value != null) label(value) else name) + " ▾") })
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.filter_any)) }, { open = false; onPick(null) })
            options.forEach { o ->
                DropdownMenuItem({ Text(stringResource(label(o)), fontWeight = if (o == value) FontWeight.Bold else null) }, { open = false; onPick(o) })
            }
        }
    }
}

@Composable
private fun ResultRow(icon: @Composable () -> Unit, title: String, detail: String, info: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// endregion
