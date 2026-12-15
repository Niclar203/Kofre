package io.github.niclar203.kofre.core

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PlaylistInfo(val id: Long, val name: String, val paths: List<String>)

/** Point in an audio file to come back to. */
data class Bookmark(val positionMs: Long, val note: String = "")

data class CollectionsData(
    val favorites: Set<String> = emptySet(), val playlists: List<PlaylistInfo> = emptyList(), val bookmarks: Map<String, List<Bookmark>> = emptyMap(),
)

/** Favorites (of any kind) and playlists. */
class Collections private constructor(private val file: AtomicFile) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<CollectionsData> = _state

    @Synchronized
    private fun update(change: (CollectionsData) -> CollectionsData) {
        val next = change(_state.value)
        if (next == _state.value) return
        _state.value = next
        write(next)
    }

    fun setFavorite(paths: Collection<String>, favorite: Boolean) =
        update { it.copy(favorites = if (favorite) it.favorites + paths else it.favorites - paths.toSet()) }

    fun toggleFavorite(path: String) = setFavorite(listOf(path), path !in _state.value.favorites)

    fun createPlaylist(name: String, paths: List<String> = emptyList()): Long {
        var id = 0L
        update { data ->
            id = (data.playlists.maxOfOrNull { it.id } ?: 0) + 1
            data.copy(playlists = data.playlists + PlaylistInfo(id, name.trim(), paths.distinct()))
        }
        return id
    }

    fun renamePlaylist(id: Long, name: String) = change(id) { it.copy(name = name.trim()) }
    fun deletePlaylist(id: Long) = update { d -> d.copy(playlists = d.playlists.filter { it.id != id }) }
    fun addTo(id: Long, paths: List<String>) = change(id) { it.copy(paths = (it.paths + paths).distinct()) }
    fun removeFrom(id: Long, path: String) = change(id) { it.copy(paths = it.paths - path) }

    fun move(id: Long, path: String, delta: Int) = change(id) { list ->
        val from = list.paths.indexOf(path)
        val to = (from + delta).coerceIn(0, list.paths.lastIndex.coerceAtLeast(0))
        if (from < 0 || from == to) list
        else list.copy(paths = list.paths.toMutableList().apply { add(to, removeAt(from)) })
    }

    private fun change(id: Long, action: (PlaylistInfo) -> PlaylistInfo) =
        update { d -> d.copy(playlists = d.playlists.map { if (it.id == id) action(it) else it }) }

    private fun changeBookmarks(path: String, action: (List<Bookmark>) -> List<Bookmark>) = update { d ->
        val next = action(d.bookmarks[path].orEmpty()).distinctBy { it.positionMs }.sortedBy { it.positionMs }
        d.copy(bookmarks = if (next.isEmpty()) d.bookmarks - path else d.bookmarks + (path to next))
    }

    fun addBookmark(path: String, positionMs: Long) = changeBookmarks(path) { it + Bookmark(positionMs) }
    fun removeBookmark(path: String, positionMs: Long) = changeBookmarks(path) { list -> list.filter { it.positionMs != positionMs } }
    fun noteBookmark(path: String, positionMs: Long, note: String) =
        changeBookmarks(path) { list -> list.map { if (it.positionMs == positionMs) it.copy(note = note.trim()) else it } }

    /** When moving or renaming (a whole folder too), favorites and playlists follow the file. */
    fun onMoved(old: String, new: String) = update { d ->
        d.copy(
            favorites = d.favorites.map { rebase(it, old, new) }.toSet(),
            playlists = d.playlists.map { p -> p.copy(paths = p.paths.map { rebase(it, old, new) }.distinct()) },
            bookmarks = d.bookmarks.mapKeys { rebase(it.key, old, new) },
        )
    }

    /** Adds what a backup holds. A playlist that already exists (same name) only gets the songs it is missing. */
    fun merge(other: CollectionsData) = update { mine ->
        var next = (mine.playlists.maxOfOrNull { it.id } ?: 0) + 1
        val lists = mine.playlists.toMutableList()
        other.playlists.forEach { p ->
            val i = lists.indexOfFirst { it.name == p.name }
            if (i < 0) lists += p.copy(id = next++) else lists[i] = lists[i].copy(paths = (lists[i].paths + p.paths).distinct())
        }
        val marks = (mine.bookmarks.keys + other.bookmarks.keys).associateWith { path ->
            // If the same point is in both, the one with a written note is kept.
            (mine.bookmarks[path].orEmpty() + other.bookmarks[path].orEmpty()).sortedByDescending { it.note.length }.distinctBy { it.positionMs }.sortedBy { it.positionMs }
        }
        mine.copy(favorites = mine.favorites + other.favorites, playlists = lists, bookmarks = marks)
    }

    private fun read(): CollectionsData = try {
        fromJson(JSONObject(String(file.readFully())))
    } catch (_: java.io.FileNotFoundException) {
        CollectionsData()
    } catch (e: Exception) {
        Log.w("Collections", "No se pudieron leer las listas", e)
        // The damaged file is set aside instead of being overwritten with an empty list.
        runCatching { file.baseFile.copyTo(File(file.baseFile.path + ".danado"), overwrite = true) }
        CollectionsData()
    }

    private fun write(data: CollectionsData) {
        val json = toJson(data)
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(json.toString().toByteArray())
            file.finishWrite(stream)
        } catch (e: Exception) {
            Log.w("Collections", "No se pudieron guardar las listas", e)
            stream?.let(file::failWrite)
        }
    }

    companion object {
        @Volatile
        private var instance: Collections? = null

        fun get(context: Context): Collections = instance ?: synchronized(this) {
            instance ?: Collections(AtomicFile(File(context.filesDir, "colecciones.json"))).also { instance = it }
        }

        internal fun toJson(data: CollectionsData): JSONObject = JSONObject()
            .put("favoritos", JSONArray(data.favorites))
            .put("listas", JSONArray(data.playlists.map { JSONObject().put("id", it.id).put("nombre", it.name).put("pistas", JSONArray(it.paths)) }))
            .put("marcadores", JSONObject(data.bookmarks.mapValues { (_, list) -> JSONArray(list.map { JSONObject().put("ms", it.positionMs).put("nota", it.note) }) }))

        internal fun fromJson(json: JSONObject) = CollectionsData(
            favorites = json.optJSONArray("favoritos").strings().toSet(),
            playlists = json.optJSONArray("listas")?.let { array ->
                List(array.length()) { array.getJSONObject(it) }
                    .map { PlaylistInfo(it.getLong("id"), it.getString("nombre"), it.optJSONArray("pistas").strings()) }
            }.orEmpty(),
            bookmarks = json.optJSONObject("marcadores")?.let { all ->
                all.keys().asSequence().associateWith { path ->
                    all.getJSONArray(path).let { a -> List(a.length()) { a.getJSONObject(it) } }.map { Bookmark(it.getLong("ms"), it.optString("nota")) }
                }
            }.orEmpty(),
        )

        /** Changes the start of a path if the file is inside what was moved. */
        internal fun rebase(path: String, old: String, new: String): String =
            if (path == old) new else if (path.startsWith("$old/")) new + path.substring(old.length) else path
    }
}

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }
