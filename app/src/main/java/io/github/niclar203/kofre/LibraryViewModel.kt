package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.tree
import io.github.niclar203.kofre.core.SearchFilter
import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.niclar203.kofre.core.Album
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.GalleryOrganizer
import io.github.niclar203.kofre.core.GallerySection
import io.github.niclar203.kofre.core.GalleryView
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.MusicSort
import io.github.niclar203.kofre.core.Progress
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.TextSearch
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.WatchHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator

enum class GalleryFilter(val label: Int) {
    ALL(R.string.filter_all), PHOTOS(R.string.filter_photos), VIDEOS(R.string.filter_videos),
    FAVORITES(R.string.filter_favorites), ALBUMS(R.string.filter_albums),
}

/** [items] is everything on the phone; the rest already comes without the hidden folders. */
data class LibraryState(
    val loading: Boolean = true,
    val items: List<MediaFile> = emptyList(),
    val hiddenFolders: Set<String> = emptySet(),
    val musicSort: MusicSort = MusicSort.TITLE,
) {
    private val visible = if (hiddenFolders.isEmpty()) items else items.filterNot { GalleryOrganizer.isHidden(it, hiddenFolders) }
    val visual: List<MediaFile> = visible.filter { it.kind == MediaKind.IMAGE || it.kind == MediaKind.VIDEO }
    val videos: List<MediaFile> = visible.filter { it.kind == MediaKind.VIDEO }
    val audio: List<MediaFile> = sortMusic(items.filter { it.kind == MediaKind.AUDIO }, musicSort)
}

fun sortMusic(songs: List<MediaFile>, sort: MusicSort): List<MediaFile> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    val title = Comparator<MediaFile> { a, b -> FileOps.naturalCompare(a.displayTitle, b.displayTitle, collator) }
    val album = Comparator<MediaFile> { a, b -> collator.compare(a.album, b.album) }.thenBy { it.track }.then(title)
    // Anything without an artist or album goes last, not mixed in at the start.
    return when (sort) {
        MusicSort.TITLE -> songs.sortedWith(title)
        MusicSort.ARTIST -> songs.sortedWith(compareBy<MediaFile> { it.artist.isBlank() }.then { a, b -> collator.compare(a.artist, b.artist) }.then(album))
        MusicSort.ALBUM -> songs.sortedWith(compareBy<MediaFile> { it.album.isBlank() }.then(album))
        MusicSort.RECENT -> songs.sortedByDescending { it.modified }
        MusicSort.DURATION -> songs.sortedByDescending { it.durationMs }
    }
}

/** "Recent" opens like any other folder. It does not start with "/", so it never clashes with a real one. */
const val RECENT_VIDEOS = "recientes"
private const val MAX_FOUND = 200
private const val MAX_SCANNED = 5_000
const val RECENT_COUNT = 50

data class GalleryState(
    val sections: List<GallerySection> = emptyList(),
    val albums: List<Album> = emptyList(),
    val ready: Boolean = false,
    /** Folders with videos; null when something else is being viewed. */
    val folders: List<Album>? = null,
) {
    /** In the same order as on screen: that way swiping in the viewer follows the screen. */
    val flat: List<MediaFile> = sections.flatMap { it.items }
}

fun galleryOf(lib: LibraryState, filter: GalleryFilter, album: String?, view: GalleryView, favorites: Set<String>): GalleryState {
    if (lib.loading) return GalleryState()
    if (album == null) {
        if (view.videoFolders) return GalleryState(folders = GalleryOrganizer.albums(lib.videos, view.folderSort), ready = true)
        if (filter == GalleryFilter.ALBUMS) return GalleryState(albums = GalleryOrganizer.albums(lib.visual, view.albumSort), ready = true)
    }
    val items = when {
        album == RECENT_VIDEOS -> lib.videos.sortedByDescending { it.modified }.take(RECENT_COUNT)
        album != null -> (if (view.videoFolders) lib.videos else lib.visual).filter { it.folder == album }
        filter == GalleryFilter.PHOTOS -> lib.visual.filter { it.kind == MediaKind.IMAGE }
        filter == GalleryFilter.VIDEOS -> lib.videos
        filter == GalleryFilter.FAVORITES -> lib.visual.filter { it.path in favorites }
        else -> lib.visual
    }
    return GalleryState(GalleryOrganizer.organize(items, view), ready = true)
}

data class Watching(val file: MediaFile, val progress: Progress)

data class SearchState(
    val query: String = "",
    val photos: List<MediaFile> = emptyList(),
    val videos: List<MediaFile> = emptyList(),
    val songs: List<MediaFile> = emptyList(),
    val files: List<FileEntry> = emptyList(),
    val searching: Boolean = false,
    val filter: SearchFilter = SearchFilter(),
) {
    val isEmpty: Boolean get() = photos.isEmpty() && videos.isEmpty() && songs.isEmpty() && files.isEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val library = MediaLibrary(app)
    private val settings = Settings.get(app)
    private val raw = MutableStateFlow<List<MediaFile>?>(null)
    private val refreshDay = MutableStateFlow(0L)

    val filter = MutableStateFlow(GalleryFilter.ALL)
    val openAlbum = MutableStateFlow<String?>(null)

    // Sorting and filtering thousands of files happens off the UI thread.
    val state: StateFlow<LibraryState> = combine(
        raw, settings.state.map { it.hiddenFolders }.distinctUntilChanged(), settings.state.map { it.musicSort }.distinctUntilChanged(),
    ) { items, hidden, sort -> LibraryState(items == null, items.orEmpty(), hidden, sort) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, LibraryState())

    val gallery: StateFlow<GalleryState> = combine(
        state, combine(filter, openAlbum) { f, a -> f to a }, settings.state.map { it.gallery }.distinctUntilChanged(),
        Collections.get(app).state.map { it.favorites }.distinctUntilChanged(), refreshDay,
    ) { lib, (filter, album), view, favorites, _ -> galleryOf(lib, filter, album, view, favorites) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, GalleryState())

    val watching: StateFlow<List<Watching>> = combine(state, WatchHistory.get(app).state) { lib, history ->
        if (history.isEmpty()) emptyList()
        else lib.videos.mapNotNull { v -> history[v.path]?.let { p -> Watching(v, if (p.durationMs > 0) p else p.copy(durationMs = v.durationMs)) } }
            .sortedByDescending { if (it.progress.watchedAt > 0) it.progress.watchedAt else it.file.date / 1000 }.take(15)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val query = MutableStateFlow("" to SearchFilter())
    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search

    init {
        viewModelScope.launch { query.mapLatest { (text, filter) -> runSearch(text, filter) }.collect {} }
    }

    fun setQuery(text: String) = search(text, query.value.second)
    fun setSearchFilter(filter: SearchFilter) = search(query.value.first, filter)
    fun clearSearch() = search("", SearchFilter())

    private fun search(text: String, filter: SearchFilter) {
        _search.value = _search.value.copy(query = text, filter = filter, searching = text.isNotBlank() || !filter.isEmpty)
        query.value = text to filter
    }

    private suspend fun runSearch(text: String, filter: SearchFilter) {
        val words = TextSearch.words(text)
        if (words.isEmpty() && filter.isEmpty) {
            _search.value = SearchState(query = text)
            return
        }
        val ready = filter.Ready(System.currentTimeMillis())
        delay(200)
        val lib = state.value
        val partial = withContext(Dispatchers.Default) {
            fun hit(f: MediaFile) = ready.matches(f) && (words.isEmpty() || TextSearch.matches(words, f.name, f.title, f.artist, f.album, f.folderName))
            fun pick(list: List<MediaFile>) = list.filter(::hit).let { found -> if (filter.isEmpty) found else filter.sort(found, { it.size }, { it.date }) }.take(MAX_FOUND)
            SearchState(
                text, pick(lib.visual.filter { it.kind == MediaKind.IMAGE }), pick(lib.visual.filter { it.kind == MediaKind.VIDEO }),
                pick(lib.audio), searching = true, filter = filter,
            )
        }
        _search.value = partial
        // Files on disk take longer: they arrive later without holding up the rest.
        val found = withContext(Dispatchers.IO) {
            MediaLibrary.storageRoots(getApplication()).flatMap { root ->
                root.tree { isActive && it.name != Trash.DIR && (it == root || !it.name.startsWith(".")) }
                    .filter { it != root && !it.name.startsWith(".") && MediaLibrary.isPlainFile(it) && (words.isEmpty() || TextSearch.matches(words, it.name)) && ready.matches(it) }
                    .take(if (filter.isEmpty) MAX_FOUND else MAX_SCANNED).toList()
            }.let { all -> if (filter.isEmpty) all else filter.sort(all, { it.length() }, { it.lastModified() }).take(MAX_FOUND) }.map(FileOps::entryOf)
        }
        _search.value = partial.copy(files = found, searching = false)
    }

    private var loading: Job? = null
    private var observing = false
    private var loadedVersion: String? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(delayMs = 1000)
    }

    /** Loads the library and keeps it up to date when files appear or are deleted. */
    fun start() {
        refreshDay.value = System.currentTimeMillis() / 3_600_000
        if (observing) return refresh()
        observing = true
        getApplication<Application>().contentResolver
            .registerContentObserver(MediaStore.Files.getContentUri("external"), true, observer)
        refresh()
    }

    fun refresh(delayMs: Long = 0) {
        loading?.cancel()
        loading = viewModelScope.launch {
            delay(delayMs)
            withContext(Dispatchers.IO) {
                val version = library.version()
                if (raw.value != null && version != null && version == loadedVersion) return@withContext
                val items = library.load()
                loadedVersion = version
                raw.value = items
            }
        }
    }

    /** Removes what was just deleted from view at once; Android's index takes a moment. */
    fun forget(files: List<File>) {
        val gone = files.map { it.path }.toSet()
        raw.value = raw.value?.filterNot { it.path in gone }
        loadedVersion = null
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
    }
}
