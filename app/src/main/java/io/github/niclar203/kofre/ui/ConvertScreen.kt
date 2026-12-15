package io.github.niclar203.kofre.ui

import kotlinx.coroutines.delay
import io.github.niclar203.kofre.convert.FrameGrabber
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import io.github.niclar203.kofre.convert.RepairMode
import androidx.compose.material.icons.rounded.Healing
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil3.compose.AsyncImage
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.convert.CompressPreset
import io.github.niclar203.kofre.convert.ConvertTask
import io.github.niclar203.kofre.convert.TrimPlayer
import io.github.niclar203.kofre.convert.VideoCompression
import io.github.niclar203.kofre.convert.Waveform
import io.github.niclar203.kofre.core.UserError
import java.io.File
import kotlin.math.abs
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.convert.AudioExtraction
import io.github.niclar203.kofre.convert.AudioFormat
import io.github.niclar203.kofre.convert.ConvertJob
import io.github.niclar203.kofre.convert.ConvertOptions
import io.github.niclar203.kofre.convert.JobStatus
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaFile

/** What the videos are being chosen for. */
enum class VideoTool(val min: Int = 1, val max: Int = Int.MAX_VALUE) { AUDIO, COMPRESS, REPAIR, CUT(max = 1), JOIN(min = 2) }

class ConvertActions(
    val pick: (VideoTool) -> Unit = {},
    val menu: (String) -> Unit = {},
    val cancel: (Long) -> Unit = {},
    val retry: (Long) -> Unit = {},
    val clear: () -> Unit = {},
    val play: (ConvertJob) -> Unit = {},
    val share: (ConvertJob) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertScreen(jobs: List<ConvertJob>, actions: ConvertActions) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_convert)) },
            actions = {
                if (jobs.any { !it.isActive }) TextButton(actions.clear) { Text(stringResource(R.string.clear_list)) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                    MainMenu(menu, { menu = false }, actions.menu)
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ToolCard(Icons.Rounded.Audiotrack, R.string.to_audio, R.string.to_audio_text) { actions.pick(VideoTool.AUDIO) } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallTool(Icons.Rounded.Compress, R.string.reduce_size, Modifier.weight(1f)) { actions.pick(VideoTool.COMPRESS) }
                    SmallTool(Icons.Rounded.ContentCut, R.string.cut_video, Modifier.weight(1f)) { actions.pick(VideoTool.CUT) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallTool(Icons.Rounded.Link, R.string.join_videos, Modifier.weight(1f)) { actions.pick(VideoTool.JOIN) }
                    SmallTool(Icons.Rounded.Healing, R.string.repair, Modifier.weight(1f)) { actions.pick(VideoTool.REPAIR) }
                }
            }
            if (jobs.isNotEmpty()) item { SectionTitle(stringResource(R.string.conversions), Modifier.padding(top = 12.dp)) }
            items(jobs.reversed(), key = { it.id }) { JobCard(it, actions) }
            item {
                Text(
                    stringResource(R.string.convert_where), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ToolCard(icon: ImageVector, @StringRes title: Int, @StringRes text: Int, onClick: () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth(), shape = corner(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, null, Modifier.size(32.dp))
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SmallTool(icon: ImageVector, @StringRes title: Int, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick, modifier, shape = corner(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(28.dp))
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun JobCard(job: ConvertJob, actions: ConvertActions) {
    Surface(Modifier.fillMaxWidth(), corner(16.dp), MaterialTheme.colorScheme.surfaceContainer, border = oledBorder()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (job.output != null) job.output.substringAfterLast('/') else job.name,
                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val kind = when (job.task) {
                    is ConvertTask.Repair -> stringResource(R.string.repair)
                    is ConvertTask.Cut -> stringResource(R.string.cut_video)
                    is ConvertTask.Join -> stringResource(R.string.join_videos)
                    else -> job.task.label
                }
                val text = when (job.status) {
                    JobStatus.WAITING -> stringResource(R.string.job_waiting) + " · " + kind
                    JobStatus.RUNNING -> "${(job.progress * 100).toInt()} % · $kind"
                    JobStatus.DONE -> {
                        val saved = job.inputSize - job.outputSize
                        stringResource(R.string.job_done) + " · " + Format.size(job.outputSize) +
                            if (job.task is ConvertTask.Compress && saved > 0) " · " + stringResource(R.string.job_saved, Format.size(saved)) else ""
                    }
                    JobStatus.FAILED -> (job.error ?: UserError(R.string.err_unexpected)).text(LocalContext.current)
                    JobStatus.CANCELLED -> stringResource(R.string.op_cancelled)
                }
                Text(
                    text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
                    color = if (job.status == JobStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (job.status == JobStatus.RUNNING) {
                    if (job.progress > 0) LinearProgressIndicator({ job.progress }, Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp))
                    else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp))
                }
            }
            when (job.status) {
                JobStatus.WAITING, JobStatus.RUNNING -> IconButton({ actions.cancel(job.id) }) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel_item, job.name)) }
                JobStatus.DONE -> {
                    IconButton({ actions.play(job) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.play)) }
                    IconButton({ actions.share(job) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                }
                JobStatus.FAILED, JobStatus.CANCELLED -> IconButton({ actions.retry(job.id) }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.retry)) }
            }
        }
    }
}

/** Multiple picker for the phone's videos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPickerSheet(videos: List<MediaFile>, tool: VideoTool, onDismiss: () -> Unit, onPicked: (List<String>) -> Unit) {
    var chosen by remember { mutableStateOf(emptyList<String>()) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pick_videos), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Button({ onPicked(chosen) }, enabled = chosen.size >= tool.min) { Text(stringResource(R.string.continue_) + if (chosen.isEmpty()) "" else " (${chosen.size})") }
            }
            if (videos.isEmpty()) {
                Text(stringResource(R.string.no_videos), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.heightIn(max = 560.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(videos, key = { it.path }) { v ->
                    val picked = v.path in chosen
                    val toggle = { chosen = if (picked) chosen - v.path else (chosen + v.path).takeLast(tool.max) }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = toggle).padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Thumbnail(v.path, v.modified, Modifier.size(72.dp, 48.dp).clip(corner(8.dp)), 22.dp)
                        Column(Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(if (v.durationMs > 0) Format.duration(v.durationMs) else "", Format.size(v.size)).filter { it.isNotEmpty() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Checkbox(picked, { toggle() })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertOptionsSheet(
    inputs: List<String>, format: AudioFormat, bitrate: Int, probe: suspend (String) -> SourceInfo?, onDismiss: () -> Unit, onConvert: (ConvertOptions) -> Unit,
) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val context = LocalContext.current
        val player = remember { TrimPlayer(context.applicationContext) }
        DisposableEffect(player) { onDispose { player.release() } }
        val position by player.position.collectAsState()
        ConvertOptionsForm(
            inputs, probe, format, bitrate,
            waveform = { path, track, duration -> Waveform.create(context.applicationContext, path, track, duration) },
            playing = position, onPreview = { path, from, to -> if (position != null) player.stop() else player.play(path, from, to) },
            onConvert = { player.stop(); onConvert(it) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConvertOptionsForm(
    inputs: List<String>, probe: suspend (String) -> SourceInfo?, defaultFormat: AudioFormat = AudioFormat.MP3, defaultBitrate: Int = 192,
    waveform: suspend (String, Int, Long) -> File? = { _, _, _ -> null }, playing: Long? = null,
    onPreview: (String, Long, Long) -> Unit = { _, _, _ -> }, onConvert: (ConvertOptions) -> Unit,
) {
    val single = inputs.singleOrNull()
    var format by rememberSaveable { mutableStateOf(defaultFormat) }
    var bitrate by rememberSaveable { mutableIntStateOf(nearest(defaultFormat, defaultBitrate)) }
    var track by rememberSaveable { mutableIntStateOf(0) }
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var artist by rememberSaveable { mutableStateOf("") }
    val info by produceState<Result<SourceInfo?>?>(null, single) { if (single != null) value = Result.success(probe(single)) }
    val source = info?.getOrNull()

    val startMs = if (start.isBlank()) null else Format.parseDuration(start)
    val endMs = if (end.isBlank()) null else Format.parseDuration(end)
    val options = ConvertOptions(format, bitrate, track, startMs, endMs, title, artist)
    val problem: Int? = when {
        single != null && info != null && source == null -> R.string.err_read_media
        source != null && source.tracks.isEmpty() -> R.string.err_no_audio
        (start.isNotBlank() && startMs == null) || (end.isNotBlank() && endMs == null) -> R.string.err_time_format
        else -> AudioExtraction.validate(options, source?.durationMs ?: 0)
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            single?.substringAfterLast('/') ?: pluralStringResource(R.plurals.videos_count, inputs.size, inputs.size),
            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        source?.takeIf { it.durationMs > 0 }?.let {
            Text(stringResource(R.string.duration_of, Format.duration(it.durationMs)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionTitle(stringResource(R.string.format))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioFormat.entries.forEach { f ->
                FilterChip(format == f, {
                    format = f
                    bitrate = nearest(f, bitrate)
                }, { Text(if (f == AudioFormat.ORIGINAL) stringResource(R.string.original) else f.label) },
                    leadingIcon = if (format == f) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null)
            }
        }
        Text(stringResource(format.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (format.bitrates.isNotEmpty()) {
            SectionTitle(stringResource(R.string.quality))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                format.bitrates.forEach { b -> FilterChip(bitrate == b, { bitrate = b }, { Text("$b kbps") }) }
            }
        }
        if (source != null && source.tracks.size > 1) {
            SectionTitle(stringResource(R.string.audio_track))
            source.tracks.forEach { t ->
                FilterChip(track == t.index, { track = t.index }, { Text(stringResource(R.string.track_n, t.index + 1) + " · " + t.detail, maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
        if (single != null) {
            SectionTitle(stringResource(R.string.trim))
            if (source != null && source.durationMs > 1000 && source.tracks.isNotEmpty()) TrimBar(
                single, track, source.durationMs, startMs ?: 0, endMs ?: source.durationMs, waveform, playing,
                onChange = { from, to ->
                    start = if (from <= 0) "" else Format.precise(from)
                    end = if (to >= source.durationMs) "" else Format.precise(to)
                },
                onPreview = { from, to -> onPreview(single, from, to) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(start, { start = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.from)) }, placeholder = { Text("0:00") })
                OutlinedTextField(
                    end, { end = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.until)) },
                    placeholder = { Text(source?.let { Format.duration(it.durationMs) } ?: "") },
                )
            }
            SectionTitle(stringResource(R.string.song_info))
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.sort_title)) })
        }
        OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.sort_artist)) })
        problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Box(Modifier.padding(top = 8.dp)) {
            Button({ onConvert(options) }, Modifier.fillMaxWidth(), enabled = problem == null && (single == null || info != null)) {
                Text(stringResource(R.string.convert))
            }
        }
    }
}

private fun nearest(format: AudioFormat, wanted: Int): Int = format.bitrates.minByOrNull { abs(it - wanted) } ?: wanted

/** Audio waveform with two handles, fine adjustment and a button to hear the section. */
@Composable
private fun TrimBar(
    path: String, track: Int, durationMs: Long, startMs: Long, endMs: Long, waveform: suspend (String, Int, Long) -> File?, playing: Long?,
    onChange: (Long, Long) -> Unit, onPreview: (Long, Long) -> Unit,
) {
    val wave by produceState<Result<File?>?>(null, path, track) { value = Result.success(waveform(path, track, durationMs)) }
    val from = startMs.coerceIn(0, durationMs)
    val to = endMs.coerceIn(from, durationMs)
    Column {
        Box(Modifier.fillMaxWidth().height(72.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, corner(8.dp)), Alignment.Center) {
            val image = wave?.getOrNull()
            if (wave == null) Text(stringResource(R.string.wave_loading), style = MaterialTheme.typography.bodySmall)
            if (image != null) AsyncImage(
                image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            )
            val shade = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
            val cursor = MaterialTheme.colorScheme.error
            Canvas(Modifier.fillMaxSize()) {
                val a = size.width * from / durationMs
                val b = size.width * to / durationMs
                drawRect(shade, size = Size(a, size.height))
                drawRect(shade, Offset(b, 0f), Size(size.width - b, size.height))
                if (playing != null) drawLine(cursor, Offset(size.width * playing / durationMs, 0f), Offset(size.width * playing / durationMs, size.height), 2.dp.toPx())
            }
        }
        val label = stringResource(R.string.trim)
        RangeSlider(
            from.toFloat()..to.toFloat(), { range -> onChange(range.start.toLong(), range.endInclusive.toLong()) },
            Modifier.semantics { contentDescription = label }, valueRange = 0f..durationMs.toFloat(),
        )
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Nudge(R.string.from, { onChange((from - STEP).coerceAtLeast(0), to) }, { onChange((from + STEP).coerceAtMost(to), to) })
            FilledTonalButton({ onPreview(from, to) }, enabled = to > from) {
                Icon(if (playing != null) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                Text(stringResource(if (playing != null) R.string.stop else R.string.listen), Modifier.padding(start = 6.dp))
            }
            Nudge(R.string.until, { onChange(from, (to - STEP).coerceAtLeast(from)) }, { onChange(from, (to + STEP).coerceAtMost(durationMs)) })
        }
    }
}

private const val STEP = 500L

@Composable
private fun Nudge(@StringRes what: Int, minus: () -> Unit, plus: () -> Unit) = Row {
    val name = stringResource(what)
    val less = stringResource(R.string.earlier, name)
    val more = stringResource(R.string.later, name)
    TextButton(minus, Modifier.semantics { contentDescription = less }, contentPadding = PaddingValues(4.dp)) { Text("−½ s") }
    TextButton(plus, Modifier.semantics { contentDescription = more }, contentPadding = PaddingValues(4.dp)) { Text("+½ s") }
}

// region Trim and join

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CutSheet(input: String, probe: suspend (String) -> SourceInfo?, onDismiss: () -> Unit, onCut: (startMs: Long, endMs: Long, exact: Boolean) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val context = LocalContext.current
        val player = remember { TrimPlayer(context.applicationContext) }
        DisposableEffect(player) { onDispose { player.release() } }
        val position by player.position.collectAsState()
        CutForm(
            input, probe, waveform = { path, track, duration -> Waveform.create(context.applicationContext, path, track, duration) },
            frame = { at, slot ->
                // A different name each time: with the same one, the previous image would still be shown.
                val dir = File(context.cacheDir, "cortes").apply { mkdirs() }
                dir.listFiles()?.filter { it.name.startsWith(slot) }?.forEach { it.delete() }
                File(dir, "$slot-$at.jpg").takeIf { FrameGrabber.grab(context.applicationContext, input, at, it, height = 240) }
            },
            playing = position, onPreview = { from, to -> if (position != null) player.stop() else player.play(input, from, to) },
        ) { start, end, exact -> player.stop(); onCut(start, end, exact) }
    }
}

@Composable
fun CutForm(
    input: String, probe: suspend (String) -> SourceInfo?, waveform: suspend (String, Int, Long) -> File? = { _, _, _ -> null },
    frame: suspend (Long, String) -> File? = { _, _ -> null }, playing: Long? = null, onPreview: (Long, Long) -> Unit = { _, _ -> }, onCut: (Long, Long, Boolean) -> Unit,
) {
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }
    var exact by rememberSaveable { mutableStateOf(false) }
    val info by produceState<Result<SourceInfo?>?>(null, input) { value = Result.success(probe(input)) }
    val source = info?.getOrNull()
    val duration = source?.durationMs ?: 0
    val from = if (start.isBlank()) 0L else Format.parseDuration(start)
    val to = if (end.isBlank()) duration else Format.parseDuration(end)
    val problem: Int? = when {
        info == null -> null
        source == null -> R.string.err_read_media
        !source.hasVideo -> R.string.err_no_video
        from == null || to == null -> R.string.err_time_format
        from >= to || from >= duration -> R.string.err_cut_order
        from == 0L && to >= duration -> R.string.cut_choose
        else -> null
    }
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(12.dp),
    ) {
        Text(input.substringAfterLast('/'), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FrameBox(stringResource(R.string.cut_first), from, frame, "a", Modifier.weight(1f))
            FrameBox(stringResource(R.string.cut_last), to, frame, "b", Modifier.weight(1f))
        }
        if (duration > 1000) TrimBar(
            input, 0, duration, from ?: 0, to ?: duration, { path, track, ms -> if (source?.tracks.isNullOrEmpty()) null else waveform(path, track, ms) }, playing,
            onChange = { a, b ->
                start = if (a <= 0) "" else Format.precise(a)
                end = if (b >= duration) "" else Format.precise(b)
            },
            onPreview = onPreview,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(start, { start = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.from)) }, placeholder = { Text("0:00") })
            OutlinedTextField(end, { end = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.until)) }, placeholder = { Text(Format.duration(duration)) })
        }
        listOf(false to (R.string.cut_fast to R.string.cut_fast_text), true to (R.string.cut_exact to R.string.cut_exact_text)).forEach { (value, texts) ->
            Row(
                Modifier.fillMaxWidth().selectable(exact == value, role = Role.RadioButton) { exact = value }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(exact == value, null)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(texts.first))
                    Text(stringResource(texts.second), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        problem?.let { Text(stringResource(it), color = if (it == R.string.cut_choose) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) }
        Button({ onCut(from ?: 0, (to ?: duration).coerceAtMost(duration), exact) }, Modifier.fillMaxWidth(), enabled = info != null && problem == null) {
            Text(if (problem == null && from != null && to != null && source != null) stringResource(R.string.cut_keep, Format.duration(to.coerceAtMost(duration) - from)) else stringResource(R.string.cut_video))
        }
    }
}

/** The frame at that point of the video. Waits until the handle stops moving so as not to request hundreds. */
@Composable
private fun FrameBox(label: String, at: Long?, frame: suspend (Long, String) -> File?, slot: String, modifier: Modifier) {
    val image by produceState<File?>(null, at) {
        if (at == null) return@produceState
        delay(350)
        value = frame(at, slot) ?: value
    }
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(corner(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            image?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
        Text(label + if (at != null) " · " + Format.duration(at) else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinSheet(inputs: List<String>, onDismiss: () -> Unit, onJoin: (List<String>) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { JoinForm(inputs, onJoin) }
}

@Composable
fun JoinForm(inputs: List<String>, onJoin: (List<String>) -> Unit) {
    var order by remember(inputs) { mutableStateOf(inputs) }
    fun swap(a: Int, b: Int) { order = order.toMutableList().apply { add(b, removeAt(a)) } }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.join_videos), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.join_order), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        order.forEachIndexed { i, path ->
            val name = path.substringAfterLast('/')
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                IconButton({ swap(i, i - 1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.move_up) + " " + name) }
                IconButton({ swap(i, i + 1) }, enabled = i < order.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.move_down) + " " + name) }
            }
        }
        Text(stringResource(R.string.join_note), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ onJoin(order) }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), enabled = order.size > 1) { Text(stringResource(R.string.join_videos)) }
    }
}

// endregion
// region Repair

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepairSheet(inputs: List<String>, onDismiss: () -> Unit, onRepair: (RepairMode) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { RepairForm(inputs, onRepair) }
}

@Composable
fun RepairForm(inputs: List<String>, onRepair: (RepairMode) -> Unit) {
    var mode by rememberSaveable { mutableStateOf(RepairMode.QUICK) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
        Text(
            inputs.singleOrNull()?.substringAfterLast('/') ?: pluralStringResource(R.plurals.videos_count, inputs.size, inputs.size),
            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        RepairMode.entries.forEach { m ->
            Row(
                Modifier.fillMaxWidth().selectable(mode == m, role = Role.RadioButton) { mode = m }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(mode == m, null)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(m.label))
                    Text(stringResource(m.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(stringResource(R.string.repair_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ onRepair(mode) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.repair)) }
    }
}

// endregion
// region Reduce size

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressSheet(inputs: List<String>, probe: suspend (String) -> SourceInfo?, onDismiss: () -> Unit, onCompress: (CompressPreset) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { CompressForm(inputs, probe, onCompress) }
}

@Composable
fun CompressForm(inputs: List<String>, probe: suspend (String) -> SourceInfo?, onCompress: (CompressPreset) -> Unit) {
    val single = inputs.singleOrNull()
    var preset by rememberSaveable { mutableStateOf(CompressPreset.MEDIUM) }
    val info by produceState<Result<SourceInfo?>?>(null, single) { if (single != null) value = Result.success(probe(single)) }
    val source = info?.getOrNull()
    val problem: Int? = when {
        single == null || info == null -> null
        source == null -> R.string.err_read_media
        !source.hasVideo -> R.string.err_no_video
        else -> null
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
        Text(
            single?.substringAfterLast('/') ?: pluralStringResource(R.plurals.videos_count, inputs.size, inputs.size),
            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (source != null) Text(
            "${source.width}×${source.height} · ${Format.size(source.sizeBytes)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CompressPreset.entries.forEach { p ->
            Row(
                Modifier.fillMaxWidth().selectable(preset == p, role = Role.RadioButton) { preset = p }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(preset == p, null)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(p.label))
                    Text(stringResource(p.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (source != null && source.durationMs > 0) Text("≈ " + Format.size(VideoCompression.estimatedBytes(p, source)), style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(stringResource(R.string.compress_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Button({ onCompress(preset) }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = problem == null && (single == null || info != null)) {
            Text(stringResource(R.string.reduce_size))
        }
    }
}

// endregion
