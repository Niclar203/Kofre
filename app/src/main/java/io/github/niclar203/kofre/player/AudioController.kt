package io.github.niclar203.kofre.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.niclar203.kofre.core.MediaFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AudioState(
    val source: String? = null,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val durationMs: Long = 0,
    val queue: List<MediaItem> = emptyList(),
    val index: Int = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val error: String? = null,
)

/** Bridge between the interface and [AudioService]. Always used from the main thread. */
class AudioController(private val context: Context) : Player.Listener {

    private val _state = MutableStateFlow(AudioState())
    val state: StateFlow<AudioState> = _state

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, AudioService::class.java))
        val connecting = MediaController.Builder(context, token).buildAsync()
        future = connecting
        connecting.addListener({
            if (future !== connecting) return@addListener
            val ready = runCatching { connecting.get() }.getOrNull()
            if (ready == null) {
                future = null
                return@addListener
            }
            controller = ready
            ready.addListener(this)
            publish()
            pending.toList().also { pending.clear() }.forEach { it(ready) }
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        controller?.removeListener(this)
        controller = null
        pending.clear()
        future?.let(MediaController::releaseFuture)
        future = null
    }

    private fun run(action: (MediaController) -> Unit) {
        val ready = controller
        if (ready != null) action(ready) else {
            pending += action
            connect()
        }
    }

    fun play(files: List<MediaFile>, start: Int) = playItems(
        files.map { VlcAudioPlayer.mediaItem(it.path, it.displayTitle, it.artist, it.album, it.durationMs) }, start, 0,
    )

    fun playShuffled(files: List<MediaFile>) {
        run { it.shuffleModeEnabled = true }
        play(files, files.indices.random())
    }

    /** [onSent] tells when the service has received the order and the screen can be closed. */
    fun playItems(items: List<MediaItem>, start: Int, positionMs: Long, onSent: () -> Unit = {}) = run {
        it.setMediaItems(items, start, positionMs)
        it.prepare()
        it.play()
        onSent()
    }

    fun enqueue(files: List<MediaFile>) = run {
        val wasEmpty = it.mediaItemCount == 0
        it.addMediaItems(files.map { f -> VlcAudioPlayer.mediaItem(f.path, f.displayTitle, f.artist, f.album, f.durationMs) })
        if (wasEmpty) {
            it.prepare()
            it.play()
        }
    }

    fun togglePlay() = run {
        when {
            it.isPlaying || (it.playWhenReady && it.playbackState == Player.STATE_BUFFERING) -> it.pause()
            it.playbackState == Player.STATE_ENDED -> {
                it.seekTo(0)
                it.play()
            }
            else -> {
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                it.play()
            }
        }
    }

    fun next() = run { it.seekToNext() }
    fun previous() = run { it.seekToPrevious() }
    fun seekTo(ms: Long) = run { it.seekTo(ms) }
    fun jumpTo(index: Int) = run {
        it.seekTo(index, 0)
        if (it.playbackState == Player.STATE_IDLE) it.prepare()
        it.play()
    }

    fun removeAt(index: Int) = run { it.removeMediaItem(index) }
    fun setSpeed(speed: Float) = run { it.setPlaybackSpeed(speed) }
    fun toggleShuffle() = run { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = run {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun close() = run {
        it.stop()
        it.clearMediaItems()
    }

    fun position(): Long = controller?.currentPosition ?: 0

    /**
     * To hand what is playing over to the video screen. If it was the only thing in the queue, it is closed (and the
     * notification removed); if there was more, it is only paused. Returns true if it was closed.
     */
    fun leaveForVideo(): Boolean {
        val alone = (controller?.mediaItemCount ?: 0) <= 1
        run { if (alone) { it.stop(); it.clearMediaItems() } else it.pause() }
        return alone
    }

    override fun onEvents(player: Player, events: Player.Events) = publish()

    override fun onPlayerError(error: PlaybackException) = publish()

    private fun publish() {
        val c = controller ?: return
        val previous = _state.value
        val count = c.mediaItemCount
        val queue = List(count) { c.getMediaItemAt(it) }
        _state.value = AudioState(
            source = c.currentMediaItem?.mediaId,
            title = c.mediaMetadata.title?.toString() ?: c.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),
            artist = c.mediaMetadata.artist?.toString().orEmpty(),
            isPlaying = c.playWhenReady && c.playbackState != Player.STATE_ENDED && c.playbackState != Player.STATE_IDLE,
            durationMs = c.duration.coerceAtLeast(0),
            queue = if (queue == previous.queue) previous.queue else queue,
            index = c.currentMediaItemIndex,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode,
            speed = c.playbackParameters.speed,
            error = c.playerError?.message,
        )
    }
}
