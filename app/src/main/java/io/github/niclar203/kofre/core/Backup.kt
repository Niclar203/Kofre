package io.github.niclar203.kofre.core

import android.content.Context
import io.github.niclar203.kofre.R
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * Backup of what the app remembers: settings, favorites, playlists and where each video was left. It is a JSON file that
 * stores paths, not the files. It holds nothing from the private folder: that has its own encrypted backup, in [VaultBackup].
 */
object Backup {
    private const val APP = "kofre"
    private const val MAX_SIZE = 32 * 1024 * 1024

    class Content(
        val createdAt: Long, val settings: JSONObject, val collections: CollectionsData, val positions: Map<String, Progress>, val audioPositions: Map<String, Progress> = emptyMap(),
    )

    fun write(context: Context, roots: List<File>, now: Long = System.currentTimeMillis()): String = JSONObject()
        .put("app", APP).put("version", 1).put("fecha", now)
        .put("memorias", org.json.JSONArray(roots.map { it.path }))
        .put("ajustes", Settings.get(context).export())
        .put("colecciones", Collections.toJson(Collections.get(context).state.value))
        .put("posiciones", positions(context, WatchHistory.get(context)))
        .put("posiciones_audio", positions(context, WatchHistory.audio(context)))
        .toString(2)

    private fun positions(context: Context, history: WatchHistory) =
        JSONObject(history.state.value.filterKeys { !Vault.owns(context, it) }.mapValues { (_, p) -> WatchHistory.format(p) })

    /** Any file can be chosen, even one of several gigabytes: reading stops once it goes past the maximum. */
    fun load(input: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > MAX_SIZE) throw UserError(R.string.err_backup_invalid)
        }
    }

    /** [roots]: this phone's storages. Another phone's SD card has a different path, and it is replaced by the one here. */
    fun read(bytes: ByteArray, roots: List<File>): Content = try {
        val json = JSONObject(String(bytes))
        if (json.optString("app") != APP) throw UserError(R.string.err_backup_invalid)
        val here = roots.map { it.path }
        val there = json.optJSONArray("memorias")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
        val gone = there - here.toSet()
        val fresh = here - there.toSet()
        fun local(path: String) = if (gone.size == 1 && fresh.size == 1) Collections.rebase(path, gone[0], fresh[0]) else path
        val saved = Collections.fromJson(json.getJSONObject("colecciones"))
        fun positions(key: String): Map<String, Progress> {
            val all = json.optJSONObject(key) ?: return emptyMap()
            return all.keys().asSequence().mapNotNull { path -> WatchHistory.parse(all.optString(path))?.let { local(path) to it } }.toMap()
        }
        Content(
            json.optLong("fecha"), json.optJSONObject("ajustes") ?: JSONObject(),
            CollectionsData(saved.favorites.map(::local).toSet(), saved.playlists.map { p -> p.copy(paths = p.paths.map(::local)) }, saved.bookmarks.mapKeys { local(it.key) }),
            positions("posiciones"), positions("posiciones_audio"),
        )
    } catch (e: JSONException) {
        throw UserError(R.string.err_backup_invalid, cause = e)
    }

    /** Settings are replaced; everything else is added to what is already there, deleting nothing. */
    fun apply(context: Context, content: Content) {
        Settings.get(context).import(content.settings)
        Collections.get(context).merge(content.collections)
        WatchHistory.get(context).merge(content.positions)
        WatchHistory.audio(context).merge(content.audioPositions)
    }
}
