package io.github.niclar203.kofre.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.SubtitleSize
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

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
        SubtitleFonts.use(context)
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

/**
 * VLC waits for its own threads when it stops, however long they take: on the main thread that freezes the whole app. So it
 * stops on another thread, and a player that takes too long is abandoned and replaced.
 */
internal object VlcCloser {
    private const val LIMIT_MS = 1_000L
    private val abandoned = AtomicInteger()

    /** Whether some player is still hung. It may be holding the phone's video decoder. */
    val hung: Boolean get() = abandoned.get() > 0

    /** Stops [player] and closes [source]. If false, [player] is hung: it closes by itself if it ever can, and must not be used again. */
    fun stop(player: MediaPlayer, source: VlcSource): Boolean {
        val stopped = finishes({ player.stop() }) {
            source.release()
            player.release()
        }
        if (stopped) source.release() else isolate(player)
        return stopped
    }

    /** For a player that is already stopped. */
    fun release(player: MediaPlayer) {
        player.setEventListener(null)
        player.detachViews()
        thread(name = "vlc-release") { player.release() }
    }

    /** Runs [action] on another thread and waits up to [limitMs]. If it takes longer returns false, and [late] runs when it finishes. */
    fun finishes(action: () -> Unit, limitMs: Long = LIMIT_MS, late: () -> Unit): Boolean {
        val state = AtomicInteger(RUNNING)
        val done = CountDownLatch(1)
        thread(name = "vlc-stop") {
            runCatching(action)
            if (state.compareAndSet(RUNNING, DONE)) done.countDown()
            else {
                runCatching(late)
                abandoned.decrementAndGet()
            }
        }
        if (done.await(limitMs, TimeUnit.MILLISECONDS)) return true
        abandoned.incrementAndGet()
        if (state.compareAndSet(RUNNING, ABANDONED)) return false
        abandoned.decrementAndGet()
        return true
    }

    /**
     * When its surface goes away or headphones are connected, libVLC calls native code that would wait for the hung stop() too.
     * There is no public way to prevent it.
     */
    private fun isolate(player: MediaPlayer) {
        player.setEventListener(null)
        runCatching { voutCount.setInt(player, 0) }
        runCatching { audioPlug.invoke(player, false) }
        player.vlcVout.detachViews()
    }

    internal val voutCount by lazy { MediaPlayer::class.java.getDeclaredField("mVoutCount").apply { isAccessible = true } }
    internal val audioPlug by lazy {
        MediaPlayer::class.java.getDeclaredMethod("registerAudioPlug", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
    }

    private const val RUNNING = 0
    private const val DONE = 1
    private const val ABANDONED = 2
}

/** VLC events arrive late: this tells whether one still describes the current video and not the previous one. */
internal object VlcEvents {
    fun current(type: Int, state: Int): Boolean = when (type) {
        MediaPlayer.Event.EndReached -> state == IMedia.State.Ended
        MediaPlayer.Event.EncounteredError -> state == IMedia.State.Error
        MediaPlayer.Event.TimeChanged -> state == IMedia.State.Playing || state == IMedia.State.Paused
        else -> true
    }
}
