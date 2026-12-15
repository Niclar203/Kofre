package io.github.niclar203.kofre.convert

import android.content.Context
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.ReturnCode
import io.github.niclar203.kofre.player.AudioFocus
import io.github.niclar203.kofre.player.Vlc
import io.github.niclar203.kofre.player.VlcSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.videolan.libvlc.MediaPlayer
import java.io.File
import kotlin.coroutines.resume

/** Drawing of the audio waveform, to trim by eye. */
object Waveform {
    private const val MAX_MS = 2 * 3_600_000L

    fun arguments(input: String, output: String, track: Int): List<String> = listOf(
        "-y", "-hide_banner", "-i", input, "-filter_complex",
        "[0:a:$track]aformat=channel_layouts=mono,showwavespic=s=1200x160:colors=white", "-frames:v", "1", "-f", "image2", "-update", "1", output,
    )

    /** null if the video is too long or cannot be drawn. When cancelled, FFmpeg stops. */
    suspend fun create(context: Context, path: String, track: Int, durationMs: Long): File? {
        if (durationMs !in 1..MAX_MS) return null
        val source = File(path)
        val dir = File(context.cacheDir, "ondas").apply { mkdirs() }
        val target = File(dir, "${path.hashCode()}-${source.lastModified()}-$track.png")
        if (target.length() > 0) return target
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(30)?.forEach { it.delete() }
        val temp = File(dir, "${System.nanoTime()}.tmp")
        val ok = try {
            suspendCancellableCoroutine { continuation ->
                val session = FFmpegKit.executeWithArgumentsAsync(arguments(path, temp.path, track).toTypedArray()) { done ->
                    if (continuation.isActive) continuation.resume(ReturnCode.isSuccess(done.returnCode))
                }
                continuation.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
            }
        } catch (_: LinkageError) {
            false
        }
        return if (ok && temp.length() > 0 && temp.renameTo(target)) target else {
            temp.delete()
            null
        }
    }
}

/** Plays the chosen section before converting it. Main thread only. */
class TrimPlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var source: VlcSource? = null
    private var endMs = Long.MAX_VALUE

    private val _position = MutableStateFlow<Long?>(null)

    /** Millisecond playing now, or null if stopped. */
    val position: StateFlow<Long?> = _position

    private val focus = AudioFocus(context, movie = false, isPlaying = { _position.value != null }, pause = ::stop, resume = {}, duck = {})

    fun play(path: String, fromMs: Long, toMs: Long) {
        stop()
        runCatching {
            if (!focus.request()) return
            endMs = toMs
            val mp = player ?: MediaPlayer(Vlc.get(context)).also { created ->
                player = created
                created.setEventListener { event ->
                    when (event.type) {
                        MediaPlayer.Event.TimeChanged -> if (_position.value != null) {
                            _position.value = event.timeChanged
                            if (event.timeChanged >= endMs) stop()
                        }
                        MediaPlayer.Event.EndReached, MediaPlayer.Event.EncounteredError -> stop()
                    }
                }
            }
            val opened = VlcSource.open(context, path)
            source = opened
            opened.media.addOption(":no-video")
            if (fromMs > 0) opened.media.addOption(":start-time=${fromMs / 1000.0}")
            mp.media = opened.media
            _position.value = fromMs
            mp.play()
        }.onFailure { stop() }
    }

    fun stop() {
        _position.value = null
        if (source != null) player?.stop()
        source?.release()
        source = null
        focus.abandon()
    }

    fun release() {
        stop()
        player?.setEventListener(null)
        player?.release()
        player = null
    }
}
