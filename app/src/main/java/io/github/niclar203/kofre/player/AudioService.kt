package io.github.niclar203.kofre.player

import io.github.niclar203.kofre.core.WatchHistory
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.niclar203.kofre.HomeActivity
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps music playing with the screen off and publishes the control notification. */
@OptIn(UnstableApi::class)
class AudioService : MediaSessionService() {

    private var session: MediaSession? = null
    private var player: VlcAudioPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val store by lazy { QueueStore(this) }
    private var restored = false

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate() {
        super.onCreate()
        val openPlayer = PendingIntent.getActivity(
            this, 0,
            Intent(this, HomeActivity::class.java).setAction(HomeActivity.ACTION_NOW_PLAYING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val player = VlcAudioPlayer(this)
        this.player = player
        scope.launch { Settings.get(this@AudioService).state.collect { player.equalizer = it.equalizer } }
        player.memory = object : VlcAudioPlayer.Memory {
            private val history = WatchHistory.audio(this@AudioService)
            private val on get() = Settings.get(this@AudioService).value.resumeAudio
            override fun resume(path: String) = if (on) history.position(path) else 0
            override fun save(path: String, positionMs: Long, durationMs: Long) { if (on) history.save(path, positionMs, durationMs) }
        }
        keepQueue(player)
        runSleepTimer(player)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openPlayer)
            .setCallback(Callback())
            .build()
    }

    /** Restores the last queue and keeps saving it with every change. */
    private fun keepQueue(player: VlcAudioPlayer) {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { store.read() }
            if (saved != null && player.mediaItemCount == 0) {
                player.setMediaItems(saved.songs.map { it.toItem() }, saved.index, saved.positionMs)
                player.repeatMode = saved.repeat
                player.setPlaybackSpeed(saved.speed)
            }
            restored = true
        }
        var pending: Job? = null
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (!restored) return
                val relevant = events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                )
                if (!relevant) return
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) player.rememberPosition()
                pending?.cancel()
                pending = scope.launch {
                    delay(500)
                    save(player)
                }
            }
        })
        scope.launch {
            while (true) {
                delay(20_000)
                // In case the phone suddenly turns off halfway through an audiobook.
                if (player.isPlaying) {
                    save(player)
                    player.rememberPosition()
                }
            }
        }
    }

    private suspend fun save(player: VlcAudioPlayer) {
        val snapshot = store.snapshot(player)
        withContext(Dispatchers.IO) { store.write(snapshot) }
    }

    private fun runSleepTimer(player: VlcAudioPlayer) {
        scope.launch {
            SleepTimer.mode.collectLatest { mode ->
                if (mode !is SleepTimer.Mode.At) return@collectLatest
                delay(SleepTimer.remaining())
                player.pause()
                SleepTimer.cancel()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        // The service is destroyed right away: there is no time to do it on another thread here.
        player?.let { if (restored) store.write(store.snapshot(it)) }
        player = null
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private inner class Callback : MediaSession.Callback {
        // Only this app and the system's trusted controllers can control playback.
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            if (controller.packageName == packageName || controller.isTrusted) super.onConnect(session, controller)
            else MediaSession.ConnectionResult.reject()

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            // The mediaId already holds the path; there is nothing else to resolve.
            if (controller.packageName == packageName) Futures.immediateFuture(mediaItems)
            else Futures.immediateFuture(mutableListOf())
    }
}
