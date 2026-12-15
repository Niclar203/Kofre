package io.github.niclar203.kofre.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.SubtitleSize
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import java.io.File

/** A single libVLC engine for the whole app: creating it is expensive and uses native memory. */
object Vlc {
    private var instance: LibVLC? = null
    private var instanceSize: SubtitleSize? = null

    /**
     * The subtitle size can only be set when the engine is created. If it changes, another one is created; the
     * previous one is still used by whoever was already playing.
     */
    @Synchronized
    fun get(context: Context): LibVLC {
        val size = Settings.get(context).value.subtitleSize
        instance?.let { if (instanceSize == size) return it }
        // It must be a mutable list: LibVLC adds its own options to it.
        val options = arrayListOf(
            "--audio-time-stretch", "--avcodec-skiploopfilter", "1", "--no-stats", "--freetype-rel-fontsize=${size.relative}",
        )
        // Better to play with the default values than not to play, if VLC rejected some option.
        val engine = runCatching { LibVLC(context.applicationContext, options) }.getOrElse { LibVLC(context.applicationContext) }
        return engine.also {
            instance = it
            instanceSize = size
        }
    }
}

/** Source opened for libVLC. Closes the descriptor when no longer used. */
class VlcSource private constructor(val media: Media, private val descriptor: ParcelFileDescriptor?) {

    fun release() {
        media.release()
        runCatching { descriptor?.close() }
    }

    companion object {
        /** [source] is an absolute path or a content:// URI received from another app. */
        fun open(context: Context, source: String): VlcSource {
            val vlc = Vlc.get(context)
            if (source.startsWith("/")) return VlcSource(Media(vlc, source), null)
            val uri = Uri.parse(source)
            if (uri.scheme == "content") {
                val fd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw java.io.FileNotFoundException(source)
                return VlcSource(Media(vlc, fd.fileDescriptor), fd)
            }
            if (uri.scheme == "file") return VlcSource(Media(vlc, File(uri.path.orEmpty()).path), null)
            return VlcSource(Media(vlc, uri), null)
        }
    }
}
