package io.github.niclar203.kofre.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.GalleryFilter
import io.github.niclar203.kofre.GalleryState
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.Refreshing
import io.github.niclar203.kofre.Watching
import io.github.niclar203.kofre.core.Album
import io.github.niclar203.kofre.core.AlbumSort
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.GalleryGroup
import io.github.niclar203.kofre.core.GalleryLayout
import io.github.niclar203.kofre.core.GallerySection
import io.github.niclar203.kofre.core.GallerySort
import io.github.niclar203.kofre.core.GalleryView
import io.github.niclar203.kofre.core.GroupKey
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.dateFor
import java.util.Calendar
import kotlin.math.roundToInt

class GalleryActions(
    val setFilter: (GalleryFilter) -> Unit = {},
    val openAlbum: (String?) -> Unit = {},
    val open: (MediaFile, List<MediaFile>) -> Unit = { _, _ -> },
    val changeView: ((GalleryView) -> GalleryView) -> Unit = {},
    val share: (List<MediaFile>) -> Unit = {},
    val delete: (List<MediaFile>, Boolean) -> Unit = { _, _ -> },
    val convert: (List<MediaFile>) -> Unit = {},
    val compress: (List<MediaFile>) -> Unit = {},
    val video: (VideoTool, List<MediaFile>) -> Unit = { _, _ -> },
    val favorite: (List<MediaFile>, Boolean) -> Unit = { _, _ -> },
    val vault: (List<MediaFile>) -> Unit = {},
    val hideAlbum: (String) -> Unit = {},
    val forgetWatching: (String) -> Unit = {},
    val showInFiles: (String) -> Unit = {},
    val search: () -> Unit = {},
    val refresh: () -> Unit = {},
    val menu: (String) -> Unit = {},
)

@Composable
fun groupLabel(key: GroupKey): String = when (key) {
    GroupKey.All -> ""
    GroupKey.Today -> stringResource(R.string.today)
    GroupKey.Yesterday -> stringResource(R.string.yesterday)
    GroupKey.NoDate -> stringResource(R.string.no_date)
    is GroupKey.Day -> Format.day(key.time)
    is GroupKey.Month -> Format.month(Calendar.getInstance().apply { clear(); set(key.year, key.month, 1) }.timeInMillis)
    is GroupKey.Year -> key.year.toString()
    is GroupKey.Folder -> key.path.substringAfterLast('/')
    is GroupKey.Type -> key.extension.ifEmpty { "?" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    state: GalleryState, loading: Boolean, filter: GalleryFilter, album: String?, view: GalleryView, favorites: Set<String>,
    watching: List<Watching>, trashDays: Int, actions: GalleryActions, refreshing: Refreshing = Refreshing(),
) {
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var viewSheet by remember { mutableStateOf(false) }
    var emptying by remember { mutableStateOf<List<MediaFile>?>(null) }
    val showFolders = view.videoFolders && album == null
    // Lives here so the list stays where it was when coming back from a folder.
    val foldersList = rememberLazyGridState()
    val selected = remember(state, selection) { if (selection.isEmpty()) emptyList() else state.flat.filter { it.path in selection } }
    val toggle = { item: MediaFile -> selection = if (item.path in selection) selection - item.path else selection + item.path }

    BackHandler(selected.isNotEmpty() || album != null) { if (selected.isNotEmpty()) selection = emptySet() else actions.openAlbum(null) }

    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) {
            SelectionBar(selected, favorites, actions, { selection = emptySet() }, { selection = state.flat.map { it.path }.toSet() }) { confirmDelete = true }
        } else {
            var menu by remember { mutableStateOf(false) }
            TopAppBar(
                title = { Text(album?.let { folderTitle(it) } ?: stringResource(if (showFolders) R.string.filter_videos else R.string.tab_gallery), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (album != null) IconButton({ actions.openAlbum(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    if (album == null) FolderToggle(view.videoFolders, R.string.video_folders) { on -> actions.changeView { it.copy(videoFolders = on) } }
                    // Inside an album the title needs the room, and pulling down does the same.
                    if (album == null) RefreshButton(refreshing, actions.refresh)
                    IconButton(actions.search) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                    if (!showFolders) IconButton({ viewSheet = true }) { Icon(Icons.Rounded.Tune, stringResource(R.string.view_options)) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                        MainMenu(menu, { menu = false }, actions.menu)
                    }
                },
            )
        }
        if (album == null && !showFolders) {
            ChipRow {
                GalleryFilter.entries.forEach { f ->
                    FilterChip(filter == f, { actions.setFilter(f); selection = emptySet() }, { Text(stringResource(f.label)) })
                }
            }
        }
        PullToRefresh(refreshing, actions.refresh) { when {
            loading || !state.ready -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            // The content arrives a moment after changing the view: better nothing than the "empty" message.
            showFolders != (state.folders != null) -> Box(Modifier.fillMaxSize())
            state.folders != null ->
                if (state.folders.isEmpty()) EmptyState(Icons.Rounded.VideoLibrary, stringResource(R.string.gallery_empty), stringResource(R.string.no_videos))
                else VideoFolders(state.folders, view.folderSort, foldersList, actions) { emptying = it }
            filter == GalleryFilter.ALBUMS && album == null && state.albums.isNotEmpty() -> AlbumGrid(state.albums, actions)
            state.flat.isEmpty() -> EmptyState(
                if (filter == GalleryFilter.FAVORITES) Icons.Rounded.FavoriteBorder else Icons.Rounded.PhotoLibrary,
                stringResource(if (filter == GalleryFilter.FAVORITES) R.string.no_favorites else R.string.gallery_empty),
                stringResource(if (filter == GalleryFilter.FAVORITES) R.string.no_favorites_text else R.string.gallery_empty_text),
            )
            else -> Content(
                state.sections, view, selection, favorites,
                // Stays visible while selecting: if it disappeared, everything would jump under the finger when starting to slide.
                if (album == null && (filter == GalleryFilter.ALL || filter == GalleryFilter.VIDEOS)) watching else emptyList(),
                onClick = { if (selected.isNotEmpty()) toggle(it) else actions.open(it, state.flat) },
                onLongClick = toggle, onSelection = { selection = it },
                onGroup = { files ->
                    val paths = files.map { it.path }.toSet()
                    selection = if (selection.containsAll(paths)) selection - paths else selection + paths
                },
                actions = actions,
            )
        } }
    }

    if (confirmDelete) {
        ConfirmDelete(selected.size, selected.firstOrNull()?.name, trashDays, { confirmDelete = false }) { forever ->
            confirmDelete = false
            actions.delete(selected, forever)
            selection = emptySet()
        }
    }
    emptying?.let { videos ->
        ConfirmDelete(videos.size, videos.first().name, trashDays, { emptying = null }) { forever -> emptying = null; actions.delete(videos, forever) }
    }
    if (viewSheet) ViewSheet(view, filter == GalleryFilter.ALBUMS && album == null, actions.changeView) { viewSheet = false }
}

/** Shortcuts to the general screens, the same in every section. */
@Composable
fun MainMenu(open: Boolean, onDismiss: () -> Unit, onPick: (String) -> Unit) = DropdownMenu(open, onDismiss) {
    listOf(
        "papelera" to R.string.trash, "privada" to R.string.vault, "limpieza" to R.string.clean_title, "espacio" to R.string.storage_title,
        "duplicados" to R.string.duplicates, "ajustes" to R.string.settings,
    ).forEach { (key, label) -> DropdownMenuItem({ Text(stringResource(label)) }, { onDismiss(); onPick(key) }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    selected: List<MediaFile>, favorites: Set<String>, actions: GalleryActions, onClear: () -> Unit, onAll: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val allFavorite = selected.all { it.path in favorites }
    TopAppBar(
        title = {
            Column {
                Text("${selected.size}")
                Text(Format.size(selected.sumOf { it.size }), style = MaterialTheme.typography.bodySmall)
            }
        },
        navigationIcon = { IconButton(onClear) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel_selection)) } },
        actions = {
            IconButton({ actions.favorite(selected, !allFavorite); onClear() }) {
                Icon(if (allFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(if (allFavorite) R.string.favorite_remove else R.string.favorite_add))
            }
            IconButton({ actions.share(selected) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
            IconButton(onDelete) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    if (selected.all { it.kind == MediaKind.VIDEO }) {
                        DropdownMenuItem({ Text(stringResource(R.string.to_audio)) }, { menu = false; actions.convert(selected); onClear() })
                        DropdownMenuItem({ Text(stringResource(R.string.reduce_size)) }, { menu = false; actions.compress(selected); onClear() })
                        if (selected.size == 1) DropdownMenuItem({ Text(stringResource(R.string.cut_video)) }, { menu = false; actions.video(VideoTool.CUT, selected); onClear() })
                        else DropdownMenuItem({ Text(stringResource(R.string.join_videos)) }, { menu = false; actions.video(VideoTool.JOIN, selected); onClear() })
                    }
                    DropdownMenuItem({ Text(stringResource(R.string.to_vault)) }, { menu = false; actions.vault(selected); onClear() })
                    DropdownMenuItem({ Text(stringResource(R.string.select_all)) }, { menu = false; onAll() })
                }
            }
        },
    )
}

// region Content

@Composable
private fun Content(
    sections: List<GallerySection>, view: GalleryView, selection: Set<String>, favorites: Set<String>, watching: List<Watching>,
    onClick: (MediaFile) -> Unit, onLongClick: (MediaFile) -> Unit, onGroup: (List<MediaFile>) -> Unit, actions: GalleryActions,
    onSelection: (Set<String>) -> Unit,
) {
    val selecting = selection.isNotEmpty()
    // Long-pressing and sliding marks every photo and video the finger passes over.
    val order = remember(sections) { sections.flatMap { s -> s.items.map { it.path } } }
    // For the fast scroller: which header belongs to each position in the list.
    val starts = remember(sections, watching.isEmpty()) {
        var index = if (watching.isEmpty()) 0 else 1
        sections.map { s -> index.also { index += s.items.size + if (s.key == GroupKey.All) 0 else 1 } }
    }
    val total = (starts.lastOrNull() ?: 0) + (sections.lastOrNull()?.items?.size ?: 0) + 1
    fun sectionAt(index: Int): GallerySection? = sections.getOrNull(starts.indexOfLast { it <= index }.coerceAtLeast(0))

    val tile: @Composable (MediaFile) -> Unit = { file ->
        Tile(file, view, file.path in selection, file.path in favorites, { onClick(file) }, { onLongClick(file) })
    }
    if (view.layout == GalleryLayout.MOSAIC) {
        val list = rememberLazyStaggeredGridState()
        StayAtTop(sections, { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 }) { list.requestScrollToItem(0) }
        Box(Modifier.fillMaxSize().pinchColumns(view.columns, actions.changeView)) {
            LazyVerticalStaggeredGrid(
                StaggeredGridCells.Fixed(view.columns), Modifier.dragToSelect(list.dragArea(), order, selection, onSelection), state = list, contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalItemSpacing = 4.dp,
            ) {
                if (watching.isNotEmpty()) item(key = "viendo", span = StaggeredGridItemSpan.FullLine) { WatchingRow(watching, actions) }
                sections.forEach { section ->
                    if (section.key != GroupKey.All) item(key = "g:${section.key}", span = StaggeredGridItemSpan.FullLine, contentType = "grupo") {
                        GroupHeader(section, selecting, selection, onGroup)
                    }
                    items(section.items, key = { it.path }, contentType = { "archivo" }) { tile(it) }
                }
            }
            FastScroller({ list.firstVisibleItemIndex }, total, list.isScrollInProgress, { list.scrollToItem(it) }) { sectionAt(it)?.key }
        }
        return
    }
    val list = rememberLazyGridState()
    StayAtTop(sections, { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 }) { list.requestScrollToItem(0) }
    val columns = when (view.layout) {
        GalleryLayout.GRID -> GridCells.Fixed(view.columns)
        // On a tablet, two columns use the width better than an endless row.
        GalleryLayout.LIST -> GridCells.Adaptive(360.dp)
        else -> GridCells.Adaptive(480.dp)
    }
    val gap = if (view.layout == GalleryLayout.GRID) 2.dp else if (view.layout == GalleryLayout.FEED) 12.dp else 0.dp
    Box(Modifier.fillMaxSize().then(if (view.layout == GalleryLayout.GRID) Modifier.pinchColumns(view.columns, actions.changeView) else Modifier)) {
        LazyVerticalGrid(
            columns, Modifier.dragToSelect(list.dragArea(), order, selection, onSelection), state = list,
            contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (watching.isNotEmpty()) item(key = "viendo", span = { GridItemSpan(maxLineSpan) }) { WatchingRow(watching, actions) }
            sections.forEach { section ->
                if (section.key != GroupKey.All) item(key = "g:${section.key}", span = { GridItemSpan(maxLineSpan) }, contentType = "grupo") {
                    GroupHeader(section, selecting, selection, onGroup)
                }
                items(section.items, key = { it.path }, contentType = { "archivo" }) { tile(it) }
            }
        }
        FastScroller({ list.firstVisibleItemIndex }, total, list.isScrollInProgress, { list.scrollToItem(it) }) { sectionAt(it)?.key }
    }
}

/**
 * When photos arrive above, the list keeps showing the same ones so nothing moves under the finger. But whoever is at the very
 * top wants to see what is new, so there it stays at the top.
 */
@Composable
private fun StayAtTop(content: Any, isAtTop: () -> Boolean, stay: () -> Unit) {
    remember(content) { Snapshot.withoutReadObservation { if (isAtTop()) stay() } }
}

/** Pinching changes the number of columns, as in any gallery. */
@Composable
private fun Modifier.pinchColumns(columns: Int, change: ((GalleryView) -> GalleryView) -> Unit): Modifier {
    val current by rememberUpdatedState(columns)
    val apply by rememberUpdatedState(change)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var zoom = 1f
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) {
                    zoom *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                    val step = if (zoom > 1.3f) -1 else if (zoom < 0.77f) 1 else 0
                    if (step != 0) {
                        zoom = 1f
                        val next = (current + step).coerceIn(Settings.COLUMNS)
                        if (next != current) apply { it.copy(columns = next) }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

@Composable
private fun GroupHeader(section: GallerySection, selecting: Boolean, selection: Set<String>, onGroup: (List<MediaFile>) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 16.dp, bottom = 4.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            groupLabel(section.key), Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (selecting) {
            val all = section.items.all { it.path in selection }
            TextButton({ onGroup(section.items) }) { Text(stringResource(if (all) R.string.unselect else R.string.select)) }
        } else {
            Text("${section.items.size}", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(file: MediaFile, view: GalleryView, picked: Boolean, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val description = stringResource(if (file.kind == MediaKind.VIDEO) R.string.cd_video else R.string.cd_photo, file.name)
    val base = Modifier
        .combinedClickable(onClick = onClick)
        .selectableItem(stringResource(R.string.select), onLongClick)
        .semantics { contentDescription = description; selected = picked }
    if (view.layout == GalleryLayout.LIST) {
        Row(
            base.fillMaxWidth().background(if (picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(84.dp, 60.dp).clip(corner(8.dp))) {
                Thumbnail(file.path, file.modified, Modifier.fillMaxSize(), 24.dp)
                if (file.kind == MediaKind.VIDEO) DurationBadge(file.durationMs, Modifier.align(Alignment.BottomEnd))
            }
            Column(Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val size = if (file.width > 0) " · ${file.width}×${file.height}" else ""
                Text(
                    "${Format.size(file.size)}$size", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(Format.date(file.dateFor(view.sort)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (favorite) Icon(Icons.Rounded.Favorite, stringResource(R.string.filter_favorites), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        return
    }
    val shape = when (view.layout) {
        GalleryLayout.GRID -> Modifier.aspectRatio(1f)
        GalleryLayout.MOSAIC -> Modifier.aspectRatio(file.ratio).clip(corner(8.dp))
        else -> Modifier.fillMaxWidth().aspectRatio(file.ratio.coerceAtLeast(0.8f))
    }
    Box(shape.then(base)) {
        Thumbnail(file.path, file.modified, Modifier.fillMaxSize(), fit = view.layout == GalleryLayout.FEED)
        val named = view.showNames || view.layout == GalleryLayout.FEED
        // The name takes the bottom: the duration moves up so they do not overlap.
        if (file.kind == MediaKind.VIDEO) DurationBadge(file.durationMs, Modifier.align(if (named) Alignment.TopStart else Alignment.BottomEnd))
        if (favorite) Icon(
            Icons.Rounded.Favorite, null,
            Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color(0x66000000), CircleShape).padding(4.dp).size(14.dp), tint = Color.White,
        )
        if (named) Text(
            file.name, Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (picked) SelectedOverlay()
    }
}

@Composable
fun DurationBadge(durationMs: Long, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(4.dp).background(Color(0xB3000000), RoundedCornerShape(4.dp)).padding(start = 2.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
        if (durationMs > 0) Text(Format.duration(durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun SelectedOverlay() {
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).border(3.dp, MaterialTheme.colorScheme.primary)) {
        Icon(
            Icons.Rounded.Check, null,
            Modifier.padding(8.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp),
            tint = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** Row of half-watched videos. Long-pressing one removes it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchingRow(watching: List<Watching>, actions: GalleryActions) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(
            stringResource(R.string.continue_watching), Modifier.padding(start = 14.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(watching, key = { it.file.path }) { w ->
                var menu by remember { mutableStateOf(false) }
                Column(
                    Modifier.width(168.dp).clip(corner(12.dp)).combinedClickable(
                        onClick = { actions.open(w.file, watching.map { it.file }) }, onLongClick = { menu = true },
                        onLongClickLabel = stringResource(R.string.options),
                    )
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(corner(12.dp))) {
                        Thumbnail(w.file.path, w.file.modified, Modifier.fillMaxSize())
                        val left = (w.progress.durationMs - w.progress.positionMs).coerceAtLeast(0)
                        if (w.progress.durationMs > 0) Text(
                            stringResource(R.string.time_left, Format.duration(left)),
                            Modifier.align(Alignment.BottomEnd).padding(bottom = 8.dp, end = 6.dp).background(Color(0xB3000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp),
                            color = Color.White, style = MaterialTheme.typography.labelSmall,
                        )
                        LinearProgressIndicator({ w.progress.fraction }, Modifier.align(Alignment.BottomCenter).fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
                    }
                    Text(
                        w.file.displayTitle, Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.watching_remove)) }, { menu = false; actions.forgetWatching(w.file.path) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumGrid(albums: List<Album>, actions: GalleryActions) {
    LazyVerticalGrid(
        GridCells.Adaptive(152.dp), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(albums, key = { it.folder }) { album ->
            var menu by remember { mutableStateOf(false) }
            Column(
                Modifier.clip(corner(12.dp)).combinedClickable(
                    onClick = { actions.openAlbum(album.folder) }, onLongClick = { menu = true }, onLongClickLabel = stringResource(R.string.options),
                )
            ) {
                Thumbnail(album.cover.path, album.cover.modified, Modifier.fillMaxWidth().aspectRatio(1f).clip(corner(12.dp)))
                Text(album.name, Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.elements, album.items.size, album.items.size), Modifier.padding(start = 4.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.album_hide)) }, { menu = false; actions.hideAlbum(album.folder) })
                }
            }
        }
    }
}

// endregion

/** Everything that can be chosen about how the gallery looks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewSheet(view: GalleryView, albums: Boolean, change: ((GalleryView) -> GalleryView) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) { ViewOptions(view, albums, change) }
}

@Composable
fun ViewOptions(view: GalleryView, albums: Boolean, change: ((GalleryView) -> GalleryView) -> Unit) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val title = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
        if (albums) {
            SectionTitle(stringResource(R.string.sort_albums), title)
            ChipRow { AlbumSort.entries.forEach { s -> FilterChip(view.albumSort == s, { change { it.copy(albumSort = s) } }, { Text(stringResource(s.label)) }) } }
            return@Column
        }
        SectionTitle(stringResource(R.string.view_layout), title)
        ChipRow { GalleryLayout.entries.forEach { l -> FilterChip(view.layout == l, { change { it.copy(layout = l) } }, { Text(stringResource(l.label)) }) } }
        if (view.layout == GalleryLayout.GRID || view.layout == GalleryLayout.MOSAIC) {
            SectionTitle(stringResource(R.string.view_columns, view.columns), title)
            Slider(
                view.columns.toFloat(), { v -> change { it.copy(columns = v.roundToInt()) } }, Modifier.padding(horizontal = 20.dp),
                valueRange = Settings.COLUMNS.first.toFloat()..Settings.COLUMNS.last.toFloat(), steps = Settings.COLUMNS.count() - 2,
            )
            Text(
                stringResource(R.string.view_pinch_tip), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SectionTitle(stringResource(R.string.view_group), title)
        ChipRow { GalleryGroup.entries.forEach { g -> FilterChip(view.group == g, { change { it.copy(group = g) } }, { Text(stringResource(g.label)) }) } }
        SectionTitle(stringResource(R.string.view_sort), title)
        ChipRow { GallerySort.entries.forEach { s -> FilterChip(view.sort == s, { change { it.copy(sort = s) } }, { Text(stringResource(s.label)) }) } }
        if (view.sort == GallerySort.ARRIVED || view.sort == GallerySort.ORIGINAL) Text(
            stringResource(if (view.sort == GallerySort.ARRIVED) R.string.sort_arrived_tip else R.string.sort_original_tip),
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChipRow {
            FilterChip(view.descending, { change { it.copy(descending = true) } }, { Text(stringResource(descendingLabel(view.sort))) })
            FilterChip(!view.descending, { change { it.copy(descending = false) } }, { Text(stringResource(ascendingLabel(view.sort))) })
        }
        Row(
            Modifier.fillMaxWidth().clickable { change { it.copy(showNames = !it.showNames) } }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.view_names), Modifier.weight(1f))
            Switch(view.showNames, { v -> change { it.copy(showNames = v) } })
        }
    }
}

private fun descendingLabel(sort: GallerySort) = when (sort) {
    GallerySort.ARRIVED, GallerySort.ORIGINAL -> R.string.newest_first
    GallerySort.SIZE -> R.string.biggest_first
    GallerySort.DURATION -> R.string.longest_first
    GallerySort.NAME, GallerySort.TYPE -> R.string.z_to_a
}

private fun ascendingLabel(sort: GallerySort) = when (sort) {
    GallerySort.ARRIVED, GallerySort.ORIGINAL -> R.string.oldest_first
    GallerySort.SIZE -> R.string.smallest_first
    GallerySort.DURATION -> R.string.shortest_first
    GallerySort.NAME, GallerySort.TYPE -> R.string.a_to_z
}
