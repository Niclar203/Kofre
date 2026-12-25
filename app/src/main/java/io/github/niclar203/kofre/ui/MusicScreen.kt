package io.github.niclar203.kofre.ui

import io.github.niclar203.kofre.core.Progress
import io.github.niclar203.kofre.core.Bookmark
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.BookmarkBorder
import io.github.niclar203.kofre.core.GallerySort
import io.github.niclar203.kofre.core.GalleryOrganizer
import io.github.niclar203.kofre.core.AlbumSort
import io.github.niclar203.kofre.RECENT_VIDEOS
import io.github.niclar203.kofre.RECENT_COUNT
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import io.github.niclar203.kofre.LibraryState
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.Refreshing
import io.github.niclar203.kofre.core.CollectionsData
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaTypes
import io.github.niclar203.kofre.core.MusicSort
import io.github.niclar203.kofre.core.PlaylistInfo
import io.github.niclar203.kofre.core.TextSearch
import io.github.niclar203.kofre.player.AudioState
import io.github.niclar203.kofre.player.SleepTimer
import io.github.niclar203.kofre.sortMusic
import kotlinx.coroutines.delay

/** Audio player commands; AudioController implements them in the real app. */
class AudioActions(
    val play: (List<MediaFile>, Int) -> Unit = { _, _ -> },
    val shuffleAll: (List<MediaFile>) -> Unit = {},
    val enqueue: (MediaFile) -> Unit = {},
    val enqueueAll: (List<MediaFile>) -> Unit = {},
    val toggle: () -> Unit = {},
    val next: () -> Unit = {},
    val previous: () -> Unit = {},
    val seekTo: (Long) -> Unit = {},
    val jumpTo: (Int) -> Unit = {},
    val removeAt: (Int) -> Unit = {},
    val toggleShuffle: () -> Unit = {},
    val cycleRepeat: () -> Unit = {},
    val setSpeed: (Float) -> Unit = {},
    val close: () -> Unit = {},
    val position: () -> Long = { 0 },
    /** Switches back to watching as a video what is being heard, from the same point. */
    val watchVideo: ((String) -> Unit)? = null,
)

/** What can be done with songs and playlists besides playing them. */
class MusicActions(
    val share: (MediaFile) -> Unit = {},
    val shareMany: (List<MediaFile>) -> Unit = {},
    val setFavorites: (List<String>, Boolean) -> Unit = { _, _ -> },
    val delete: (MediaFile, Boolean) -> Unit = { _, _ -> },
    val favorite: (String) -> Unit = {},
    val setSort: (MusicSort) -> Unit = {},
    val createPlaylist: (String, List<String>) -> Unit = { _, _ -> },
    val renamePlaylist: (Long, String) -> Unit = { _, _ -> },
    val deletePlaylist: (Long) -> Unit = {},
    val addToPlaylist: (Long, List<String>) -> Unit = { _, _ -> },
    val removeFromPlaylist: (Long, String) -> Unit = { _, _ -> },
    val moveInPlaylist: (Long, String, Int) -> Unit = { _, _, _ -> },
    val setEqualizer: (EqualizerSettings) -> Unit = {},
    val menu: (String) -> Unit = {},
    val setFolders: (Boolean) -> Unit = {},
    val setFolderSort: (AlbumSort) -> Unit = {},
    val deleteMany: (List<MediaFile>, Boolean) -> Unit = { _, _ -> },
    val showInFiles: (String) -> Unit = {},
    val refresh: () -> Unit = {},
    val addBookmark: (String, Long) -> Unit = { _, _ -> },
    val removeBookmark: (String, Long) -> Unit = { _, _ -> },
    val noteBookmark: (String, Long, String) -> Unit = { _, _, _ -> },
)

private enum class MusicTab(@param:StringRes val label: Int) {
    SONGS(R.string.songs), PLAYLISTS(R.string.playlists), FAVORITES(R.string.filter_favorites), ARTISTS(R.string.artists), ALBUMS(R.string.filter_albums)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
    library: LibraryState, data: CollectionsData, current: String?, trashDays: Int, sort: MusicSort, audio: AudioActions, actions: MusicActions,
    folders: Boolean = false, folderSort: AlbumSort = AlbumSort.NAME, resume: Map<String, Progress> = emptyMap(),
    refreshing: Refreshing = Refreshing(),
) {
    var tab by rememberSaveable { mutableStateOf(MusicTab.SONGS) }
    var query by rememberSaveable { mutableStateOf("") }
    /** Artist, album, playlist or folder being viewed inside. */
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<MediaFile?>(null) }
    var adding by remember { mutableStateOf<List<String>?>(null) }
    var emptying by remember { mutableStateOf<List<MediaFile>?>(null) }
    // Lives here so the list stays where it was when coming back from a folder.
    val foldersList = rememberLazyGridState()
    var sortMenu by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val byPath = remember(library) { library.audio.associateBy { it.path } }
    val playlist = if (!folders && tab == MusicTab.PLAYLISTS) data.playlists.firstOrNull { it.id.toString() == open } else null

    // Several songs at once: long-pressing one (and sliding) marks them. It is cleared when changing tab or folder.
    var selection by remember(tab, open, folders) { mutableStateOf(emptySet<String>()) }
    val songsList = rememberLazyListState()

    BackHandler(open != null) { open = null }

    val songs = remember(library, data, tab, open, query, folders) {
        val base = when {
            folders && open == null -> emptyList()
            folders && open == RECENT_VIDEOS -> library.audio.sortedByDescending { it.arrived }.take(RECENT_COUNT)
            // By file name: an audiobook's chapters come in order even without titles.
            folders -> GalleryOrganizer.sort(library.audio.filter { it.folder == open }, GallerySort.NAME, descending = false)
            tab == MusicTab.SONGS -> library.audio
            tab == MusicTab.FAVORITES -> library.audio.filter { it.path in data.favorites }
            open == null -> emptyList()
            tab == MusicTab.ARTISTS -> sortMusic(library.audio.filter { it.artist == open }, MusicSort.ALBUM)
            tab == MusicTab.ALBUMS -> sortMusic(library.audio.filter { it.album == open }, MusicSort.ALBUM)
            else -> playlist?.paths.orEmpty().mapNotNull(byPath::get)
        }
        val words = TextSearch.words(query)
        if (words.isEmpty()) base else base.filter { TextSearch.matches(words, it.displayTitle, it.artist, it.album, it.name) }
    }

    val selected = remember(songs, selection) { songs.filter { it.path in selection } }
    BackHandler(selected.isNotEmpty()) { selection = emptySet() }

    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) SongSelectionBar(
            selected, data.favorites, playlist, audio, actions,
            onClear = { selection = emptySet() }, onAll = { selection = songs.map { it.path }.toSet() },
            onAdd = { adding = selected.map { it.path } }, onDelete = { emptying = selected },
        ) else if (open != null) {
            val unknown = stringResource(if (tab == MusicTab.ALBUMS) R.string.unknown_album else R.string.unknown_artist)
            BackBar(if (folders) folderTitle(open!!) else playlist?.name ?: open!!.ifEmpty { unknown }, { open = null }) {
                if (playlist != null) PlaylistMenu(playlist, actions) { open = null }
            }
        } else TopAppBar(
            title = { Text(stringResource(R.string.tab_music)) },
            actions = {
                FolderToggle(folders, R.string.audio_folders) { query = ""; actions.setFolders(it) }
                RefreshButton(refreshing, actions.refresh)
                if (!folders) Box {
                    IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.sort)) }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        MusicSort.entries.forEach { m ->
                            DropdownMenuItem(
                                { Text(stringResource(m.label), fontWeight = if (m == sort) FontWeight.Bold else null) }, { sortMenu = false; actions.setSort(m) },
                            )
                        }
                    }
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                    MainMenu(menu, { menu = false }, actions.menu)
                }
            },
        )
        if (open == null && !folders) ChipRow {
            MusicTab.entries.forEach { t -> FilterChip(tab == t, { tab = t; query = "" }, { Text(stringResource(t.label)) }) }
        }
        PullToRefresh(refreshing, actions.refresh) { when {
            library.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            folders && (library.audio.isEmpty() || (open != null && songs.isEmpty())) ->
                EmptyState(Icons.Rounded.MusicNote, stringResource(R.string.music_empty), stringResource(R.string.music_empty_text))
            folders && open == null -> {
                val albums = remember(library, folderSort) { GalleryOrganizer.albums(library.audio, folderSort) }
                FolderList(albums, R.plurals.audios_count, folderSort, foldersList, actions.setFolderSort, { open = it }) { folder, close ->
                    val inOrder = { GalleryOrganizer.sort(folder.items, GallerySort.NAME, descending = false) }
                    DropdownMenuItem({ Text(stringResource(R.string.play_all)) }, { close(); audio.play(inOrder(), 0) })
                    DropdownMenuItem({ Text(stringResource(R.string.shuffle)) }, { close(); audio.shuffleAll(folder.items) })
                    DropdownMenuItem({ Text(stringResource(R.string.add_to_playlist)) }, { close(); adding = inOrder().map { it.path } })
                    DropdownMenuItem({ Text(stringResource(R.string.show_in_files)) }, { close(); actions.showInFiles(folder.folder) })
                    DropdownMenuItem({ Text(stringResource(R.string.delete_audios)) }, { close(); emptying = folder.items })
                }
            }
            tab == MusicTab.PLAYLISTS && open == null -> Playlists(data.playlists, byPath, actions) { open = it.toString() }
            library.audio.isEmpty() -> EmptyState(Icons.Rounded.MusicNote, stringResource(R.string.music_empty), stringResource(R.string.music_empty_text))
            tab == MusicTab.ARTISTS && open == null -> Groups(library.audio, { it.artist }, R.string.unknown_artist, Icons.Rounded.Person) { open = it }
            tab == MusicTab.ALBUMS && open == null -> Groups(library.audio, { it.album }, R.string.unknown_album, Icons.Rounded.MusicNote) { open = it }
            tab == MusicTab.FAVORITES && songs.isEmpty() && query.isEmpty() ->
                EmptyState(Icons.Rounded.FavoriteBorder, stringResource(R.string.no_favorites), stringResource(R.string.no_favorites_music))
            playlist != null && songs.isEmpty() && query.isEmpty() ->
                EmptyState(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.playlist_empty), stringResource(R.string.playlist_empty_text))
            else -> LazyColumn(
                Modifier.dragToSelect(songsList.dragArea(), remember(songs) { songs.map { it.path } }, selection) { selection = it },
                songsList, PaddingValues(bottom = 24.dp),
            ) {
                item(key = "cabecera") {
                    if (open == null) SearchField(query, stringResource(R.string.search_music)) { query = it }
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button({ audio.play(songs, 0) }, enabled = songs.isNotEmpty()) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                            Text(stringResource(R.string.play), Modifier.padding(start = 8.dp))
                        }
                        OutlinedButton({ audio.shuffleAll(songs) }, enabled = songs.isNotEmpty()) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(20.dp))
                            Text(stringResource(R.string.shuffle), Modifier.padding(start = 8.dp))
                        }
                    }
                    val missing = playlist?.let { p -> p.paths.count { it !in byPath } } ?: 0
                    if (missing > 0) Text(
                        pluralStringResource(R.plurals.songs_missing, missing, missing), Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                itemsIndexed(songs, key = { _, s -> s.path }) { i, song ->
                    val toggle = { selection = if (song.path in selection) selection - song.path else selection + song.path }
                    SongRow(
                        song, song.path == current, song.path in data.favorites, resume[song.path], song.path in selection,
                        { if (selection.isNotEmpty()) toggle() else audio.play(songs, i) }, toggle,
                    ) { close ->
                        DropdownMenuItem({ Text(stringResource(if (song.path in data.favorites) R.string.favorite_remove else R.string.favorite_add)) }, { close(); actions.favorite(song.path) })
                        DropdownMenuItem({ Text(stringResource(R.string.enqueue)) }, { close(); audio.enqueue(song) })
                        DropdownMenuItem({ Text(stringResource(R.string.add_to_playlist)) }, { close(); adding = listOf(song.path) })
                        if (playlist != null) {
                            if (i > 0) DropdownMenuItem({ Text(stringResource(R.string.move_up)) }, { close(); actions.moveInPlaylist(playlist.id, song.path, -1) })
                            if (i < songs.lastIndex) DropdownMenuItem({ Text(stringResource(R.string.move_down)) }, { close(); actions.moveInPlaylist(playlist.id, song.path, 1) })
                            DropdownMenuItem({ Text(stringResource(R.string.playlist_remove)) }, { close(); actions.removeFromPlaylist(playlist.id, song.path) })
                        }
                        DropdownMenuItem({ Text(stringResource(R.string.share)) }, { close(); actions.share(song) })
                        DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { close(); deleting = song })
                    }
                }
            }
        } }
    }
    deleting?.let { song ->
        ConfirmDelete(1, song.name, trashDays, { deleting = null }) { forever -> deleting = null; actions.delete(song, forever) }
    }
    adding?.let { paths -> AddToPlaylistDialog(data.playlists, paths, actions) { adding = null } }
    emptying?.let { list ->
        ConfirmDelete(list.size, list.first().name, trashDays, { emptying = null }) { forever ->
            emptying = null
            selection = emptySet()
            actions.deleteMany(list, forever)
        }
    }
}

/** At the top, with songs marked: what can be done with all of them at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongSelectionBar(
    selected: List<MediaFile>, favorites: Set<String>, playlist: PlaylistInfo?, audio: AudioActions, actions: MusicActions,
    onClear: () -> Unit, onAll: () -> Unit, onAdd: () -> Unit, onDelete: () -> Unit,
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
            IconButton({ audio.play(selected, 0); onClear() }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.play)) }
            IconButton({ actions.setFavorites(selected.map { it.path }, !allFavorite); onClear() }) {
                Icon(if (allFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(if (allFavorite) R.string.favorite_remove else R.string.favorite_add))
            }
            IconButton({ actions.shareMany(selected) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
            IconButton(onDelete) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.enqueue)) }, { menu = false; audio.enqueueAll(selected); onClear() })
                    DropdownMenuItem({ Text(stringResource(R.string.add_to_playlist)) }, { menu = false; onAdd(); onClear() })
                    if (playlist != null) DropdownMenuItem({ Text(stringResource(R.string.playlist_remove)) }, {
                        menu = false
                        selected.forEach { actions.removeFromPlaylist(playlist.id, it.path) }
                        onClear()
                    })
                    DropdownMenuItem({ Text(stringResource(R.string.select_all)) }, { menu = false; onAll() })
                }
            }
        },
    )
}

@Composable
private fun SearchField(query: String, hint: String, onChange: (String) -> Unit) {
    androidx.compose.material3.OutlinedTextField(
        query, onChange, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), singleLine = true,
        placeholder = { Text(hint) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear_search)) } },
        shape = corner(12.dp),
    )
}

@Composable
private fun Playlists(lists: List<PlaylistInfo>, songs: Map<String, MediaFile>, actions: MusicActions, onOpen: (Long) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().clickable { creating = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, corner(10.dp)), Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(stringResource(R.string.playlist_new), style = MaterialTheme.typography.titleSmall)
            }
        }
        items(lists, key = { it.id }) { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(p.id) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val cover = p.paths.firstNotNullOfOrNull(songs::get)
                if (cover != null) Thumbnail(cover.path, cover.modified, Modifier.size(52.dp).clip(corner(10.dp)), 24.dp)
                else Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, corner(10.dp)), Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null)
                }
                Column(Modifier.weight(1f)) {
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val count = p.paths.count { it in songs }
                    Text(pluralStringResource(R.plurals.songs_count, count, count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PlaylistMenu(p, actions) {}
            }
        }
    }
    if (creating) PlaylistNameDialog(R.string.playlist_new, "", { creating = false }) { creating = false; actions.createPlaylist(it, emptyList()) }
}

@Composable
private fun PlaylistMenu(playlist: PlaylistInfo, actions: MusicActions, onDeleted: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.options_of, playlist.name)) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { menu = false; renaming = true })
            DropdownMenuItem({ Text(stringResource(R.string.playlist_delete)) }, { menu = false; deleting = true })
        }
    }
    if (renaming) PlaylistNameDialog(R.string.rename, playlist.name, { renaming = false }) { renaming = false; actions.renamePlaylist(playlist.id, it) }
    if (deleting) ConfirmDialog(
        stringResource(R.string.playlist_delete), stringResource(R.string.playlist_delete_text, playlist.name), stringResource(R.string.delete), danger = true,
        onDismiss = { deleting = false },
    ) { deleting = false; actions.deletePlaylist(playlist.id); onDeleted() }
}

/** A playlist name is not a file name: "/" or "?" are fine here. */
@Composable
private fun PlaylistNameDialog(
    @StringRes title: Int, initial: String, onDismiss: () -> Unit, @StringRes label: Int = R.string.name, allowEmpty: Boolean = false, onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(title)) },
        text = { androidx.compose.material3.OutlinedTextField(text, { text = it.take(80) }, singleLine = true, label = { Text(stringResource(label)) }) },
        confirmButton = { TextButton({ onConfirm(text) }, enabled = allowEmpty || text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun AddToPlaylistDialog(lists: List<PlaylistInfo>, paths: List<String>, actions: MusicActions, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(lists.isEmpty()) }
    if (creating) {
        PlaylistNameDialog(R.string.playlist_new, "", onDismiss) { actions.createPlaylist(it, paths); onDismiss() }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(R.string.add_to_playlist)) },
        text = {
            LazyColumn {
                item { PickRow(stringResource(R.string.playlist_new)) { creating = true } }
                items(lists, key = { it.id }) { p ->
                    val already = p.paths.containsAll(paths)
                    PickRow(if (already) "${p.name}  ✓" else p.name) { actions.addToPlaylist(p.id, paths); onDismiss() }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PickRow(text: String, onClick: () -> Unit) =
    Box(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp), Alignment.CenterStart) { Text(text) }

@Composable
private fun Groups(songs: List<MediaFile>, by: (MediaFile) -> String, @StringRes unknown: Int, icon: ImageVector, onOpen: (String) -> Unit) {
    val groups = remember(songs) {
        val collator = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
        songs.groupBy(by).toList().sortedWith(compareBy<Pair<String, List<MediaFile>>> { it.first.isBlank() }.then { a, b -> collator.compare(a.first, b.first) })
    }
    LazyVerticalGrid(
        GridCells.Adaptive(140.dp), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(groups, key = { it.first }) { (name, list) ->
            Column(Modifier.clip(corner(12.dp)).clickable { onOpen(name) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(corner(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                    Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Thumbnail(list.first().path, list.first().modified, Modifier.fillMaxSize(), 40.dp)
                }
                Text(name.ifBlank { stringResource(unknown) }, Modifier.padding(start = 4.dp, top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.songs_count, list.size, list.size), Modifier.padding(start = 4.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SongRow(
    song: MediaFile, current: Boolean, favorite: Boolean, progress: Progress?, picked: Boolean, onClick: () -> Unit, onSelect: () -> Unit,
    menuItems: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(if (picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).selectableItem(stringResource(R.string.select), onSelect).semantics { selected = picked }
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Thumbnail(song.path, song.modified, Modifier.size(48.dp).clip(corner(8.dp)), 24.dp)
        Column(Modifier.weight(1f)) {
            Text(
                song.displayTitle, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (current) FontWeight.SemiBold else null,
            )
            Text(
                listOf(song.artist.ifBlank { song.folderName }, if (song.durationMs > 0) Format.duration(song.durationMs) else "",
                    if (progress != null) stringResource(R.string.time_left, Format.duration(progress.durationMs - progress.positionMs)) else "")
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (favorite) Icon(Icons.Rounded.Favorite, stringResource(R.string.filter_favorites), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.options_of, song.displayTitle)) }
            DropdownMenu(menu, { menu = false }) { menuItems { menu = false } }
        }
    }
}

// region Player

@Composable
private fun rememberPosition(state: AudioState, actions: AudioActions): Long {
    var position by remember { mutableLongStateOf(actions.position()) }
    LaunchedEffect(state.source, state.isPlaying) {
        while (true) {
            position = actions.position()
            delay(if (state.isPlaying) 300 else 1000)
        }
    }
    return position
}

@Composable
fun MiniPlayer(state: AudioState, actions: AudioActions, onExpand: () -> Unit) {
    val source = state.source ?: return
    val position = rememberPosition(state, actions)
    OnRed { Surface(color = LocalPoster.current?.field ?: MaterialTheme.colorScheme.run { if (LocalOled.current) surface else surfaceContainerHigh }) {
        Column(Modifier.clickable(onClickLabel = stringResource(R.string.open_player), onClick = onExpand)) {
            LinearProgressIndicator(
                { if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {},
            )
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Thumbnail(source, 0, Modifier.size(44.dp).clip(corner(8.dp)), 22.dp)
                Column(Modifier.weight(1f)) {
                    Text(state.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val detail = state.error ?: state.artist
                    if (detail.isNotBlank()) Text(
                        detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(actions.toggle) { PlayPauseIcon(state.isPlaying) }
                IconButton(actions.next) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.next)) }
                IconButton(actions.close) { Icon(Icons.Rounded.Close, stringResource(R.string.close_player)) }
            }
        }
    } }
}

@Composable
private fun PlayPauseIcon(playing: Boolean, modifier: Modifier = Modifier) =
    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (playing) R.string.pause else R.string.play), modifier)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: AudioState, data: CollectionsData, equalizer: EqualizerSettings, actions: AudioActions, music: MusicActions, onClose: () -> Unit,
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val source = state.source
    // What was opened from another app has no path of its own: it cannot be saved in playlists or favorites.
    val local = source?.startsWith("/") == true
    val sleep by SleepTimer.mode.collectAsState()

    OnRed {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.minimize)) }
                Text(stringResource(if (showQueue) R.string.queue else R.string.now_playing), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                // A video switched to audio: one tap goes back to watching it, where it was.
                val watch = actions.watchVideo
                if (local && watch != null && MediaTypes.kindOf(source) == MediaKind.VIDEO) {
                    TextButton({ watch(source) }) {
                        Icon(Icons.Rounded.OndemandVideo, null, Modifier.size(20.dp))
                        Text(stringResource(R.string.watch_video), Modifier.padding(start = 6.dp), maxLines = 1)
                    }
                }
                if (local) {
                    val favorite = source in data.favorites
                    IconButton({ music.favorite(source) }) {
                        Icon(
                            if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
                            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                IconButton({ showQueue = !showQueue }) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(if (showQueue) R.string.queue_hide else R.string.queue_show),
                        tint = if (showQueue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val sideBySide = maxWidth > maxHeight
                val cover: @Composable (Modifier) -> Unit = { modifier ->
                    Box(modifier, Alignment.Center) {
                        if (showQueue) QueueList(state, actions)
                        else if (source != null) Thumbnail(source, 0, Modifier.padding(24.dp).widthIn(max = 460.dp).aspectRatio(1f, matchHeightConstraintsFirst = sideBySide).clip(corner(24.dp)), 96.dp)
                    }
                }
                val controls: @Composable (Modifier) -> Unit = { modifier ->
                    PlayerControls(state, actions, sleep, modifier, { sheet = "dormir" }, { sheet = "ecualizador" }, if (local) ({ sheet = "lista" }) else null, if (local) ({ sheet = "marcadores" }) else null)
                }
                // In landscape the cover goes on the side; stacked, the controls would not fit.
                if (sideBySide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    cover(Modifier.weight(1f).fillMaxHeight())
                    controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    cover(Modifier.weight(1f).fillMaxWidth())
                    controls(Modifier)
                }
            }
        }
    }
    when (sheet) {
        "dormir" -> ModalBottomSheet({ sheet = null }) { SleepOptions(sleep != null) { sheet = null } }
        "ecualizador" -> ModalBottomSheet({ sheet = null }) { EqualizerControls(equalizer, onChange = music.setEqualizer) }
        "marcadores" -> if (source != null) ModalBottomSheet({ sheet = null }) {
            BookmarkList(
                data.bookmarks[source].orEmpty(), rememberPosition(state, actions), { music.addBookmark(source, it) }, { actions.seekTo(it); sheet = null },
                { at, note -> music.noteBookmark(source, at, note) }, { music.removeBookmark(source, it) },
            )
        }
        "lista" -> if (source != null) AddToPlaylistDialog(data.playlists, listOf(source), music) { sheet = null }
    }
    }
}

@Composable
private fun PlayerControls(
    state: AudioState, actions: AudioActions, sleep: SleepTimer.Mode?, modifier: Modifier, onSleep: () -> Unit, onEqualizer: () -> Unit, onPlaylist: (() -> Unit)?, onBookmarks: (() -> Unit)?,
) {
    var speedMenu by remember { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val position = rememberPosition(state, actions)
    Column(modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp)) {
        Text(state.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            state.error ?: state.artist.ifBlank { stringResource(R.string.unknown_artist) }, style = MaterialTheme.typography.bodyLarge,
            color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val shown = scrub?.let { (it * state.durationMs).toLong() } ?: position
        val label = stringResource(R.string.position)
        val spoken = "${Format.duration(shown)} / ${Format.duration(state.durationMs)}"
        Slider(
            value = scrub ?: if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f,
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.let { actions.seekTo((it * state.durationMs).toLong()) }
                scrub = null
            },
            enabled = state.durationMs > 0,
            modifier = Modifier.padding(top = 12.dp).semantics { contentDescription = label; stateDescription = spoken },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Format.duration(shown), style = MaterialTheme.typography.labelMedium)
            Text(Format.duration(state.durationMs), style = MaterialTheme.typography.labelMedium)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val active = MaterialTheme.colorScheme.primary
            val idle = if (LocalPoster.current == null || LocalOled.current) MaterialTheme.colorScheme.onSurfaceVariant else Ink.Black
            IconButton(actions.toggleShuffle) {
                Icon(Icons.Rounded.Shuffle, stringResource(if (state.shuffle) R.string.shuffle_on else R.string.shuffle_off), tint = if (state.shuffle) active else idle)
            }
            IconButton(actions.previous, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), Modifier.size(36.dp)) }
            FilledIconButton(actions.toggle, Modifier.size(72.dp), shape = CircleShape) { PlayPauseIcon(state.isPlaying, Modifier.size(40.dp)) }
            IconButton(actions.next, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.next), Modifier.size(36.dp)) }
            IconButton(actions.cycleRepeat) {
                Icon(
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    stringResource(
                        when (state.repeat) {
                            Player.REPEAT_MODE_ONE -> R.string.repeat_one
                            Player.REPEAT_MODE_ALL -> R.string.repeat_all
                            else -> R.string.repeat_off
                        }
                    ),
                    tint = if (state.repeat == Player.REPEAT_MODE_OFF) idle else active,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box {
                TextButton({ speedMenu = true }) { Text(speedLabel(state.speed)) }
                DropdownMenu(speedMenu, { speedMenu = false }) {
                    playbackSpeeds.forEach { s -> DropdownMenuItem({ Text(speedLabel(s)) }, { speedMenu = false; actions.setSpeed(s) }) }
                }
            }
            if (onPlaylist != null) IconButton(onPlaylist) { Icon(Icons.Rounded.Add, stringResource(R.string.add_to_playlist)) }
            if (onBookmarks != null) IconButton(onBookmarks) { Icon(Icons.Rounded.BookmarkBorder, stringResource(R.string.bookmarks)) }
            IconButton(onEqualizer) { Icon(Icons.Rounded.GraphicEq, stringResource(R.string.equalizer)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sleep is SleepTimer.Mode.At) {
                    var left by remember { mutableLongStateOf(SleepTimer.remaining()) }
                    LaunchedEffect(sleep) { while (true) { left = SleepTimer.remaining(); delay(1000) } }
                    Text(Format.duration(left), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onSleep) {
                    Icon(Icons.Rounded.Bedtime, stringResource(R.string.sleep_timer), tint = if (sleep != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** Saved points of what is playing: mark the current one, go back to one, add a note or remove it. */
@Composable
fun BookmarkList(
    bookmarks: List<Bookmark>, positionMs: Long, onAdd: (Long) -> Unit, onOpen: (Long) -> Unit, onNote: (Long, String) -> Unit, onDelete: (Long) -> Unit,
) {
    var writing by remember { mutableStateOf<Bookmark?>(null) }
    Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(stringResource(R.string.bookmarks), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        Button({ onAdd(positionMs) }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) { Text(stringResource(R.string.bookmark_add, Format.duration(positionMs))) }
        if (bookmarks.isEmpty()) Text(stringResource(R.string.bookmarks_empty), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(bookmarks, key = { it.positionMs }) { b ->
                val time = Format.duration(b.positionMs)
                Row(Modifier.fillMaxWidth().clickable { onOpen(b.positionMs) }.padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        Text(time, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        if (b.note.isNotEmpty()) Text(b.note, style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton({ writing = b }) { Icon(Icons.Rounded.Edit, stringResource(R.string.bookmark_note) + " " + time) }
                    IconButton({ onDelete(b.positionMs) }) { Icon(Icons.Rounded.Close, stringResource(R.string.bookmark_remove) + " " + time) }
                }
            }
        }
    }
    writing?.let { b ->
        PlaylistNameDialog(R.string.bookmark_note, b.note, { writing = null }, R.string.bookmark_note_label, allowEmpty = true) { writing = null; onNote(b.positionMs, it) }
    }
}

@Composable
private fun SleepOptions(active: Boolean, onDone: () -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(stringResource(R.string.sleep_timer), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
        listOf(10, 20, 30, 45, 60, 90).forEach { m -> PickRow(pluralStringResource(R.plurals.minutes, m, m)) { SleepTimer.start(m); onDone() } }
        PickRow(stringResource(R.string.sleep_end_track)) { SleepTimer.atEndOfTrack(); onDone() }
        if (active) PickRow(stringResource(R.string.sleep_cancel)) { SleepTimer.cancel(); onDone() }
    }
}

@Composable
private fun QueueList(state: AudioState, actions: AudioActions) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.index.coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize(), list) {
        itemsIndexed(state.queue) { i, item ->
            val current = i == state.index
            Row(
                Modifier.fillMaxWidth()
                    .background(if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.background)
                    .clickable { actions.jumpTo(i) }.padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(item.mediaMetadata.title?.toString().orEmpty(), Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ actions.removeAt(i) }) { Icon(Icons.Rounded.Close, stringResource(R.string.queue_remove)) }
            }
        }
    }
}

// endregion
