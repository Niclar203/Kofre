package io.github.niclar203.kofre.player

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Remembers the queue so the music picks up where it left off when the app is opened again. */
class QueueStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "cola.json"))

    data class Song(val path: String, val title: String, val artist: String, val album: String, val durationMs: Long) {
        fun toItem(): MediaItem = VlcAudioPlayer.mediaItem(path, title, artist, album, durationMs)
    }

    data class Saved(val songs: List<Song>, val index: Int, val positionMs: Long, val repeat: Int, val speed: Float)

    /** Called on the player thread; writing to disk happens separately with [write]. */
    fun snapshot(player: Player): Saved {
        val all = List(player.mediaItemCount) { player.getMediaItemAt(it) }
        // What was opened from another app (content://) stops being accessible when closed: it is not saved.
        val kept = all.withIndex().filter { it.value.mediaId.startsWith("/") }
        val current = player.currentMediaItemIndex
        val index = kept.indexOfFirst { it.index >= current }.coerceAtLeast(0)
        return Saved(
            kept.map { (_, item) ->
                val m = item.mediaMetadata
                Song(item.mediaId, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.albumTitle?.toString().orEmpty(), m.durationMs ?: 0)
            },
            index, if (kept.getOrNull(index)?.index == current) player.currentPosition else 0, player.repeatMode, player.playbackParameters.speed,
        )
    }

    @Synchronized
    fun write(saved: Saved) {
        if (saved.songs.isEmpty()) {
            AtomicFile(file).delete()
            return
        }
        val json = JSONObject().put("indice", saved.index).put("posicion", saved.positionMs).put("repetir", saved.repeat)
            .put("velocidad", saved.speed.toDouble())
            .put("pistas", JSONArray(saved.songs.map { JSONArray(listOf(it.path, it.title, it.artist, it.album, it.durationMs)) }))
        val target = AtomicFile(file)
        var out: java.io.FileOutputStream? = null
        try {
            out = target.startWrite()
            out.write(json.toString().toByteArray())
            target.finishWrite(out)
        } catch (e: Exception) {
            Log.w("QueueStore", "No se pudo guardar la cola", e)
            out?.let(target::failWrite)
        }
    }

    /** Only the songs that still exist. null if there is nothing to restore. */
    @Synchronized
    fun read(): Saved? = runCatching {
        val json = JSONObject(String(AtomicFile(file).readFully()))
        val array = json.getJSONArray("pistas")
        val wanted = json.optInt("indice")
        val songs = List(array.length()) { array.getJSONArray(it) }
            .map { Song(it.getString(0), it.getString(1), it.getString(2), it.getString(3), it.getLong(4)) }
        val alive = songs.withIndex().filter { File(it.value.path).exists() }
        if (alive.isEmpty()) return@runCatching null
        val index = alive.indexOfFirst { it.index >= wanted }.let { if (it < 0) 0 else it }
        Saved(
            alive.map { it.value }, index, if (alive[index].index == wanted) json.optLong("posicion").coerceAtLeast(0) else 0,
            json.optInt("repetir").coerceIn(0, 2), json.optDouble("velocidad", 1.0).toFloat().coerceIn(0.25f, 4f),
        )
    }.getOrNull()
}
