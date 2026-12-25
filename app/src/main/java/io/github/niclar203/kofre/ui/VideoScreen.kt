package io.github.niclar203.kofre.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.niclar203.kofre.core.SubtitleEncoding
import androidx.compose.runtime.produceState
import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.accessibility.AccessibilityManager
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.SettingsData
import io.github.niclar203.kofre.core.SubtitleSize
import io.github.niclar203.kofre.player.VideoEngine
import io.github.niclar203.kofre.player.VideoScale
import kotlinx.coroutines.delay
import org.videolan.libvlc.util.VLCVideoLayout
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class Panel { SPEED, AUDIO, SUBTITLES, SCALE, MORE, EQUALIZER }
private enum class Drag { SEEK, BRIGHTNESS, VOLUME }
private data class Hint(val icon: ImageVector?, val text: String, val token: Long = System.nanoTime())

val playbackSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)
@Composable
fun speedLabel(speed: Float): String = if (speed == 1f) stringResource(R.string.size_normal) else speedText(speed)

internal fun speedText(speed: Float): String = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }.format(speed) + "×"

@Composable
fun VideoScreen(
    engine: VideoEngine,
    inPip: Boolean,
    canPip: Boolean,
    onBack: () -> Unit,
    onPip: () -> Unit,
    onRotate: () -> Unit,
    onPickSubtitle: () -> Unit,
    /** null for private videos: their name would show in the notification. */
    onBackgroundAudio: (() -> Unit)?,
    onSystemBars: (Boolean) -> Unit,
    settings: SettingsData = SettingsData(),
    onGuideSeen: () -> Unit = {},
    onEqualizer: (EqualizerSettings) -> Unit = {},
    onSubtitleSize: (SubtitleSize) -> Unit = {},
    onSaveFrame: () -> Unit = {},
    /** null if the video cannot be trimmed from here. */
    onCut: ((Long, Long) -> Unit)? = null,
) {
    // With a screen reader the controls do not hide: there would be no way to find them again.
    val spoken = rememberScreenReader()
    val lockedText = stringResource(R.string.screen_locked)
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var hint by remember { mutableStateOf<Hint?>(null) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var touches by remember { mutableIntStateOf(0) }

    LaunchedEffect(controls, engine.isPlaying, panel, scrubbing, touches) {
        if (controls && engine.isPlaying && panel == null && scrubbing == null && !spoken) {
            delay(3500)
            controls = false
        }
    }
    LaunchedEffect(controls, locked, inPip) { onSystemBars(controls && !locked && !inPip) }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(900)
            hint = null
        }
    }
    LaunchedEffect(engine.resumedFrom) {
        if (engine.resumedFrom > 0) {
            delay(6000)
            engine.resumedFrom = 0
        }
    }
    BackHandler(enabled = panel != null || locked) {
        if (panel != null) panel = null else hint = Hint(Icons.Rounded.Lock, lockedText)
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            key(engine.viewKey) {
                AndroidView(
                    factory = { VLCVideoLayout(it) },
                    update = { engine.attach(it) },
                    onRelease = { engine.detach(it) },
                    modifier = Modifier.fillMaxSize().onSizeChanged { engine.surfaceResized() },
                )
            }
            if (inPip) return@Box

            GestureLayer(
                engine = engine,
                enabled = !locked && panel == null,
                drags = settings.gestures,
                skipSeconds = settings.skipSeconds,
                onTap = {
                    if (panel != null) panel = null else controls = !controls
                },
                onHint = { hint = it },
            )

            if (engine.isBuffering && engine.error == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }

            hint?.let { HintBubble(it, Modifier.align(Alignment.Center)) }

            AnimatedVisibility(controls && panel == null && engine.error == null, enter = fadeIn(), exit = fadeOut()) {
                if (locked) {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
                        Button(onClick = { locked = false }, Modifier.align(Alignment.BottomCenter).padding(24.dp)) {
                            Icon(Icons.Rounded.LockOpen, null)
                            Text(stringResource(R.string.unlock), Modifier.padding(start = 8.dp))
                        }
                    }
                } else {
                    Controls(
                        engine = engine,
                        scrubbing = scrubbing,
                        onScrub = { scrubbing = it },
                        canPip = canPip,
                        onBack = onBack,
                        onPip = onPip,
                        onRotate = onRotate,
                        onBackgroundAudio = onBackgroundAudio,
                        onLock = { locked = true },
                        onPanel = { panel = it },
                        onTouch = { touches++ },
                    )
                }
            }

            AnimatedVisibility(
                engine.resumedFrom > 0 && engine.error == null && !locked,
                Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.systemBars).padding(top = 72.dp),
                enter = fadeIn(), exit = fadeOut(),
            ) {
                Surface(color = if (LocalOled.current) Color.Black else if (LocalPoster.current == null) Color(0xE6232C30) else Ink.Black, contentColor = Color.White, shape = corner(24.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.resumed), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = {
                            engine.resumedFrom = 0
                            engine.seekTo(0)
                        }) { Text(stringResource(R.string.from_start)) }
                    }
                }
            }

            engine.error?.let { message ->
                Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(message, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                        if (engine.hasNext) Button(onClick = engine::next) { Text(stringResource(R.string.next_video)) }
                    }
                }
            }

            AnimatedVisibility(
                panel != null, Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                var shown by remember { mutableStateOf(panel) }
                if (panel != null) shown = panel
                shown?.let { OptionsPanel(it, engine, onPickSubtitle, settings.equalizer, onEqualizer, settings.subtitleSize, onSubtitleSize, { next -> panel = next }, onSaveFrame, onCut) { panel = null } }
            }
            if (!settings.gestureGuideSeen && settings.gestures && !spoken) GestureGuide(settings.skipSeconds, onGuideSeen)
        }
    }
}

@Composable
private fun GestureLayer(engine: VideoEngine, enabled: Boolean, drags: Boolean, skipSeconds: Int, onTap: () -> Unit, onHint: (Hint) -> Unit) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val tap by rememberUpdatedState(onTap)
    val show by rememberUpdatedState(onHint)
    val skip by rememberUpdatedState(skipSeconds)
    var holding by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(enabled, drags) {
                detectTapGestures(
                    onPress = {
                        tryAwaitRelease()
                        if (holding) {
                            holding = false
                            engine.holdSpeed(null)
                        }
                    },
                    onLongPress = if (!enabled || !drags) null else { _ ->
                        if (engine.isPlaying) {
                            holding = true
                            engine.holdSpeed(2f)
                            show(Hint(Icons.Rounded.Speed, "2×"))
                        }
                    },
                    onTap = { tap() },
                    onDoubleTap = if (!enabled) null else { offset ->
                        when {
                            offset.x < size.width * 0.35f -> {
                                engine.seekBy(-skip * 1000L)
                                show(Hint(Icons.Rounded.FastRewind, "−$skip s"))
                            }
                            offset.x > size.width * 0.65f -> {
                                engine.seekBy(skip * 1000L)
                                show(Hint(Icons.Rounded.FastForward, "+$skip s"))
                            }
                            else -> engine.togglePlay()
                        }
                    },
                )
            }
            .pointerInput(enabled, drags) {
                if (!enabled || !drags) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // The edges belong to the system gestures (back, notification shade).
                    val edge = 24.dp.toPx()
                    if (down.position.y < edge || down.position.y > size.height - edge) return@awaitEachGesture
                    var total = androidx.compose.ui.geometry.Offset.Zero
                    val start = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        total = over
                        change.consume()
                    } ?: return@awaitEachGesture
                    val mode = when {
                        abs(total.x) > abs(total.y) -> Drag.SEEK
                        down.position.x < size.width / 2 -> Drag.BRIGHTNESS
                        else -> Drag.VOLUME
                    }
                    val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    var volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                    var brightness = currentBrightness(context)
                    val origin = engine.positionMs
                    var seek = 0f
                    if (holding) {
                        holding = false
                        engine.holdSpeed(null)
                    }
                    val finished = drag(start.id) { change ->
                        val delta = change.positionChange()
                        change.consume()
                        when (mode) {
                            Drag.SEEK -> if (engine.durationMs > 0) {
                                // The full width equals 2 minutes, or the whole video if it is shorter.
                                seek += delta.x / size.width * minOf(engine.durationMs, 120_000L)
                                val target = (origin + seek.toLong()).coerceIn(0, engine.durationMs)
                                val sign = if (target >= origin) "+" else "−"
                                show(Hint(null, "${Format.duration(target)}  ($sign${Format.duration(abs(target - origin))})"))
                            }
                            Drag.BRIGHTNESS -> {
                                brightness = (brightness - delta.y / size.height * 1.2f).coerceIn(0.01f, 1f)
                                setBrightness(context, brightness)
                                show(Hint(Icons.Rounded.BrightnessMedium, "${(brightness * 100).roundToInt()} %"))
                            }
                            Drag.VOLUME -> {
                                volume = (volume - delta.y / size.height * 1.2f * maxVolume).coerceIn(0f, maxVolume.toFloat())
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.roundToInt(), 0)
                                show(Hint(Icons.AutoMirrored.Rounded.VolumeUp, "${(volume / maxVolume * 100).roundToInt()} %"))
                            }
                        }
                    }
                    if (finished && mode == Drag.SEEK && seek != 0f) engine.seekTo(origin + seek.toLong())
                }
            }
    )
}

private fun currentBrightness(context: Context): Float {
    val own = (context as? Activity)?.window?.attributes?.screenBrightness ?: -1f
    if (own >= 0) return own
    val system = android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
    return (system / 255f).coerceIn(0.01f, 1f)
}

private fun setBrightness(context: Context, value: Float) {
    val window = (context as? Activity)?.window ?: return
    window.attributes = window.attributes.apply { screenBrightness = value }
}

@Composable
private fun HintBubble(hint: Hint, modifier: Modifier) {
    Row(
        modifier.background(Color(0xB3000000), corner(24.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        hint.icon?.let { Icon(it, null) }
        Text(hint.text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun Controls(
    engine: VideoEngine,
    scrubbing: Float?,
    onScrub: (Float?) -> Unit,
    canPip: Boolean,
    onBack: () -> Unit,
    onPip: () -> Unit,
    onRotate: () -> Unit,
    onBackgroundAudio: (() -> Unit)?,
    onLock: () -> Unit,
    onPanel: (Panel) -> Unit,
    onTouch: () -> Unit,
) {
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent)))
                .windowInsetsPadding(insets).padding(start = 4.dp, end = 4.dp, bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onClick = onBack)
            Text(
                engine.title, Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (onBackgroundAudio != null) ControlButton(Icons.Rounded.Headphones, stringResource(R.string.background_audio), onClick = onBackgroundAudio)
            if (canPip) ControlButton(Icons.Rounded.PictureInPictureAlt, stringResource(R.string.pip), onClick = onPip)
            ControlButton(Icons.Rounded.Lock, stringResource(R.string.lock_screen), onClick = onLock)
        }

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), 32) { onTouch(); engine.previous() }
            IconButton(
                onClick = { onTouch(); engine.togglePlay() }, Modifier.size(72.dp).background(if (LocalPoster.current == null) Color(0x80000000) else Ink.Red, CircleShape),
            ) {
                val (icon, label) = when {
                    engine.hasEnded -> Icons.Rounded.Replay to R.string.replay
                    engine.isPlaying -> Icons.Rounded.Pause to R.string.pause
                    else -> Icons.Rounded.PlayArrow to R.string.play
                }
                Icon(icon, stringResource(label), Modifier.size(44.dp), tint = Color.White)
            }
            ControlButton(Icons.Rounded.SkipNext, stringResource(R.string.next), 32, enabled = engine.hasNext) { onTouch(); engine.next() }
        }

        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                .windowInsetsPadding(insets).padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 4.dp),
        ) {
            val duration = engine.durationMs
            val shownPosition = scrubbing?.let { (it * duration).toLong() } ?: engine.positionMs
            var last by remember { mutableFloatStateOf(0f) }
            val positionLabel = stringResource(R.string.position)
            val positionText = "${Format.duration(shownPosition)} / ${Format.duration(duration)}"
            if (engine.loopStart >= 0) Text(
                if (engine.loopEnd > 0) stringResource(R.string.loop_on, Format.duration(engine.loopStart), Format.duration(engine.loopEnd))
                else stringResource(R.string.loop_half, Format.duration(engine.loopStart)),
                style = MaterialTheme.typography.labelMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(Format.duration(shownPosition), style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = scrubbing ?: if (duration > 0) (engine.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    onValueChange = {
                        last = it
                        onScrub(it)
                    },
                    onValueChangeFinished = {
                        engine.seekTo((last * duration).toLong())
                        onScrub(null)
                    },
                    enabled = duration > 0,
                    modifier = Modifier.weight(1f).semantics { contentDescription = positionLabel; stateDescription = positionText },
                )
                Text(Format.duration(duration), style = MaterialTheme.typography.labelLarge)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ControlButton(Icons.Rounded.Speed, stringResource(R.string.speed)) { onPanel(Panel.SPEED) }
                ControlButton(Icons.Rounded.Audiotrack, stringResource(R.string.audio_track)) { onPanel(Panel.AUDIO) }
                ControlButton(Icons.Rounded.Subtitles, stringResource(R.string.subtitles)) { onPanel(Panel.SUBTITLES) }
                ControlButton(Icons.Rounded.AspectRatio, stringResource(R.string.picture_size)) { onPanel(Panel.SCALE) }
                ControlButton(Icons.Rounded.ScreenRotation, stringResource(R.string.rotate_screen), onClick = onRotate)
                ControlButton(Icons.Rounded.MoreVert, stringResource(R.string.more)) { onPanel(Panel.MORE) }
            }
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, size: Int = 24, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(
        onClick, Modifier.size(maxOf(48, size + 20).dp), enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color(0x66FFFFFF)),
    ) { Icon(icon, label, Modifier.size(size.dp)) }
}

@Composable
internal fun OptionsPanel(
    panel: Panel, engine: VideoEngine, onPickSubtitle: () -> Unit, equalizer: EqualizerSettings = EqualizerSettings(),
    onEqualizer: (EqualizerSettings) -> Unit = {}, subtitleSize: SubtitleSize = SubtitleSize.NORMAL, onSubtitleSize: (SubtitleSize) -> Unit = {},
    onPanel: (Panel) -> Unit = {}, onSaveFrame: () -> Unit = {}, onCut: ((Long, Long) -> Unit)? = null, onClose: () -> Unit,
) {
    Surface(
        Modifier.fillMaxHeight().widthIn(min = 240.dp, max = 320.dp),
        color = if (LocalOled.current) Color.Black else if (LocalPoster.current == null) Color(0xF21A2225) else Color(0xF20B0506), border = oledBorder(), contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
    ) {
        val inner = Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
        if (panel == Panel.EQUALIZER) {
            // Brings its own scrolling.
            EqualizerControls(equalizer, inner, onEqualizer)
            return@Surface
        }
        Column(inner.verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            when (panel) {
                Panel.SPEED -> {
                    PanelTitle(stringResource(R.string.speed))
                    playbackSpeeds.forEach { s ->
                        PanelOption(speedLabel(s), engine.speed == s) { engine.changeSpeed(s); onClose() }
                    }
                }
                Panel.AUDIO -> {
                    PanelTitle(stringResource(R.string.audio_track))
                    if (engine.audioTracks.isEmpty()) PanelNote(stringResource(R.string.err_no_audio))
                    engine.audioTracks.forEach { t ->
                        PanelOption(t.name, engine.audioTrack == t.id) { engine.selectAudio(t.id); onClose() }
                    }
                    DelayRow(R.string.audio_delay, engine.audioDelayMs, engine::changeAudioDelay)
                    if (engine.bluetooth) {
                        DelayRow(R.string.bluetooth_delay, engine.bluetoothDelayMs, engine::changeBluetoothDelay, step = 50)
                        PanelNote(stringResource(R.string.bluetooth_delay_note, engine.bluetoothLatencyMs))
                    }
                }
                Panel.SUBTITLES -> {
                    PanelTitle(stringResource(R.string.subtitles))
                    PanelOption(stringResource(R.string.off), engine.subtitle == -1) { engine.selectSubtitle(-1); onClose() }
                    engine.subtitles.forEach { t ->
                        PanelOption(t.name, engine.subtitle == t.id) { engine.selectSubtitle(t.id); onClose() }
                    }
                    TextButton(onClick = { onClose(); onPickSubtitle() }, Modifier.padding(horizontal = 12.dp)) { Text(stringResource(R.string.subtitles_open)) }
                    Text(stringResource(R.string.set_subtitles), Modifier.padding(start = 24.dp, top = 12.dp), style = MaterialTheme.typography.titleSmall)
                    ChipRow {
                        SubtitleSize.entries.forEach { z -> FilterChip(subtitleSize == z, { onSubtitleSize(z) }, { Text(stringResource(z.label)) }) }
                    }
                    DelayRow(R.string.subtitle_delay, engine.subtitleDelayMs, engine::changeSubtitleDelay)
                    val separate by produceState(false, engine.source, engine.subtitles) { value = withContext(Dispatchers.IO) { runCatching { engine.subtitleFile() }.getOrNull() != null } }
                    if (separate) {
                        Text(stringResource(R.string.subtitle_encoding), Modifier.padding(start = 24.dp, top = 12.dp), style = MaterialTheme.typography.titleSmall)
                        PanelNote(stringResource(R.string.subtitle_encoding_text))
                        ChipRow {
                            SubtitleEncoding.entries.forEach { e -> FilterChip(engine.subtitleEncoding == e, { engine.changeSubtitleEncoding(e) }, { Text(stringResource(e.label)) }) }
                        }
                    }
                }
                Panel.SCALE -> {
                    PanelTitle(stringResource(R.string.picture_size))
                    VideoScale.entries.forEach { s ->
                        PanelOption(stringResource(s.label), engine.scale == s) { engine.changeScale(s); onClose() }
                    }
                }
                Panel.MORE -> {
                    PanelTitle(stringResource(R.string.more))
                    PanelOption(stringResource(R.string.save_frame), false) { onSaveFrame(); onClose() }
                    PanelOption(
                        when {
                            engine.loopStart < 0 -> stringResource(R.string.loop_start)
                            engine.loopEnd < 0 -> stringResource(R.string.loop_end, Format.duration(engine.loopStart))
                            else -> stringResource(R.string.loop_clear)
                        },
                        engine.loopStart >= 0,
                    ) { engine.cycleLoop(); onClose() }
                    if (engine.loopEnd > 0 && onCut != null) PanelOption(stringResource(R.string.cut_loop), false) { onCut(engine.loopStart, engine.loopEnd); onClose() }
                    PanelOption(stringResource(R.string.repeat_video), engine.repeatOne) { engine.repeatOne = !engine.repeatOne; onClose() }
                    PanelOption(stringResource(R.string.equalizer), equalizer.enabled) { onPanel(Panel.EQUALIZER) }
                }
                Panel.EQUALIZER -> Unit
            }
        }
    }
}

@Composable
private fun PanelTitle(text: String) =
    Text(text, Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge)

@Composable
private fun PanelNote(text: String) =
    Text(text, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = Color(0xFFB7C4C9))

@Composable
private fun PanelOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.White, modifier = Modifier.weight(1f),
        )
        if (selected) Icon(Icons.Rounded.Check, stringResource(R.string.is_selected), tint = MaterialTheme.colorScheme.primary) else Spacer(Modifier.size(24.dp))
    }
}

/** Fixes the offset between picture and sound or subtitles, in steps of [step] milliseconds. */
@Composable
private fun DelayRow(@StringRes label: Int, value: Long, onChange: (Long) -> Unit, step: Int = 100) {
    val name = stringResource(label)
    val decimals = if (step < 100) 2 else 1
    val stepText = String.format(LocalConfiguration.current.locales[0], "%.${decimals}f", step / 1000f)
    Column(Modifier.padding(horizontal = 24.dp).padding(top = 16.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val less = stringResource(R.string.earlier, name)
            val more = stringResource(R.string.later, name)
            TextButton({ onChange(value - step) }, Modifier.semantics { contentDescription = less }) { Text("−$stepText") }
            Text(String.format(LocalConfiguration.current.locales[0], if (value == 0L) "%.${decimals}f s" else "%+.${decimals}f s", value / 1000f), Modifier.weight(1f), textAlign = TextAlign.Center)
            TextButton({ onChange(value + step) }, Modifier.semantics { contentDescription = more }) { Text("+$stepText") }
        }
        if (value != 0L) TextButton({ onChange(0) }) { Text(stringResource(R.string.reset)) }
    }
}

/** Only the first time: gestures cannot be seen, so they have to be explained. */
@Composable
internal fun GestureGuide(skipSeconds: Int, onDone: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xE6000000)).pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(18.dp)) {
            Text(stringResource(R.string.gesture_guide), style = MaterialTheme.typography.headlineSmall)
            listOf(
                Icons.Rounded.TouchApp to stringResource(R.string.guide_tap),
                Icons.Rounded.FastForward to stringResource(R.string.guide_double, skipSeconds),
                Icons.Rounded.SwapHoriz to stringResource(R.string.guide_seek),
                Icons.Rounded.BrightnessMedium to stringResource(R.string.guide_brightness),
                Icons.AutoMirrored.Rounded.VolumeUp to stringResource(R.string.guide_volume),
                Icons.Rounded.Speed to stringResource(R.string.guide_hold),
            ).forEach { (icon, text) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(icon, null, Modifier.size(28.dp))
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Button(onDone, Modifier.align(Alignment.End)) { Text(stringResource(R.string.got_it)) }
        }
    }
}

@Composable
internal fun rememberScreenReader(): Boolean {
    val context = LocalContext.current
    var active by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        active = manager?.isTouchExplorationEnabled == true
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { active = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return active
}
