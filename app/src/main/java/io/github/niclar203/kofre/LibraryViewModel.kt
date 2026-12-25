package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.tree
import io.github.niclar203.kofre.core.SearchFilter
import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.Process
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
import io.github.niclar203.kofre.core.MediaFinder
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.MusicSort
import io.github.niclar203.kofre.core.PathRefs
import io.github.niclar203.kofre.core.Progress
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.TextSearch
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.WatchHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.Collator

enum class GalleryFilter(val label: Int) {
    ALL(R.string.filter_all), PHOTOS(R.string.filter_photos), VIDEOS(R.string.filter_videos),
    FAVORITES(R.string.filter_favorites), ALBUMS(R.string.filter_albums),
}

/** Only what the user asks for by hand: the automatic search shows nothing. [searching]: the rest of the phone is still being checked. */
data class Refreshing(val pulling: Boolean = false, val searching: Boolean = false)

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
        MusicSort.RECENT -> songs.sortedByDescending { it.arrived }
        MusicSort.ORIGINAL -> songs.sortedByDescending { it.date }
        MusicSort.DURATION -> songs.sortedByDescending { it.durationMs }
    }
}

/** "Recent" opens like any other folder. It does not start with "/", so it never clashes with a real one. */
const val RECENT_VIDEOS = "recientes"
private const val MAX_FOUND = 200
private const val MAX_SCANNED = 5_000
const val RECENT_COUNT = 50

/** How often the usual folders are checked while the app is in view. */
private const val EVERY_MS = 10_000L
private const val SETTLED_MS = 30_000L
private const val MIN_VISIBLE_MS = 800L
private const val MAX_ANNOUNCED = 200

/** After a full search it rests this many times what it took, or at least [MIN_REST] nanoseconds. */
private const val AUTO_REST = 20
private const val MANUAL_REST = 3
private const val MIN_REST = 3_000_000_000L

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
        album == RECENT_VIDEOS -> lib.videos.sortedByDescending { it.arrived }.take(RECENT_COUNT)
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
    private val indexed = MutableStateFlow<List<MediaFile>?>(null)

    /** Videos and songs found on disk that Android's index does not have. */
    private val unlisted = MutableStateFlow<List<MediaFile>>(emptyList())
    private val refreshDay = MutableStateFlow(0L)

    private val _refreshing = MutableStateFlow(Refreshing())
    val refreshing: StateFlow<Refreshing> = _refreshing

    val filter = MutableStateFlow(GalleryFilter.ALL)
    val openAlbum = MutableStateFlow<String?>(null)

    // Sorting and filtering thousands of files happens off the UI thread.
    val state: StateFlow<LibraryState> = combine(
        combine(indexed, unlisted) { items, extra -> items?.let { MediaFinder.merge(it, extra) } },
        settings.state.map { it.hiddenFolders }.distinctUntilChanged(),
        settings.state.map { it.musicSort }.distinctUntilChanged(),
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
            fun pick(list: List<MediaFile>) = list.filter(::hit).let { found -> if (filter.isEmpty) found else filter.sort(found, { it.size }, { it.arrived }) }.take(MAX_FOUND)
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

    @Volatile private var loading: Job? = null
    private var observing = false
    private var loadedVersion: String? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(delayMs = 1000)
    }

    /** Loads the library and keeps it up to date when files appear or are deleted. */
    fun start() {
        refreshDay.value = System.currentTimeMillis() / 3_600_000
        if (!observing) {
            observing = true
            getApplication<Application>().contentResolver
                .registerContentObserver(MediaStore.Files.getContentUri("external"), true, observer)
        }
        refresh()
        fullWanted = true
        if (finding?.isActive == true) wake.trySend(Unit) else find()
    }

    fun refresh(delayMs: Long = 0) {
        val previous = loading
        previous?.cancel()
        loading = viewModelScope.launch {
            delay(delayMs)
            // A load that has already begun cannot be interrupted: two at once would only be slower.
            previous?.join()
            withContext(Dispatchers.IO) {
                val version = library.version()
                if (indexed.value != null && version != null && version == loadedVersion) return@withContext
                val items = library.load()
                loadedVersion = version
                indexed.value = items
            }
        }
    }

    private val finder = MediaFinder { MediaLibrary.storageRoots(getApplication()) }
    private val announced = mutableSetOf<String>()
    private var finding: Job? = null

    /** Just deleted, but [finder] may not have noticed yet. */
    private val gone = MutableStateFlow(emptySet<String>())

    /** Wakes the search up before its time. However many times it is asked, it counts as one. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** A full search is needed: the app has just come to the front. */
    @Volatile private var fullWanted = false
    private var fullTook = 0L
    private var fullEnded: Long? = null

    /** The button and the pull gesture. If one is already under way, that one is enough. */
    fun refreshNow() {
        if (finding?.isActive != true || _refreshing.value.pulling) return
        _refreshing.value = Refreshing(pulling = true, searching = true)
        refresh()
        wake.trySend(Unit)
    }

    /** The app is no longer in view: a video may be playing, so nothing is left running. */
    fun stop() {
        finding?.cancel()
        _refreshing.value = Refreshing()
    }

    /**
     * Android's index comes first, and it still announces whatever is new. Meanwhile, and only while the app is in view, this
     * looks on disk for what the index is missing: every few seconds in the usual folders, and unhurriedly in all the rest.
     */
    private fun find() {
        val previous = finding
        finding = viewModelScope.launch(Dispatchers.IO) {
            previous?.join()
            indexed.filterNotNull().first()
            var force = true
            while (true) {
                wake.tryReceive()
                val manual = _refreshing.value.pulling
                val start = System.nanoTime()
                finder.setIndex(indexed.value.orEmpty())
                gone.value = emptySet()
                finder.quick(force) { isActive }
                publish()
                val rested = fullEnded?.let { System.nanoTime() - it } ?: Long.MAX_VALUE
                // On a phone where it takes long it also rests longer. When asked for by hand it rests less, but it still rests.
                val full = finder.unfinished || (fullWanted && rested >= fullTook * AUTO_REST) || (manual && rested >= maxOf(MIN_REST, fullTook * MANUAL_REST))
                if (manual) {
                    loading?.join()
                    delay(MIN_VISIBLE_MS - (System.nanoTime() - start) / 1_000_000)
                    _refreshing.value = Refreshing(searching = full)
                }
                if (full) searchAll()
                force = withTimeoutOrNull(EVERY_MS) { wake.receive() } != null
            }
        }
    }

    private var spent = 0L

    private fun CoroutineScope.searchAll() {
        val start = System.nanoTime()
        // If someone asks for a refresh halfway, that goes first and this carries on afterwards from where it was.
        val finished = inBackground { finder.full(onFound = ::publish) { isActive && wake.isEmpty } }
        spent += System.nanoTime() - start
        publish()
        if (!finished) return
        fullTook = spent
        fullEnded = System.nanoTime()
        spent = 0
        fullWanted = false
        _refreshing.update { it.copy(searching = it.pulling) }
    }

    /** Android gives these threads little processor time, so scrolling stays smooth on slow phones. */
    private fun <T> inBackground(work: () -> T): T {
        val before = Process.getThreadPriority(Process.myTid())
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try { return work() } finally { Process.setThreadPriority(before) }
    }

    private fun publish() {
        val found = finder.results.filterNot { it.path in gone.value }
        // An equal list changes nothing, and then the screen is not redone.
        unlisted.value = found
        // Once Android indexes them they also get their duration and artist. Each one is announced only once: Android may refuse.
        // Those written a moment ago wait: they may still be downloading, and Android would index them half done.
        val settled = System.currentTimeMillis() - SETTLED_MS
        val new = found.filter { it.modified < settled && it.path !in announced }.take(MAX_ANNOUNCED)
        if (new.isEmpty()) return
        announced += new.map { it.path }
        PathRefs.rescan(getApplication(), new.map { File(it.path) })
    }

    /** Removes what was just deleted from view at once; Android's index takes a moment. */
    fun forget(files: List<File>) {
        val paths = files.map { it.path }.toSet()
        gone.update { it + paths }
        indexed.value = indexed.value?.filterNot { it.path in paths }
        unlisted.value = unlisted.value.filterNot { it.path in paths }
        loadedVersion = null
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
    }
}
