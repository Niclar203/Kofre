package io.github.niclar203.kofre

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import java.io.File
import io.github.niclar203.kofre.ui.Sharing
import io.github.niclar203.kofre.core.userText
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.core.PathRefs
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.convert.FrameGrabber
import io.github.niclar203.kofre.convert.ConvertTask
import io.github.niclar203.kofre.convert.ConvertManager
import androidx.lifecycle.lifecycleScope
import android.os.Environment
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.ThemeMode
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.VaultSession
import io.github.niclar203.kofre.player.AudioController
import io.github.niclar203.kofre.player.Playlist
import io.github.niclar203.kofre.player.VideoEngine
import io.github.niclar203.kofre.player.VideoHandoff
import io.github.niclar203.kofre.player.VlcAudioPlayer
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.VideoScreen

class VideoActivity : ComponentActivity() {

    private lateinit var engine: VideoEngine
    private lateinit var audio: AudioController
    private lateinit var settings: Settings
    private var private by mutableStateOf(false)
    private var inPip by mutableStateOf(false)
    private var resumeOnStart = false
    private var suspended = false

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = engine.togglePlay()
    }

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) pendingSubtitle = uri
    }
    private var pendingSubtitle by mutableStateOf<Uri?>(null)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        showSystemBars(false)
        ContextCompat.registerReceiver(this, pipReceiver, IntentFilter(ACTION_PIP_TOGGLE), ContextCompat.RECEIVER_NOT_EXPORTED)
        engine = VideoEngine(this)
        settings = Settings.get(this)
        audio = AudioController(applicationContext)
        startFrom(intent)

        setContent {
            val s by settings.state.collectAsState()
            AppTheme(if (s.theme == ThemeMode.OLED) ThemeMode.OLED else ThemeMode.BLACK, s.palette) {
                LaunchedEffect(s.equalizer) { engine.applyEqualizer() }
                LaunchedEffect(s.subtitleSize) { engine.applySubtitleSize() }
                LaunchedEffect(engine.isPlaying) {
                    // While paused, the screen may turn off as usual.
                    if (engine.isPlaying) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                LaunchedEffect(engine.isPlaying, engine.aspect, inPip) { if (inPip) setPictureInPictureParams(pipParams()) }
                LaunchedEffect(pendingSubtitle, engine.isPlaying) {
                    // Coming back from the picker, the video is reopening: wait until it starts.
                    val uri = pendingSubtitle
                    if (uri != null && engine.isPlaying) {
                        kotlinx.coroutines.delay(400)
                        engine.addSubtitle(uri)
                        pendingSubtitle = null
                    }
                }
                VideoScreen(
                    engine = engine,
                    inPip = inPip,
                    canPip = !private && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE),
                    onBack = ::finish,
                    onPip = { runCatching { enterPictureInPictureMode(pipParams()) } },
                    onRotate = ::rotate,
                    onPickSubtitle = {
                        VaultSession.allowBriefExit()
                        runCatching { pickSubtitle.launch(arrayOf("*/*")) }
                    },
                    onBackgroundAudio = if (private) null else ::continueAsAudio,
                    onSystemBars = ::showSystemBars,
                    settings = s,
                    onGuideSeen = { settings.update { it.copy(gestureGuideSeen = true) } },
                    onSubtitleSize = { z -> settings.update { it.copy(subtitleSize = z) } },
                    onEqualizer = { eq -> settings.update { it.copy(equalizer = eq) } },
                    onSaveFrame = ::saveFrame,
                    onCut = if (private || engine.source?.startsWith("/") != true) null else { from, to ->
                        engine.source?.let { path ->
                            ConvertManager.enqueue(this, listOf(path), ConvertTask.Cut(from, to, exact = false))
                            Sharing.toast(this, getString(R.string.cut_started))
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        startFrom(intent)
    }

    private fun startFrom(intent: Intent) {
        val internal = intent.getStringExtra(EXTRA_PATH)
        val source = internal ?: intent.data?.toString()
        if (source == null) {
            finish()
            return
        }
        // The new video replaces the one onStart would reopen.
        suspended = false
        private = internal != null && Vault.owns(this, internal)
        // A private video cannot be captured and does not appear in the recent apps list.
        if (private) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (private && !VaultSession.unlocked) return finish()
        engine.private = private
        val list = Playlist.videos.takeIf { internal != null && internal in it } ?: listOf(source)
        // Coming back from audio mode, the position it was at arrives, and the audio track and delay it had are restored.
        val startMs = intent.getLongExtra(EXTRA_START, -1).takeIf { it >= 0 }
        engine.setPlaylist(list, list.indexOf(source), startMs, if (startMs != null) VideoHandoff.take(source) else null)
    }

    override fun onStart() {
        super.onStart()
        if (private && !VaultSession.unlocked) return finish()
        if (suspended) {
            suspended = false
            engine.open(engine.index, engine.positionMs, paused = !resumeOnStart)
        }
    }

    override fun onPause() {
        super.onPause()
        // onDestroy may take seconds to arrive: another video opened meanwhile would find the decoder in use.
        if (isFinishing) engine.suspendPlayback()
    }

    override fun onStop() {
        super.onStop()
        if (!isFinishing) {
            resumeOnStart = engine.isPlaying && !inPip
            suspended = !engine.hasEnded && engine.error == null
            engine.suspendPlayback()
        }
    }

    override fun onDestroy() {
        unregisterReceiver(pipReceiver)
        engine.release()
        audio.disconnect()
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    private fun pipParams(): PictureInPictureParams {
        val (w, h) = engine.aspect ?: (16 to 9)
        // Android only accepts aspect ratios between 1:2.39 and 2.39:1.
        val ratio = w.toFloat() / h
        val safe = when {
            ratio > 2.39f -> Rational(239, 100)
            ratio < 1 / 2.39f -> Rational(100, 239)
            else -> Rational(w, h)
        }
        val toggle = PendingIntent.getBroadcast(
            this, 0, Intent(ACTION_PIP_TOGGLE).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE,
        )
        val label = getString(if (engine.isPlaying) R.string.pause else R.string.play)
        val icon = Icon.createWithResource(this, if (engine.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        return PictureInPictureParams.Builder()
            .setAspectRatio(safe)
            .setActions(listOf(RemoteAction(icon, label, label, toggle)))
            .build()
    }

    private fun rotate() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    /** Saves what is on screen as a photo. A private video leaves the photo in the private folder. */
    private fun saveFrame() {
        val source = engine.source ?: return
        val at = engine.exactPosition()
        val name = engine.title.substringBeforeLast('.').replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { getString(R.string.kind_video) }.take(120) + " " + Format.duration(at).replace(':', '.')
        val hidden = private
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val temp = File(cacheDir, "cuadro-${System.nanoTime()}.jpg")
                    try {
                        if (!FrameGrabber.grab(applicationContext, source, at, temp)) throw UserError(R.string.err_frame)
                        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), getString(R.string.dir_frames))
                        if (hidden) {
                            val now = System.currentTimeMillis()
                            temp.inputStream().use { Vault.get(applicationContext).receive("$name.jpg", File(dir, "$name.jpg").path, now, now, temp.length(), it) }
                        } else {
                            if (!dir.isDirectory && !dir.mkdirs()) throw UserError(R.string.err_mkdir)
                            val target = FileOps.uniqueTarget(dir, "$name.jpg")
                            temp.copyTo(target)
                            PathRefs.rescan(applicationContext, listOf(target))
                        }
                    } finally {
                        temp.delete()
                    }
                }
            }
            Sharing.toast(this@VideoActivity, saved.fold({ getString(if (hidden) R.string.frame_saved_vault else R.string.frame_saved) }, { it.userText(this@VideoActivity) }))
        }
    }

    /** Keeps playing the video's sound with the screen off, from the same point. */
    private fun continueAsAudio() {
        val source = engine.source ?: return
        // The exact position, not the last one drawn: back in the video it must continue right there.
        val position = engine.exactPosition()
        val track = engine.audioTrack.takeIf { it >= 0 && engine.audioTracks.size > 1 }
        VideoHandoff.put(source, VideoHandoff.Choice(track, engine.audioDelayMs))
        val item = VlcAudioPlayer.mediaItem(source, engine.title.substringBeforeLast('.'), durationMs = engine.durationMs)
        engine.suspendPlayback()
        audio.playItems(listOf(item), 0, position, onSent = ::finish)
    }

    private fun showSystemBars(show: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (show) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        private const val EXTRA_PATH = "ruta"
        private const val EXTRA_START = "desde"
        private const val ACTION_PIP_TOGGLE = "io.github.niclar203.kofre.PIP"

        /** With [startMs], starts at that point instead of where it was left last time. */
        fun open(context: Context, path: String, playlist: List<String> = listOf(path), startMs: Long? = null) {
            Playlist.videos = playlist
            val intent = Intent(context, VideoActivity::class.java).putExtra(EXTRA_PATH, path)
            if (startMs != null) intent.putExtra(EXTRA_START, startMs)
            context.startActivity(intent)
        }
    }
}
