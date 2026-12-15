package io.github.niclar203.kofre.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.core.MediaTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.MediaPlayer
import java.io.ByteArrayOutputStream

/**
 * Media3 audio player that uses libVLC inside. That way the notification, the lock screen and
 * headphones work with any format VLC understands.
 *
 * Each item's `mediaId` is the file path (or its content:// URI).
 */
@OptIn(UnstableApi::class)
class VlcAudioPlayer(private val context: Context) : SimpleBasePlayer(Looper.getMainLooper()) {

    private data class Entry(val uid: Long, val item: MediaItem, val durationMs: Long = 0, val cover: ByteArray? = null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    // Created when something plays, not when the app opens: loading libVLC is slow and uses memory.
    private val lazyPlayer = lazy { MediaPlayer(Vlc.get(context)).also(::listen).also { it.applyEqualizer(equalizer) } }
    private val mp by lazyPlayer
    private val focus = AudioFocus(
        context, movie = false,
        isPlaying = { playWhenReady },
        pause = { setPlaying(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS); invalidateState() },
        resume = { setPlaying(true, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS); invalidateState() },
        duck = { if (started) mp.volume = if (it) 30 else 100 },
    )

    /** Can be changed while playing. */
    var equalizer: EqualizerSettings = EqualizerSettings()
        set(value) {
            if (field == value) return
            field = value
            if (lazyPlayer.isInitialized()) mp.applyEqualizer(value)
        }

    /** Where each long audio was left. */
    interface Memory {
        /** 0 to start from the beginning. */
        fun resume(path: String): Long
        fun save(path: String, positionMs: Long, durationMs: Long)
    }

    var memory: Memory? = null

    /** What is actually playing: when something is removed from the queue, [queue] and [index] change before it stops. */
    private var loaded: Entry? = null

    private var nextUid = 1L
    private var queue = listOf<Entry>()
    private var originalOrder = listOf<Long>()
    private var index = 0
    private var playWhenReady = false
    private var playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    private var playbackState = Player.STATE_IDLE
    private var repeat = Player.REPEAT_MODE_OFF
    private var shuffle = false
    private var speed = 1f
    private var error: PlaybackException? = null

    private var source: VlcSource? = null
    private var started = false
    private var anchorPosition = 0L
    private var anchorTime = 0L
    private var ticking = false
    private var coverJob: Job? = null

    private fun listen(player: MediaPlayer) {
        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    setAnchor(anchorPosition, running = true)
                    playbackState = Player.STATE_READY
                    if (speed != 1f) mp.rate = speed
                    invalidateState()
                }
                MediaPlayer.Event.Paused -> setAnchor(position(), running = false)
                MediaPlayer.Event.TimeChanged -> if (ticking) setAnchor(event.timeChanged, running = true)
                MediaPlayer.Event.LengthChanged -> updateCurrent { it.copy(durationMs = event.lengthChanged) }
                MediaPlayer.Event.EndReached -> onTrackEnded()
                MediaPlayer.Event.EncounteredError -> onTrackFailed()
            }
        }
    }

    private fun position(): Long =
        if (ticking) anchorPosition + ((SystemClock.elapsedRealtime() - anchorTime) * speed).toLong() else anchorPosition

    private fun setAnchor(position: Long, running: Boolean) {
        anchorPosition = position.coerceAtLeast(0)
        anchorTime = SystemClock.elapsedRealtime()
        ticking = running
    }

    private fun updateCurrent(change: (Entry) -> Entry) {
        val current = queue.getOrNull(index) ?: return
        val next = change(current)
        queue = queue.toMutableList().also { it[index] = next }
        if (loaded?.uid == next.uid) loaded = next
        invalidateState()
    }

    // region State

    override fun getState(): State {
        val commands = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_RELEASE,
            COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_MEDIA_ITEM,
            COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD,
            COMMAND_SET_REPEAT_MODE, COMMAND_SET_SHUFFLE_MODE, COMMAND_SET_SPEED_AND_PITCH,
            COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS,
            COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA, COMMAND_GET_AUDIO_ATTRIBUTES,
        ).build()
        val playlist = queue.map { entry ->
            val metadata = entry.item.mediaMetadata.let {
                if (entry.cover == null) it
                else it.buildUpon().setArtworkData(entry.cover, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
            }
            MediaItemData.Builder(entry.uid)
                .setMediaItem(entry.item)
                .setMediaMetadata(metadata)
                .setIsSeekable(true)
                .setDurationUs(if (entry.durationMs > 0) entry.durationMs * 1000 else C.TIME_UNSET)
                .build()
        }
        return State.Builder()
            .setAvailableCommands(commands)
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(if (queue.isEmpty()) 0 else index)
            .setPlaybackState(if (queue.isEmpty()) Player.STATE_IDLE else playbackState)
            .setPlayWhenReady(playWhenReady, playWhenReadyReason)
            .setContentPositionMs { position() }
            .setRepeatMode(repeat)
            .setShuffleModeEnabled(shuffle)
            .setPlaybackParameters(PlaybackParameters(speed))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build())
            .setPlayerError(if (playbackState == Player.STATE_IDLE) error else null)
            .build()
    }

    // endregion
    // region Loading and moving on

    /** With [resume], starting from 0 means "where it was left", if it was a long audio. */
    private fun load(newIndex: Int, from: Long, resume: Boolean = true) {
        unload()
        if (queue.isEmpty()) {
            playbackState = Player.STATE_IDLE
            return
        }
        index = newIndex.coerceIn(queue.indices)
        val entry = queue[index]
        val startMs = if (from == 0L && resume && entry.item.mediaId.startsWith("/")) memory?.resume(entry.item.mediaId) ?: 0 else from
        loaded = entry
        setAnchor(startMs, running = false)
        error = null
        try {
            val opened = VlcSource.open(context, queue[index].item.mediaId)
            source = opened
            opened.media.addOption(":no-video")
            // Without a screen there are no subtitles: that way VLC does not look for subtitle files in the folder or prepare the fonts
            // that many MKV files carry, which on a modest phone delay the start or cut it off.
            opened.media.addOption(":no-spu")
            opened.media.addOption(":no-sub-autodetect-file")
            // A video switched to audio plays with the track that was being heard, not the default one.
            VideoHandoff.peek(entry.item.mediaId)?.audioTrack?.let { opened.media.addOption(":audio-track-id=$it") }
            if (startMs > 0) opened.media.addOption(":start-time=${startMs / 1000.0}")
            mp.media = opened.media
            // Paused: it is left ready and VLC does not start until the user presses play.
            playbackState = if (playWhenReady) Player.STATE_BUFFERING else Player.STATE_READY
            if (playWhenReady) startVlc()
            loadCover()
        } catch (_: Exception) {
            onTrackFailed()
        }
    }

    private fun startVlc() {
        if (!focus.request()) {
            playWhenReady = false
            playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
            playbackState = Player.STATE_READY
            return
        }
        started = true
        mp.volume = 100
        mp.play()
    }

    /** Notes where it is. Also called every so often while playing, in case the phone suddenly turns off. */
    fun rememberPosition() {
        val entry = loaded ?: return
        if (started && entry.durationMs > 0 && entry.item.mediaId.startsWith("/")) memory?.save(entry.item.mediaId, position(), entry.durationMs)
    }

    private fun unload() {
        coverJob?.cancel()
        rememberPosition()
        loaded = null
        ticking = false
        if (started) mp.stop()
        started = false
        source?.release()
        source = null
    }

    private fun setPlaying(play: Boolean, reason: Int) {
        playWhenReady = play
        playWhenReadyReason = reason
        when {
            queue.isEmpty() || playbackState == Player.STATE_IDLE -> Unit
            playbackState == Player.STATE_ENDED -> if (play) load(index, 0)
            play && !started -> {
                playbackState = Player.STATE_BUFFERING
                startVlc()
            }
            play -> if (focus.request()) mp.play() else playWhenReady = false
            started -> {
                setAnchor(position(), running = false)
                mp.pause()
            }
        }
    }

    private fun onTrackEnded() {
        // Fully finished: next time, from the beginning.
        loaded?.let { setAnchor(it.durationMs, running = false) }
        when {
            SleepTimer.consumeEndOfTrack() -> {
                playWhenReady = false
                playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                load(if (index < queue.lastIndex) index + 1 else index, 0)
                focus.abandon()
            }
            repeat == Player.REPEAT_MODE_ONE -> load(index, 0, resume = false)
            index < queue.lastIndex -> load(index + 1, 0)
            repeat == Player.REPEAT_MODE_ALL -> load(0, 0)
            else -> {
                unload()
                setAnchor(queue.getOrNull(index)?.durationMs ?: 0, running = false)
                playbackState = Player.STATE_ENDED
                focus.abandon()
            }
        }
        invalidateState()
    }

    private fun onTrackFailed() {
        val name = queue.getOrNull(index)?.item?.mediaMetadata?.title ?: ""
        unload()
        focus.abandon()
        playWhenReady = false
        error = PlaybackException(context.getString(R.string.err_play_audio, name), null, PlaybackException.ERROR_CODE_DECODING_FAILED)
        playbackState = Player.STATE_IDLE
        invalidateState()
    }

    private fun loadCover() {
        val entry = queue[index]
        if (entry.cover != null || !entry.item.mediaId.startsWith("/")) return
        coverJob = scope.launch {
            val cover = withContext(Dispatchers.IO) { readCover(entry.item.mediaId) } ?: return@launch
            if (queue.getOrNull(index)?.uid == entry.uid) updateCurrent { it.copy(cover = cover) }
        }
    }

    private fun readCover(path: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val raw = retriever.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    // endregion
    // region Media3 commands

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (!playWhenReady) focus.cancelAutoResume()
        setPlaying(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        return done()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        // Changing the queue with something already loaded leaves everything ready: no need to load it twice.
        if (playbackState == Player.STATE_IDLE) load(index, anchorPosition)
        return done()
    }

    override fun handleStop(): ListenableFuture<*> {
        setAnchor(position(), running = false)
        unload()
        focus.abandon()
        playbackState = Player.STATE_IDLE
        return done()
    }

    override fun handleRelease(): ListenableFuture<*> {
        unload()
        focus.abandon()
        scope.cancel()
        if (lazyPlayer.isInitialized()) {
            mp.setEventListener(null)
            mp.release()
        }
        return done()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (queue.isEmpty()) return done()
        val target = if (mediaItemIndex == C.INDEX_UNSET) index else mediaItemIndex
        val position = if (positionMs == C.TIME_UNSET) 0 else positionMs
        if (target == index && started && playbackState != Player.STATE_ENDED) {
            mp.setTime(position, false)
            setAnchor(position, running = ticking)
        } else if (playbackState == Player.STATE_IDLE) {
            index = target
            setAnchor(position, running = false)
        } else {
            load(target, position)
        }
        return done()
    }

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val wasIdle = playbackState == Player.STATE_IDLE
        queue = mediaItems.map(::entry)
        originalOrder = queue.map { it.uid }
        index = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, maxOf(queue.lastIndex, 0))
        if (shuffle) shuffleKeepingCurrent()
        val start = if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs
        if (wasIdle) setAnchor(start, running = false) else load(index, start)
        return done()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        val added = mediaItems.map(::entry)
        val at = index.coerceIn(0, queue.size)
        val wasEmpty = queue.isEmpty()
        queue = queue.take(at) + added + queue.drop(at)
        originalOrder = originalOrder + added.map { it.uid }
        if (!wasEmpty && at <= this.index) this.index += added.size
        return done()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val end = toIndex.coerceAtMost(queue.size)
        if (fromIndex >= end) return done()
        val removesCurrent = index in fromIndex until end
        val removed = queue.subList(fromIndex, end).map { it.uid }.toSet()
        queue = queue.filter { it.uid !in removed }
        originalOrder = originalOrder.filter { it !in removed }
        when {
            queue.isEmpty() -> {
                unload()
                focus.abandon()
                index = 0
                setAnchor(0, running = false)
                playbackState = Player.STATE_IDLE
            }
            removesCurrent -> {
                val next = fromIndex.coerceAtMost(queue.lastIndex)
                if (playbackState == Player.STATE_IDLE) index = next else load(next, 0)
            }
            index >= end -> index -= removed.size
        }
        return done()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repeat = repeatMode
        return done()
    }

    /** The real queue is shuffled, so "next" on screen and in the notification match. */
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        if (shuffle == shuffleModeEnabled) return done()
        shuffle = shuffleModeEnabled
        if (queue.isEmpty()) return done()
        if (shuffle) {
            shuffleKeepingCurrent()
        } else {
            val current = queue[index].uid
            val order = originalOrder.withIndex().associate { it.value to it.index }
            queue = queue.sortedBy { order[it.uid] ?: Int.MAX_VALUE }
            index = queue.indexOfFirst { it.uid == current }
        }
        return done()
    }

    private fun shuffleKeepingCurrent() {
        val current = queue.getOrNull(index) ?: return
        queue = listOf(current) + queue.filter { it.uid != current.uid }.shuffled()
        index = 0
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        setAnchor(position(), running = ticking)
        speed = playbackParameters.speed.coerceIn(0.25f, 4f)
        if (started) mp.rate = speed
        return done()
    }

    private fun entry(item: MediaItem): Entry = Entry(
        uid = nextUid++,
        item = item,
        durationMs = item.mediaMetadata.durationMs ?: 0,
    )

    // endregion

    companion object {
        fun mediaItem(source: String, title: String, artist: String = "", album: String = "", durationMs: Long = 0): MediaItem =
            MediaItem.Builder()
                .setMediaId(source)
                .setMimeType(MediaTypes.mimeOf(source))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title)
                        .setArtist(artist.ifBlank { null })
                        .setAlbumTitle(album.ifBlank { null })
                        .setDurationMs(durationMs.takeIf { it > 0 })
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build()
                )
                .build()
    }
}
