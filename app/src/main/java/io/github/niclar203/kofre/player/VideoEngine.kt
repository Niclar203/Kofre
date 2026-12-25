package io.github.niclar203.kofre.player

import io.github.niclar203.kofre.core.Subtitles
import io.github.niclar203.kofre.core.SubtitleEncoding
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.SubtitleSize
import io.github.niclar203.kofre.core.WatchHistory
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import kotlin.math.abs

data class Track(val id: Int, val name: String)

enum class VideoScale(@param:StringRes val label: Int, val type: MediaPlayer.ScaleType) {
    FIT(R.string.scale_fit, MediaPlayer.ScaleType.SURFACE_BEST_FIT),
    CROP(R.string.scale_crop, MediaPlayer.ScaleType.SURFACE_FIT_SCREEN),
    STRETCH(R.string.scale_stretch, MediaPlayer.ScaleType.SURFACE_FILL),
    WIDE(R.string.scale_16_9, MediaPlayer.ScaleType.SURFACE_16_9),
    CLASSIC(R.string.scale_4_3, MediaPlayer.ScaleType.SURFACE_4_3),
    ORIGINAL(R.string.scale_original, MediaPlayer.ScaleType.SURFACE_ORIGINAL),
}

/** Video playback with libVLC, exposed as Compose state. Main thread only. */
class VideoEngine(private val context: Context) {

    private val settings = Settings.get(context)
    private val history = WatchHistory.get(context)
    private var created: MediaPlayer? = null
    private var appliedSize: SubtitleSize? = null
    private val mp: MediaPlayer
        get() = created ?: MediaPlayer(Vlc.get(context)).also {
            created = it
            appliedSize = settings.value.subtitleSize
            listen(it)
            it.applyEqualizer(settings.value.equalizer)
        }
    private var opened: VlcSource? = null
    private var layout: VLCVideoLayout? = null

    /** Changes when the view must be created again, because a hung player still holds the previous one. */
    var viewKey by mutableIntStateOf(0)
        private set
    private var attached = false
    private var playWhenAttached = false
    private var softwareOnly = false
    private val handler = Handler(Looper.getMainLooper())

    /** Whether the time has moved since opening. [firstTime] is the first one VLC reported (-1 until then). */
    private var progressed = false
    private var firstTime = -1L

    /** VLC can hang while opening without reporting an error: if the time never moves, it is treated as a failure. */
    private val stuckCheck = Runnable { if (opened != null && isPlaying && !progressed) onFailure() }

    var playlist: List<String> = emptyList()
        private set

    /** Videos in the private folder leave no trace in "Continue watching". */
    var private = false
    var index by mutableIntStateOf(0)
        private set
    var title by mutableStateOf("")
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var hasEnded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var positionMs by mutableLongStateOf(0)
        private set
    var durationMs by mutableLongStateOf(0)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var scale by mutableStateOf(VideoScale.FIT)
        private set
    var audioTracks by mutableStateOf(emptyList<Track>())
        private set
    var audioTrack by mutableIntStateOf(-1)
        private set
    var subtitles by mutableStateOf(emptyList<Track>())
        private set
    var subtitle by mutableIntStateOf(-1)
        private set
    var resumedFrom by mutableLongStateOf(0)
    var aspect by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    /** Repeating a section: [loopStart] and [loopEnd] in milliseconds, -1 when not set. */
    var loopStart by mutableLongStateOf(-1)
        private set
    var loopEnd by mutableLongStateOf(-1)
        private set
    var repeatOne by mutableStateOf(false)
    var audioDelayMs by mutableLongStateOf(0)
        private set
    var bluetoothDelayMs by mutableLongStateOf(settings.value.bluetoothDelayMs.toLong())
        private set
    var bluetooth by mutableStateOf(false)
        private set
    var bluetoothLatencyMs by mutableIntStateOf(0)
        private set
    private var appliedDelayMs = 0L
    private val route = AudioRoute(context) { routeChanged() }
    /** The audio track the user chose in this video; null until they choose. */
    private var chosenAudio: Int? = null
    var subtitleDelayMs by mutableLongStateOf(0)
    var subtitleEncoding by mutableStateOf(SubtitleEncoding.AUTO)
        private set

    /** The one the user chose, as it was, and the UTF-8 copy given to VLC. */
    private var chosenSubtitle: File? = null
    private var loadedSubtitle: File? = null
    private var subtitlePending = false

    val source: String? get() = playlist.getOrNull(index)
    val hasNext: Boolean get() = index < playlist.lastIndex
    val hasPrevious: Boolean get() = index > 0

    private val focus = AudioFocus(
        context, movie = true,
        isPlaying = { isPlaying },
        pause = { pause() }, resume = { play() },
        duck = { created?.volume = if (it) 30 else 100 },
    )

    private fun listen(player: MediaPlayer) {
        player.setEventListener { event ->
            if (!VlcEvents.current(event.type, player.playerState)) return@setEventListener
            when (event.type) {
                MediaPlayer.Event.Opening -> isBuffering = true
                MediaPlayer.Event.Buffering -> isBuffering = event.buffering < 100f || (isPlaying && !progressed)
                MediaPlayer.Event.Playing -> {
                    isPlaying = true
                    isBuffering = !progressed
                    if (speed != 1f) mp.rate = speed
                    if (player.audioDelay != appliedDelayMs * 1000) applyAudioDelay()
                    if (subtitlePending) {
                        subtitlePending = false
                        loadedSubtitle?.let { mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(it), true) }
                    }
                    refreshTracks()
                    // The output may have been switched while paused.
                    if (progressed) routeChanged()
                }
                MediaPlayer.Event.Paused -> {
                    isPlaying = false
                    isBuffering = false
                }
                MediaPlayer.Event.TimeChanged -> {
                    // The event may still belong to the previous video.
                    positionMs = player.time.takeIf { it >= 0 } ?: event.timeChanged
                    if (firstTime < 0) firstTime = positionMs else if (positionMs != firstTime) moved()
                    if (loopEnd > 0 && positionMs >= loopEnd) seekTo(loopStart)
                }
                MediaPlayer.Event.LengthChanged -> player.length.takeIf { it > 0 }?.let { durationMs = it }
                MediaPlayer.Event.Vout -> {
                    mp.currentVideoTrack?.let { if (it.width > 0 && it.height > 0) aspect = visibleSize(it) }
                    mp.videoScale = scale.type
                }
                MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> refreshTracks()
                MediaPlayer.Event.EndReached -> onEnd()
                MediaPlayer.Event.EncounteredError -> onFailure()
            }
        }
    }

    /** [startMs] and [kept]: when coming back from audio mode, the point it was at and what had been chosen. */
    fun setPlaylist(sources: List<String>, start: Int, startMs: Long? = null, kept: VideoHandoff.Choice? = null) {
        // Before changing the list: the current position belongs to the video in the previous list.
        saveProgress()
        durationMs = 0
        playlist = sources
        title = ""
        open(start, startMs, kept = kept)
    }

    fun open(newIndex: Int, startMs: Long? = null, paused: Boolean = false, kept: VideoHandoff.Choice? = null) {
        val path = playlist.getOrNull(newIndex) ?: return
        saveProgress()
        close()
        if (newIndex != index || title.isEmpty()) {
            softwareOnly = false
            clearLoop()
            audioDelayMs = kept?.audioDelayMs ?: 0
            chosenAudio = kept?.audioTrack
            subtitleDelayMs = 0
            chosenSubtitle = null
            loadedSubtitle = null
            subtitleEncoding = SubtitleEncoding.AUTO
        }
        // The hung player may be holding the hardware decoder: another one would hang too.
        if (VlcCloser.hung) softwareOnly = true
        // When the same video is reopened, VLC no longer remembers the subtitle that was added to it.
        subtitlePending = loadedSubtitle != null
        index = newIndex
        title = displayName(path)
        error = null
        hasEnded = false
        aspect = null
        connectSurface()
        audioTracks = emptyList()
        subtitles = emptyList()
        val start = startMs ?: if (settings.value.resumeVideos && !private) history.position(path) else 0
        resumedFrom = if (startMs == null) start else 0
        positionMs = start
        durationMs = 0
        firstTime = -1
        progressed = false
        try {
            val source = VlcSource.open(context, path)
            opened = source
            // Hardware decoding when possible; VLC falls back to software if the phone lacks the codec.
            source.media.setHWDecoderEnabled(!softwareOnly, false)
            if (start > 0) source.media.addOption(":start-time=${start / 1000.0}")
            if (paused) source.media.addOption(":start-paused")
            // When reopening (coming back to the app or from audio mode), VLC would start with the default track and no delay.
            chosenAudio?.let { source.media.addOption(":audio-track-id=$it") }
            readRoute()
            appliedDelayMs = totalAudioDelay()
            if (appliedDelayMs != 0L) source.media.addOption(":audio-desync=$appliedDelayMs")
            mp.media = source.media
            isPlaying = !paused
            if (paused || focus.request()) startPlayer() else isPlaying = false
        } catch (e: Exception) {
            isBuffering = false
            isPlaying = false
            error = context.getString(if (e is java.io.FileNotFoundException || e is SecurityException) R.string.err_video_gone else R.string.err_video_open)
        }
    }

    private fun close() {
        handler.removeCallbacks(stuckCheck)
        route.stopMeasuring()
        val player = created
        val source = opened
        opened = null
        isBuffering = false
        if (player != null && source != null && !VlcCloser.stop(player, source)) {
            created = null
            attached = false
            layout = null
            viewKey++
        }
        isPlaying = false
        playWhenAttached = false
    }

    private fun onEnd() {
        if (repeatOne || loopEnd > 0) {
            val from = if (loopEnd > 0) loopStart else 0
            open(index, from)
            return
        }
        source?.let(history::remove)
        positionMs = durationMs
        if (hasNext && settings.value.autoNext) {
            positionMs = 0
            durationMs = 0
            open(index + 1)
        } else {
            close()
            hasEnded = true
            focus.abandon()
        }
    }

    private fun onFailure() {
        // Some phones advertise a hardware codec that then fails: second attempt in software.
        if (!softwareOnly) {
            softwareOnly = true
            val at = positionMs
            durationMs = 0
            open(index, at)
            return
        }
        close()
        isBuffering = false
        error = context.getString(R.string.err_video_play)
        focus.abandon()
    }

    fun attach(view: VLCVideoLayout) {
        if (layout !== view) detach()
        layout = view
        connectSurface()
    }

    fun detach(view: VLCVideoLayout? = layout) {
        // When the view is replaced, the old one is released after the new one is attached.
        if (view !== layout) return
        disconnectSurface()
        layout = null
    }

    private fun connectSurface() {
        val view = layout ?: return
        if (attached) return
        mp.attachViews(view, null, true, false)
        mp.videoScale = scale.type
        attached = true
        if (playWhenAttached) {
            playWhenAttached = false
            mp.play()
            watch()
        }
    }

    private fun disconnectSurface() {
        if (!attached) return
        mp.detachViews()
        attached = false
    }

    /** If VLC starts without a surface it drops the video and only the audio plays: it has to wait for it. */
    private fun startPlayer() {
        if (attached) {
            mp.play()
            watch()
        } else playWhenAttached = true
    }

    private fun watch() {
        handler.removeCallbacks(stuckCheck)
        if (!progressed) handler.postDelayed(stuckCheck, if (SubtitleFonts.ready) STUCK_MS else FIRST_STUCK_MS)
    }

    private fun moved() {
        if (progressed) return
        progressed = true
        isBuffering = false
        SubtitleFonts.markReady()
        handler.removeCallbacks(stuckCheck)
        routeChanged()
    }

    fun surfaceResized() {
        if (attached) mp.updateVideoSurfaces()
    }

    /** Leaving the screen releases the video; coming back reopens it at the same point. */
    fun suspendPlayback() {
        saveProgress()
        close()
        // Android destroys the surface on leaving; open() connects it again.
        disconnectSurface()
        isBuffering = false
        focus.abandon()
    }

    fun play() {
        if (hasEnded || opened == null) {
            open(index, if (hasEnded) 0 else positionMs)
            return
        }
        if (focus.request()) {
            isPlaying = true
            startPlayer()
        }
    }

    fun pause() {
        if (opened == null || !isPlaying) return
        isPlaying = false
        playWhenAttached = false
        handler.removeCallbacks(stuckCheck)
        route.stopMeasuring()
        mp.pause()
        saveProgress()
    }

    fun togglePlay() {
        if (isPlaying) {
            focus.cancelAutoResume()
            pause()
        } else play()
    }

    fun seekTo(ms: Long) {
        // While loading, the duration is unknown: seeking now would send the video back to the start.
        if (durationMs <= 0 && ms > 0) return
        val target = ms.coerceIn(0, maxOf(durationMs - 500, 0))
        if (hasEnded || opened == null) {
            open(index, target)
            return
        }
        positionMs = target
        mp.setTime(target, false)
    }

    fun seekBy(deltaMs: Long) = seekTo(positionMs + deltaMs)
    fun next() { if (hasNext) open(index + 1) }

    /** As in any player: first back to the start, then to the previous video. */
    fun previous() { if (positionMs > 5_000 || !hasPrevious) seekTo(0) else open(index - 1) }

    /** The first tap marks the start, the second the end, and the third clears it. */
    fun cycleLoop() {
        when {
            loopStart < 0 -> loopStart = positionMs
            loopEnd < 0 -> if (positionMs - loopStart >= 500) loopEnd = positionMs else clearLoop()
            else -> clearLoop()
        }
    }

    fun clearLoop() {
        loopStart = -1
        loopEnd = -1
    }

    fun changeAudioDelay(ms: Long) {
        audioDelayMs = ms.coerceIn(-MAX_DELAY, MAX_DELAY)
        applyAudioDelay()
    }

    fun changeBluetoothDelay(ms: Long) {
        bluetoothDelayMs = ms.coerceIn(-MAX_DELAY, MAX_DELAY)
        settings.update { it.copy(bluetoothDelayMs = bluetoothDelayMs.toInt()) }
        applyAudioDelay()
    }

    private fun totalAudioDelay() = audioDelayMs + if (bluetooth) bluetoothDelayMs - bluetoothLatencyMs else 0

    private fun readRoute() {
        bluetooth = route.bluetooth
        bluetoothLatencyMs = route.latencyMs
    }

    private fun routeChanged() {
        val before = bluetooth
        readRoute()
        if (progressed && isPlaying) route.watch()
        // Changing it makes VLC pause for an instant: not worth it for what nobody notices.
        val change = abs(totalAudioDelay() - appliedDelayMs)
        if (change >= LatencyTracker.NOTICEABLE_MS || (bluetooth != before && change > 0)) applyAudioDelay()
    }

    private fun applyAudioDelay() {
        appliedDelayMs = totalAudioDelay()
        if (opened != null) created?.setAudioDelay(appliedDelayMs * 1000)
    }

    fun changeSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms.coerceIn(-60_000, 60_000)
        created?.setSpuDelay(subtitleDelayMs * 1000)
    }

    fun applyEqualizer() {
        created?.applyEqualizer(settings.value.equalizer)
    }

    /** VLC fixes the subtitle size when it starts: the player has to be created again. */
    fun applySubtitleSize() {
        if (created == null || appliedSize == settings.value.subtitleSize) return
        val visible = layout != null
        val wasPlaying = isPlaying
        val at = positionMs
        saveProgress()
        close()
        disconnectSurface()
        created?.let(VlcCloser::release)
        created = null
        durationMs = 0
        if (visible) open(index, at, paused = !wasPlaying)
    }

    /** Temporary speed while a finger is held on the screen; null goes back to the chosen one. */
    fun holdSpeed(value: Float?) {
        if (opened != null && isPlaying) mp.rate = value ?: speed
    }

    fun changeSpeed(value: Float) {
        speed = value
        if (opened != null) mp.rate = value
    }

    fun changeScale(value: VideoScale) {
        scale = value
        created?.videoScale = value.type
    }

    fun selectAudio(id: Int) {
        created?.setAudioTrack(id)
        audioTrack = id
        chosenAudio = id
    }

    fun selectSubtitle(id: Int) {
        created?.setSpuTrack(id)
        subtitle = id
    }

    /** VLC cannot read content:// URIs, so the chosen subtitle is copied to the cache. */
    fun addSubtitle(uri: Uri): Boolean = runCatching {
        val name = displayName(uri.toString()).replace(Regex("[/\\\\]"), "_")
        val file = File(File(context.cacheDir, "subtitulos").apply { mkdirs() }, name)
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        chosenSubtitle = file
        subtitleEncoding = SubtitleEncoding.AUTO
        loadSubtitle()
    }.getOrDefault(false)

    /** The separate subtitle file in use: the chosen one, or the one VLC loads by itself because it is named like the video. Reads the disk. */
    fun subtitleFile(): File? = chosenSubtitle ?: source?.takeIf { it.startsWith("/") }?.let { Subtitles.beside(File(it)) }

    /** For garbled characters: reads the subtitle again as if it were written in [encoding]. */
    fun changeSubtitleEncoding(encoding: SubtitleEncoding) {
        subtitleEncoding = encoding
        loadSubtitle()
    }

    private fun loadSubtitle(): Boolean = runCatching {
        val raw = subtitleFile() ?: return false
        val text = Subtitles.toUtf8(raw, subtitleEncoding)
        // Subtitles that are images have no characters to fix: they go as they are.
        val ready = if (text == null) raw else File(
            File(context.cacheDir, "subtitulos").apply { mkdirs() }, "${raw.nameWithoutExtension} (${stringOf(subtitleEncoding)}).${raw.extension}",
        ).apply { writeText(text) }
        loadedSubtitle = ready
        mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(ready), true)
    }.getOrDefault(false)

    private fun stringOf(encoding: SubtitleEncoding) = encoding.charset.ifEmpty { "UTF-8" }

    private fun refreshTracks() {
        // Id -1 is "disable", which the interface already offers on its own.
        audioTracks = mp.audioTracks.orEmpty().filter { it.id != -1 }.map { Track(it.id, it.name) }
        audioTrack = mp.audioTrack
        subtitles = mp.spuTracks.orEmpty().filter { it.id != -1 }.map { Track(it.id, it.name) }
        subtitle = mp.spuTrack
    }

    /** The exact position: [positionMs] is only updated a few times per second. */
    fun exactPosition(): Long = created?.time?.takeIf { it > 0 && opened != null } ?: positionMs

    fun saveProgress() {
        val path = source ?: return
        if (durationMs > 0 && !hasEnded && !private && path.startsWith("/")) history.save(path, positionMs, durationMs)
    }

    fun release() {
        route.release()
        saveProgress()
        close()
        detach()
        focus.abandon()
        created?.let(VlcCloser::release)
        created = null
    }

    private fun visibleSize(t: IMedia.VideoTrack): Pair<Int, Int> {
        // From LeftTop onwards the video is rotated 90° (recorded with the phone upright).
        val rotated = t.orientation >= IMedia.VideoTrack.Orientation.LeftTop
        val width = if (t.sarNum > 0 && t.sarDen > 0) t.width * t.sarNum / t.sarDen else t.width
        return if (rotated) t.height to width else width to t.height
    }

    private companion object {
        const val STUCK_MS = 10_000L
        /** The first time, VLC reads the fonts before showing anything. */
        const val FIRST_STUCK_MS = 30_000L
        const val MAX_DELAY = Settings.MAX_AUDIO_DELAY.toLong()
    }

    private fun displayName(source: String): String {
        if (source.startsWith("/")) return source.substringAfterLast('/')
        val uri = Uri.parse(source)
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: context.getString(R.string.kind_video)
    }
}
