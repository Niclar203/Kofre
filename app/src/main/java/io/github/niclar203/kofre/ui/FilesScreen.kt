package io.github.niclar203.kofre.ui

import androidx.compose.material.icons.rounded.CleaningServices
import io.github.niclar203.kofre.core.Numbering
import io.github.niclar203.kofre.core.FilePattern
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.FilesState
import io.github.niclar203.kofre.Operation
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.Storage
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.SortBy
import java.io.File

/** File manager actions; FilesViewModel implements them in the real app. */
class FilesActions(
    val open: (File?) -> Unit = {},
    val goUp: () -> Unit = {},
    val openFile: (FileEntry, List<FileEntry>) -> Unit = { _, _ -> },
    val toggleSelected: (String) -> Unit = {},
    /** When sliding a finger to select: the whole selection at once. */
    val setSelection: (Set<String>) -> Unit = {},
    val selectAll: () -> Unit = {},
    val clearSelection: () -> Unit = {},
    val toClipboard: (Boolean) -> Unit = {},
    val clearClipboard: () -> Unit = {},
    val paste: () -> Unit = {},
    val createFolder: (String) -> Unit = {},
    val rename: (File, String) -> Unit = { _, _ -> },
    val delete: (List<File>, Boolean) -> Unit = { _, _ -> },
    val share: (List<File>) -> Unit = {},
    val openWith: (File) -> Unit = {},
    val convert: (List<File>) -> Unit = {},
    val compress: (List<File>) -> Unit = {},
    val zip: (List<File>, String) -> Unit = { _, _ -> },
    val unzip: (File) -> Unit = {},
    val select: (FilePattern, add: Boolean) -> Unit = { _, _ -> },
    val renameMany: (List<FileEntry>, Numbering) -> Unit = { _, _ -> },
    val video: (VideoTool, List<File>) -> Unit = { _, _ -> },
    val play: (List<FileEntry>) -> Unit = {},
    val addToList: (List<File>) -> Unit = {},
    val vault: (List<File>) -> Unit = {},
    val menu: (String) -> Unit = {},
    val setSearching: (Boolean) -> Unit = {},
    val setQuery: (String) -> Unit = {},
    val setSort: (SortBy) -> Unit = {},
    val toggleHidden: () -> Unit = {},
    val toggleGrid: () -> Unit = {},
    val cancelOperation: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(state: FilesState, actions: FilesActions, trashDays: Int = 30) {
    var dialog by remember { mutableStateOf<String?>(null) }
    val selected = state.selected

    BackHandler(state.dir != null) { actions.goUp() }

    Column(Modifier.fillMaxSize()) {
        when {
            selected.isNotEmpty() -> SelectionBar(selected, actions) { dialog = it }
            state.searching -> SearchBar(state.query, actions)
            else -> BrowseBar(state, actions) { dialog = it }
        }
        state.operation?.let { OperationBar(it, actions.cancelOperation) }
        Box(Modifier.weight(1f)) {
            if (state.dir == null) StorageHome(state.storages, actions) else FolderContent(state, actions)
        }
        state.clipboard?.let { clip ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pluralStringResource(R.plurals.elements, clip.files.size, clip.files.size) + " · " +
                            stringResource(if (state.dir == null) R.string.open_folder_first else if (clip.move) R.string.to_move else R.string.to_copy),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(actions.clearClipboard) { Text(stringResource(R.string.cancel)) }
                    Button(actions.paste, enabled = state.dir != null && state.operation == null) { Text(stringResource(if (clip.move) R.string.move_here else R.string.copy_here)) }
                }
            }
        }
    }

    when (dialog) {
        "carpeta" -> NameDialog(stringResource(R.string.new_folder), "", stringResource(R.string.create), { dialog = null }) { dialog = null; actions.createFolder(it) }
        "nombre" -> selected.singleOrNull()?.let { entry ->
            NameDialog(stringResource(R.string.rename), entry.name, stringResource(R.string.save), { dialog = null }) { dialog = null; actions.rename(entry.file, it) }
        }
        "eliminar" -> if (selected.isNotEmpty()) {
            ConfirmDelete(selected.size, selected.first().name, trashDays, { dialog = null }) { forever -> dialog = null; actions.delete(selected.map { it.file }, forever) }
        }
        "zip" -> if (selected.isNotEmpty()) {
            val suggestion = (selected.singleOrNull()?.name?.substringBeforeLast('.') ?: state.dir?.name.orEmpty()).ifEmpty { "zip" } + ".zip"
            NameDialog(stringResource(R.string.zip_create), suggestion, stringResource(R.string.create), { dialog = null }) {
                dialog = null
                actions.zip(selected.map { e -> e.file }, it)
            }
        }
        "seleccionar" -> ModalBottomSheet({ dialog = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            SelectForm(state.entries, selected.size) { pattern, add -> dialog = null; actions.select(pattern, add) }
        }
        "numerar" -> if (selected.isNotEmpty()) ModalBottomSheet({ dialog = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            NumberForm(selected, state.entries) { dialog = null; actions.renameMany(selected, it) }
        }
        "detalles" -> selected.singleOrNull()?.let { DetailsDialog(it) { dialog = null } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseBar(state: FilesState, actions: FilesActions, onDialog: (String) -> Unit) {
    var sortMenu by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val atRoot = state.dir != null && state.dir == state.rootOfDir?.root
    TopAppBar(
        title = {
            Text(
                when {
                    state.dir == null -> stringResource(R.string.tab_files)
                    atRoot -> storageLabel(state.rootOfDir)
                    else -> state.dir.name
                },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (state.dir != null) IconButton(actions.goUp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.folder_up)) }
        },
        actions = {
            if (state.dir == null) {
                IconButton({ actions.menu("buscar") }) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                    MainMenu(menu, { menu = false }, actions.menu)
                }
            } else {
                IconButton({ actions.setSearching(true) }) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                Box {
                    IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.sort)) }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        SortBy.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(stringResource(s.label)) }, onClick = { actions.setSort(s) },
                                trailingIcon = {
                                    if (state.sort == s) {
                                        if (state.descending) Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.descending))
                                        else Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.ascending))
                                    }
                                },
                            )
                        }
                    }
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.new_folder)) }, { menu = false; onDialog("carpeta") })
                        DropdownMenuItem({ Text(stringResource(if (state.grid) R.string.view_list else R.string.view_grid)) }, { menu = false; actions.toggleGrid() })
                        DropdownMenuItem({ Text(stringResource(R.string.select_all)) }, { menu = false; actions.selectAll() })
                        DropdownMenuItem({ Text(stringResource(R.string.select_by)) }, { menu = false; onDialog("seleccionar") })
                        DropdownMenuItem({ Text(stringResource(if (state.showHidden) R.string.hidden_hide else R.string.hidden_show)) }, { menu = false; actions.toggleHidden() })
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(selected: List<FileEntry>, actions: FilesActions, onDialog: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val onlyFiles = selected.none { it.isDirectory }
    TopAppBar(
        title = {
            Column {
                Text("${selected.size}")
                if (onlyFiles) Text(Format.size(selected.sumOf { it.size }), style = MaterialTheme.typography.bodySmall)
            }
        },
        navigationIcon = { IconButton(actions.clearSelection) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel_selection)) } },
        actions = {
            IconButton({ actions.toClipboard(false) }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copy)) }
            IconButton({ actions.toClipboard(true) }) { Icon(Icons.Rounded.ContentCut, stringResource(R.string.move)) }
            if (onlyFiles) IconButton({ actions.share(selected.map { it.file }) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
            IconButton({ onDialog("eliminar") }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    if (selected.all { it.kind == MediaKind.VIDEO }) {
                        DropdownMenuItem({ Text(stringResource(R.string.to_audio)) }, { menu = false; actions.convert(selected.map { it.file }) })
                        DropdownMenuItem({ Text(stringResource(R.string.reduce_size)) }, { menu = false; actions.compress(selected.map { it.file }) })
                        if (selected.size == 1) DropdownMenuItem({ Text(stringResource(R.string.cut_video)) }, { menu = false; actions.video(VideoTool.CUT, selected.map { it.file }) })
                        else DropdownMenuItem({ Text(stringResource(R.string.join_videos)) }, { menu = false; actions.video(VideoTool.JOIN, selected.map { it.file }) })
                        DropdownMenuItem({ Text(stringResource(R.string.repair)) }, { menu = false; actions.video(VideoTool.REPAIR, selected.map { it.file }) })
                    }
                    if (selected.all { it.kind == MediaKind.AUDIO }) {
                        DropdownMenuItem({ Text(stringResource(R.string.play)) }, { menu = false; actions.play(selected) })
                        DropdownMenuItem({ Text(stringResource(R.string.add_to_playlist)) }, { menu = false; actions.addToList(selected.map { it.file }) })
                    }
                    val zip = selected.singleOrNull()?.takeIf { !it.isDirectory && Archives.isArchive(it.name) }
                    if (zip != null) DropdownMenuItem({ Text(stringResource(R.string.unzip)) }, { menu = false; actions.unzip(zip.file) })
                    DropdownMenuItem({ Text(stringResource(R.string.zip_create)) }, { menu = false; onDialog("zip") })
                    if (onlyFiles) DropdownMenuItem({ Text(stringResource(R.string.to_vault)) }, { menu = false; actions.vault(selected.map { it.file }) })
                    if (selected.size == 1) {
                        DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { menu = false; onDialog("nombre") })
                        if (onlyFiles) DropdownMenuItem({ Text(stringResource(R.string.open_with)) }, { menu = false; actions.openWith(selected.first().file) })
                        DropdownMenuItem({ Text(stringResource(R.string.details)) }, { menu = false; onDialog("detalles") })
                    }
                    if (selected.size > 1) DropdownMenuItem({ Text(stringResource(R.string.rename_numbered)) }, { menu = false; onDialog("numerar") })
                    DropdownMenuItem({ Text(stringResource(R.string.select_all)) }, { menu = false; actions.selectAll() })
                    DropdownMenuItem({ Text(stringResource(R.string.select_by)) }, { menu = false; onDialog("seleccionar") })
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, actions: FilesActions) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // The text lives here: if it depended on the state coming back from disk, the cursor would jump while typing.
    var text by remember { mutableStateOf(query) }
    TopAppBar(
        title = {
            TextField(
                text, { text = it; actions.setQuery(it) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                placeholder = { Text(stringResource(R.string.search_folder)) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        },
        navigationIcon = { IconButton({ actions.setSearching(false) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.close_search)) } },
    )
}

@Composable
fun OperationBar(op: Operation, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${stringResource(op.label)} ${(op.progress * 100).toInt()} %", style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator({ op.progress }, Modifier.fillMaxWidth().padding(top = 6.dp))
            }
            TextButton(onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun storageLabel(storage: Storage?): String =
    if (storage == null) "" else stringResource(if (storage.internal) R.string.storage_internal else R.string.storage_sd)

@Composable
private fun StorageHome(storages: List<Storage>, actions: FilesActions) {
    val internal = storages.firstOrNull { it.internal }?.root
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(storages, key = { it.root.path }) { storage ->
            Surface(
                { actions.open(storage.root) }, Modifier.fillMaxWidth(), shape = corner(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer, border = oledBorder(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(if (storage.internal) Icons.Rounded.PhoneAndroid else Icons.Rounded.SdCard, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(storageLabel(storage), style = MaterialTheme.typography.titleMedium)
                        if (storage.total > 0) {
                            LinearProgressIndicator(
                                { (storage.total - storage.free).toFloat() / storage.total }, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            )
                            Text(
                                stringResource(R.string.storage_free, Format.size(storage.free), Format.size(storage.total)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (internal != null) {
            item { SectionTitle(stringResource(R.string.shortcuts), Modifier.padding(top = 12.dp)) }
            item {
                RowGroup {
                    ShortcutRow(Icons.Rounded.Download, stringResource(R.string.downloads), MediaKind.OTHER) { actions.open(File(internal, "Download")) }
                    ShortcutRow(kindIcon(MediaKind.IMAGE), stringResource(R.string.camera), MediaKind.IMAGE) { actions.open(File(internal, "DCIM")) }
                    ShortcutRow(kindIcon(MediaKind.VIDEO), stringResource(R.string.filter_videos), MediaKind.VIDEO) { actions.open(File(internal, "Movies")) }
                    ShortcutRow(kindIcon(MediaKind.AUDIO), stringResource(R.string.tab_music), MediaKind.AUDIO) { actions.open(File(internal, "Music")) }
                }
            }
            item { SectionTitle(stringResource(R.string.tools), Modifier.padding(top = 12.dp)) }
            item {
                RowGroup {
                    ShortcutRow(Icons.Rounded.DeleteOutline, stringResource(R.string.trash), MediaKind.OTHER) { actions.menu("papelera") }
                    ShortcutRow(Icons.Rounded.CleaningServices, stringResource(R.string.clean_title), MediaKind.OTHER) { actions.menu("limpieza") }
                    ShortcutRow(Icons.Rounded.PieChart, stringResource(R.string.storage_title), MediaKind.OTHER) { actions.menu("espacio") }
                    ShortcutRow(Icons.Rounded.FileCopy, stringResource(R.string.duplicates), MediaKind.OTHER) { actions.menu("duplicados") }
                    ShortcutRow(Icons.Rounded.Lock, stringResource(R.string.vault), MediaKind.OTHER) { actions.menu("privada") }
                }
            }
        }
    }
}

@Composable
private fun RowGroup(content: @Composable ColumnScope.() -> Unit) =
    Surface(shape = corner(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = oledBorder()) { Column(content = content) }

@Composable
private fun ShortcutRow(icon: ImageVector, label: String, kind: MediaKind, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = kindColor(kind))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun FolderContent(state: FilesState, actions: FilesActions) {
    Column(Modifier.fillMaxSize()) {
        if (!state.searching) Breadcrumbs(state, actions.open)
        val click: (FileEntry) -> Unit = { entry ->
            when {
                state.selection.isNotEmpty() -> actions.toggleSelected(entry.path)
                entry.isDirectory -> actions.open(entry.file)
                else -> actions.openFile(entry, state.entries)
            }
        }
        // Long-pressing and sliding marks everything the finger passes over.
        val order = remember(state.entries) { state.entries.map { it.path } }
        val grid = rememberLazyGridState()
        val rows = rememberLazyListState()
        when {
            state.denied -> EmptyState(
                Icons.Rounded.FolderOff, stringResource(R.string.folder_denied),
                stringResource(R.string.folder_denied_text),
            )
            state.entries.isEmpty() && state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            state.entries.isEmpty() && state.query.isNotBlank() -> EmptyState(
                Icons.Rounded.Search, stringResource(R.string.no_results), stringResource(R.string.no_results_text, state.query),
            )
            state.entries.isEmpty() -> EmptyState(Icons.Rounded.FolderOpen, stringResource(R.string.folder_empty), stringResource(R.string.folder_empty_text))
            state.grid -> LazyVerticalGrid(
                GridCells.Adaptive(104.dp), Modifier.dragToSelect(grid.dragArea(), order, state.selection, actions.setSelection), grid,
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.entries, key = { it.path }) { GridEntry(it, it.path in state.selection, state.searching, click, actions.toggleSelected) }
            }
            else -> LazyColumn(Modifier.dragToSelect(rows.dragArea(), order, state.selection, actions.setSelection), rows, PaddingValues(bottom = 16.dp)) {
                items(state.entries, key = { it.path }) { ListEntry(it, it.path in state.selection, state.searching, click, actions.toggleSelected) }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(state: FilesState, onOpen: (File) -> Unit) {
    val root = state.rootOfDir ?: return
    val dir = state.dir ?: return
    val parts = generateSequence(dir) { if (it == root.root) null else it.parentFile }.toList().reversed()
    val scroll = rememberScrollState()
    LaunchedEffect(dir, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { i, part ->
            if (i > 0) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
            Text(
                if (i == 0) storageLabel(root) else part.name,
                Modifier.clip(corner(8.dp)).clickable { onOpen(part) }.padding(horizontal = 6.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (i == parts.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun describe(entry: FileEntry): String = when {
    !entry.isDirectory -> "${Format.size(entry.size)} · ${Format.date(entry.modified)}"
    entry.childCount == null -> stringResource(R.string.folder_denied)
    entry.childCount == 0 -> stringResource(R.string.empty)
    else -> pluralStringResource(R.plurals.elements, entry.childCount, entry.childCount)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListEntry(entry: FileEntry, selected: Boolean, showFolder: Boolean, onClick: (FileEntry) -> Unit, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = { onClick(entry) })
            .selectableItem(stringResource(R.string.select)) { onSelect(entry.path) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        EntryIcon(entry, Modifier.size(48.dp).clip(corner(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                describe(entry), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // When searching, the results come from several folders: the folder of each one is added.
            if (showFolder) Text(
                stringResource(R.string.in_folder, entry.file.parentFile?.name.orEmpty()), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridEntry(entry: FileEntry, selected: Boolean, showDetails: Boolean, onClick: (FileEntry) -> Unit, onSelect: (String) -> Unit) {
    Column(
        Modifier.clip(corner(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = { onClick(entry) })
            .selectableItem(stringResource(R.string.select)) { onSelect(entry.path) }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EntryIcon(entry, Modifier.fillMaxWidth().aspectRatio(1f).clip(corner(8.dp)), large = true)
        Text(
            entry.name, Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, minLines = 2,
        )
        if (showDetails) Text(
            describe(entry), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall, minLines = 2, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun EntryIcon(entry: FileEntry, modifier: Modifier, large: Boolean = false) {
    if (entry.isDirectory) {
        Box(modifier.background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
            Icon(kindIcon(MediaKind.OTHER, true), null, Modifier.size(if (large) 40.dp else 26.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    } else Thumbnail(entry.path, entry.modified, modifier, if (large) 40.dp else 26.dp)
}

@Composable
private fun DetailsDialog(entry: FileEntry, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Detail(stringResource(R.string.name), entry.name)
                Detail(stringResource(R.string.location), entry.file.parent.orEmpty())
                HorizontalDivider()
                Detail(stringResource(if (entry.isDirectory) R.string.content else R.string.sort_size), if (entry.isDirectory) describe(entry) else Format.size(entry.size))
                Detail(stringResource(R.string.sort_modified), Format.date(entry.modified))
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun Detail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
