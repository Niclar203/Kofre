package io.github.niclar203.kofre.convert

import io.github.niclar203.kofre.core.SpaceCheck
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.FFprobeKit
import com.antonkarpenko.ffmpegkit.ReturnCode
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.CancelledError
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.UserError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class JobStatus { WAITING, RUNNING, DONE, FAILED, CANCELLED }

sealed interface ConvertTask {
    /** What is shown next to the progress: "MP3" or "720p". */
    val label: String

    data class Audio(val options: ConvertOptions) : ConvertTask {
        override val label: String get() = options.format.label
    }

    /** [exact] cuts exactly where asked, but re-encodes. */
    data class Cut(val startMs: Long, val endMs: Long, val exact: Boolean) : ConvertTask {
        override val label: String get() = ""
    }

    /** All the videos in order; the first one is also the job's input. */
    data class Join(val inputs: List<String>) : ConvertTask {
        override val label: String get() = ""
    }

    data class Repair(val mode: RepairMode) : ConvertTask {
        override val label: String get() = ""
    }

    data class Compress(val preset: CompressPreset) : ConvertTask {
        override val label: String get() = "${preset.side}p"
    }
}

data class ConvertJob(
    val id: Long,
    val input: String,
    val task: ConvertTask,
    val status: JobStatus = JobStatus.WAITING,
    val progress: Float = 0f,
    val output: String? = null,
    val outputSize: Long = 0,
    val inputSize: Long = 0,
    val error: UserError? = null,
) {
    val name: String get() = input.substringAfterLast('/')
    val isActive: Boolean get() = status == JobStatus.WAITING || status == JobStatus.RUNNING
}

/** Conversion queue: one at a time, and it keeps going in the background thanks to [ConvertService]. */
object ConvertManager {
    private const val TAG = "ConvertManager"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _jobs = MutableStateFlow<List<ConvertJob>>(emptyList())
    val jobs: StateFlow<List<ConvertJob>> = _jobs

    private var worker: Job? = null
    private var nextId = 1L
    private var runningSession: Long? = null

    private const val TEMP = ".convirtiendo-"

    fun audioDir(context: Context): File = Settings.get(context).value.outputDir.takeIf { it.isNotEmpty() }?.let(::File)
        ?: File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), context.getString(R.string.dir_converted))

    private fun videoDir(context: Context): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), context.getString(R.string.dir_compressed))

    private fun editDir(context: Context): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), context.getString(R.string.dir_edited))

    private fun repairDir(context: Context): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), context.getString(R.string.dir_repaired))

    private fun outputDir(context: Context, task: ConvertTask): File = when (task) {
        is ConvertTask.Audio -> audioDir(context)
        is ConvertTask.Compress -> videoDir(context)
        is ConvertTask.Repair -> repairDir(context)
        is ConvertTask.Cut, is ConvertTask.Join -> editDir(context)
    }

    /** Roughly how much the result will take. When joining, [sources] are all the videos. */
    internal fun expectedBytes(task: ConvertTask, sources: List<SourceInfo>): Long = sources.sumOf { s ->
        when (task) {
            is ConvertTask.Audio -> {
                val o = task.options
                val kbps = when (o.format) {
                    AudioFormat.WAV -> 1536 * (s.tracks.maxOfOrNull { it.channels }?.coerceAtLeast(2) ?: 2) / 2
                    AudioFormat.FLAC -> 1000
                    AudioFormat.ORIGINAL -> 320
                    else -> o.bitrate
                }
                kbps * AudioExtraction.outputDurationMs(o, s.durationMs) / 8
            }
            is ConvertTask.Compress -> if (s.durationMs > 0) VideoCompression.estimatedBytes(task.preset, s) else s.sizeBytes
            is ConvertTask.Cut -> if (s.durationMs > 0) (s.sizeBytes * ((task.endMs - task.startMs).toDouble() / s.durationMs).coerceAtMost(1.0)).toLong() else s.sizeBytes
            is ConvertTask.Repair, is ConvertTask.Join -> s.sizeBytes
        }
    }

    /** Null if there is room. [known] saves opening the videos the gallery already knows. */
    suspend fun shortage(context: Context, inputs: List<String>, task: ConvertTask, known: (String) -> SourceInfo?): SpaceCheck.Shortage? = withContext(Dispatchers.IO) {
        val paths = if (task is ConvertTask.Join) task.inputs else inputs
        val sources = paths.map { known(it) ?: probe(it) ?: SourceInfo(0, emptyList(), sizeBytes = File(it).length()) }
        // The folder may not exist yet: check the first one above it that does.
        val dir = generateSequence(outputDir(context, task)) { it.parentFile }.firstOrNull { it.isDirectory }
        SpaceCheck.check(expectedBytes(task, sources), dir?.usableSpace ?: 0)
    }

    /** Leftovers of a conversion cut short because the phone turned off or the app was closed. */
    fun cleanLeftovers(context: Context) {
        if (_jobs.value.any { it.isActive }) return
        listOf(audioDir(context), videoDir(context), repairDir(context), editDir(context)).forEach { dir ->
            dir.listFiles()?.filter { it.name.startsWith(TEMP) }?.forEach { it.delete() }
        }
    }

    /** Audio tracks and duration, or null if the file cannot be read. */
    suspend fun probe(path: String): SourceInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val info = FFprobeKit.getMediaInformation(path).mediaInformation ?: return@runCatching null
            val tracks = info.streams.filter { it.type == "audio" }.mapIndexed { i, stream ->
                val tags = stream.tags
                AudioTrackInfo(
                    index = i,
                    codec = stream.codec.orEmpty(),
                    channels = stream.getNumberProperty("channels")?.toInt() ?: 0,
                    sampleRate = stream.sampleRate?.toIntOrNull() ?: 0,
                    language = tags?.optString("language").orEmpty().takeUnless { it == "und" }.orEmpty(),
                    title = tags?.optString("title").orEmpty(),
                )
            }
            // A song's cover art also counts as "video": it is ignored.
            val video = info.streams.firstOrNull { it.type == "video" && it.getProperty("disposition")?.optInt("attached_pic") != 1 }
            SourceInfo(
                ((info.duration?.toDoubleOrNull() ?: 0.0) * 1000).toLong(), tracks,
                video?.width?.toInt() ?: 0, video?.height?.toInt() ?: 0, File(path).length(), video != null,
                info.streams.filter { it === video || it.type == "audio" }.joinToString("|") { s ->
                    val all = runCatching { s.allProperties }.getOrNull()
                    val turn = runCatching { all?.optJSONArray("side_data_list")?.let { l -> List(l.length()) { l.getJSONObject(it).opt("rotation") }.firstOrNull { it != null } } }.getOrNull()
                    listOf("codec_name", "profile", "level", "width", "height", "pix_fmt", "time_base", "sample_rate", "channels", "extradata_size").map { all?.opt(it) }.plus(turn).joinToString(",")
                },
            )
        }.onFailure { Log.w(TAG, "No se pudo analizar el archivo", it) }.getOrNull()
    }

    fun enqueue(context: Context, inputs: List<String>, task: ConvertTask) {
        val added = inputs.map { path -> ConvertJob(nextId++, path, task, inputSize = File(path).length()) }
        _jobs.update { it + added }
        startWorker(context.applicationContext)
    }

    fun retry(context: Context, id: Long) {
        update(id) { it.copy(status = JobStatus.WAITING, progress = 0f, error = null) }
        startWorker(context.applicationContext)
    }

    fun cancel(id: Long) {
        val job = _jobs.value.find { it.id == id } ?: return
        if (!job.isActive) return
        update(id) { it.copy(status = JobStatus.CANCELLED) }
        if (job.status == JobStatus.RUNNING) runningSession?.let { FFmpegKit.cancel(it) }
    }

    fun cancelAll() = _jobs.value.filter { it.isActive }.forEach { cancel(it.id) }

    fun clearFinished() = _jobs.update { list -> list.filter { it.isActive } }

    private fun update(id: Long, change: (ConvertJob) -> ConvertJob) =
        _jobs.update { list -> list.map { if (it.id == id) change(it) else it } }

    private fun statusOf(id: Long) = _jobs.value.find { it.id == id }?.status

    private fun startWorker(context: Context) {
        if (worker?.isActive == true) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, ConvertService::class.java)) }
            .onFailure { Log.w(TAG, "Sin servicio en primer plano; se convierte con la app abierta", it) }
        worker = scope.launch {
            while (true) {
                val job = _jobs.value.firstOrNull { it.status == JobStatus.WAITING } ?: break
                update(job.id) { it.copy(status = JobStatus.RUNNING) }
                try {
                    val output = convert(context, job)
                    update(job.id) { it.copy(status = JobStatus.DONE, progress = 1f, output = output.path, outputSize = output.length()) }
                    MediaScannerConnection.scanFile(context, arrayOf(output.path), null, null)
                } catch (_: CancelledError) {
                    // If a retry was already requested, it goes back to the queue instead of staying cancelled.
                    update(job.id) { if (it.status == JobStatus.WAITING) it else it.copy(status = JobStatus.CANCELLED) }
                } catch (e: Exception) {
                    Log.w(TAG, "Falló la conversión", e)
                    update(job.id) { it.copy(status = JobStatus.FAILED, error = e as? UserError ?: UserError(if (outOfSpace(e)) R.string.err_no_space else R.string.err_unexpected)) }
                }
            }
        }
    }

    private fun outOfSpace(e: Throwable) = e.message?.contains("ENOSPC") == true

    private suspend fun convert(context: Context, job: ConvertJob): File {
        val source = probe(job.input) ?: throw UserError(if (job.task is ConvertTask.Repair) R.string.err_repair_unreadable else R.string.err_read_media)
        return when (val task = job.task) {
            is ConvertTask.Audio -> convertAudio(context, job, task.options, source)
            is ConvertTask.Compress -> compress(context, job, task.preset, source)
            is ConvertTask.Repair -> repair(context, job, task.mode, source)
            is ConvertTask.Cut -> cut(context, job, task, source)
            is ConvertTask.Join -> join(context, job, task, source)
        }
    }

    private suspend fun convertAudio(context: Context, job: ConvertJob, wanted: ConvertOptions, source: SourceInfo): File {
        if (source.tracks.isEmpty()) throw UserError(R.string.err_no_audio)
        // In a batch, a track that does not exist in this video falls back to the first one.
        val track = source.tracks.getOrNull(wanted.trackIndex) ?: source.tracks.first()
        val options = wanted.copy(trackIndex = track.index)
        AudioExtraction.validate(options, source.durationMs)?.let { throw UserError(it) }
        val extension = AudioExtraction.outputExtension(options, track)
        val expected = AudioExtraction.outputDurationMs(options, source.durationMs)
        return withTemp(audioDir(context), job, extension) { temp ->
            if (!run(job, AudioExtraction.arguments(job.input, temp.path, options, track), expected) || temp.length() == 0L) {
                throw UserError(R.string.err_convert, options.format.label)
            }
            File(job.input).nameWithoutExtension
        }
    }

    private suspend fun compress(context: Context, job: ConvertJob, preset: CompressPreset, source: SourceInfo): File {
        if (!source.hasVideo) throw UserError(R.string.err_no_video)
        return withTemp(videoDir(context), job, "mp4") { temp ->
            val done = VideoCompression.encoders.any { encoder ->
                update(job.id) { it.copy(progress = 0f) }
                run(job, VideoCompression.arguments(job.input, temp.path, preset, source, encoder), source.durationMs) && temp.length() > 1024
            }
            if (!done) throw UserError(R.string.err_compress)
            if (temp.length() >= File(job.input).length() * 95 / 100) throw UserError(R.string.err_compress_useless)
            File(job.input).nameWithoutExtension + VideoCompression.outputSuffix(preset)
        }
    }

    /** FFmpeg finishing successfully is not enough: the result must open and have some duration. */
    private suspend fun good(file: File, atLeastMs: Long = 1): Boolean = file.length() > 1024 && probe(file.path)?.let { it.hasVideo && it.durationMs >= atLeastMs } == true

    private suspend fun cut(context: Context, job: ConvertJob, task: ConvertTask.Cut, source: SourceInfo): File {
        if (!source.hasVideo) throw UserError(R.string.err_no_video)
        val name = File(job.input).nameWithoutExtension + "_" + context.getString(R.string.cut_suffix)
        val length = task.endMs - task.startMs
        if (!task.exact) for (container in VideoRepair.containers(File(job.input).extension.lowercase())) {
            attempt(context, job, container, name) { run(job, VideoCut.copy(job.input, it.path, container, task.startMs, task.endMs), length) && good(it) }?.let { return it }
        }
        // Some formats cannot be cut without re-encoding: better that than not cutting them.
        return encode(context, job, name, length) { temp, encoder -> VideoCut.exact(job.input, temp, task.startMs, task.endMs, source, encoder) }
    }

    private suspend fun join(context: Context, job: ConvertJob, task: ConvertTask.Join, first: SourceInfo): File {
        val sources = task.inputs.map { path -> if (path == job.input) first else probe(path) ?: throw UserError(R.string.err_join_unreadable, path.substringAfterLast('/')) }
        sources.forEachIndexed { i, s -> if (!s.hasVideo) throw UserError(R.string.err_join_no_video, task.inputs[i].substringAfterLast('/')) }
        val name = File(job.input).nameWithoutExtension + "_" + context.getString(R.string.join_suffix)
        val length = sources.sumOf { it.durationMs }
        if (VideoCut.canCopy(sources)) {
            val list = File(context.cacheDir, "unir-${job.id}.txt")
            try {
                withContext(Dispatchers.IO) { list.writeText(VideoCut.list(task.inputs)) }
                val container = VideoRepair.containers(File(job.input).extension.lowercase()).first()
                // If a piece is lost when joining them, doing it without encoding was not worth it.
                attempt(context, job, container, name) { run(job, VideoCut.joinCopy(list.path, it.path, container), length) && good(it, length * 95 / 100) }?.let { return it }
            } finally {
                list.delete()
            }
        }
        return encode(context, job, name, length) { temp, encoder -> VideoCut.joinEncode(task.inputs.zip(sources), temp, encoder) }
    }

    /** Returns null if it does not work, so another way can be tried. Cancelling or running out of space does stop everything. */
    private suspend fun attempt(context: Context, job: ConvertJob, container: String, name: String, action: suspend (File) -> Boolean): File? {
        update(job.id) { it.copy(progress = 0f) }
        return try {
            withTemp(editDir(context), job, container) { temp -> if (action(temp)) name else throw UserError(R.string.err_edit) }
        } catch (e: UserError) {
            if (e.res == R.string.err_edit) null else throw e
        }
    }

    private suspend fun encode(context: Context, job: ConvertJob, name: String, expectedMs: Long, arguments: (output: String, encoder: String) -> List<String>): File =
        withTemp(editDir(context), job, "mp4") { temp ->
            val done = VideoCompression.encoders.any { encoder ->
                update(job.id) { it.copy(progress = 0f) }
                run(job, arguments(temp.path, encoder), expectedMs) && good(temp)
            }
            if (!done) throw UserError(R.string.err_edit)
            name
        }

    private suspend fun repair(context: Context, job: ConvertJob, mode: RepairMode, source: SourceInfo): File {
        if (!source.hasVideo) throw UserError(R.string.err_no_video)
        val name = File(job.input).nameWithoutExtension + "_" + context.getString(R.string.repaired_suffix)
        val containers = if (mode == RepairMode.DEEP) listOf("mp4") else VideoRepair.containers(File(job.input).extension.lowercase())
        containers.forEachIndexed { i, container ->
            try {
                return withTemp(repairDir(context), job, container) { temp ->
                    val done = if (mode == RepairMode.QUICK) {
                        run(job, VideoRepair.quick(job.input, temp.path, container), source.durationMs) && good(temp)
                    } else VideoCompression.encoders.any { encoder ->
                        update(job.id) { it.copy(progress = 0f) }
                        run(job, VideoRepair.deep(job.input, temp.path, source, encoder), source.durationMs) && good(temp)
                    }
                    if (!done) throw UserError(if (mode == RepairMode.QUICK) R.string.err_repair_quick else R.string.err_repair)
                    name
                }
            } catch (e: UserError) {
                if (e.res != R.string.err_repair_quick || i == containers.lastIndex) throw e
                update(job.id) { it.copy(progress = 0f) }
            }
        }
        throw UserError(R.string.err_repair)
    }

    /** Works on a temporary file and only if it succeeds gives it the name returned by [action]. */
    private suspend fun withTemp(dir: File, job: ConvertJob, extension: String, action: suspend (File) -> String): File {
        val temp = withContext(Dispatchers.IO) {
            if (!dir.isDirectory && !dir.mkdirs()) throw UserError(R.string.err_output_dir)
            File(dir, "$TEMP${job.id}.$extension").apply { delete() }
        }
        try {
            val name = action(temp)
            return withContext(Dispatchers.IO) {
                val target = FileOps.uniqueTarget(dir, "$name.$extension")
                if (!temp.renameTo(target)) throw UserError(R.string.err_save)
                target
            }
        } catch (e: UserError) {
            if (e !is CancelledError && dir.usableSpace in 1 until 5_000_000) throw UserError(R.string.err_no_space, cause = e)
            throw e
        } finally {
            temp.delete()
        }
    }

    /** Runs FFmpeg and returns whether it finished successfully. Throws [CancelledError] if the user stopped it. */
    private suspend fun run(job: ConvertJob, arguments: List<String>, expectedMs: Long): Boolean {
        if (statusOf(job.id) != JobStatus.RUNNING) throw CancelledError()
        val finished = CompletableDeferred<ReturnCode?>()
        val session = FFmpegKit.executeWithArgumentsAsync(
            arguments.toTypedArray(),
            { finished.complete(it.returnCode) },
            null,
            { stats ->
                if (expectedMs > 0) {
                    val fraction = (stats.time / expectedMs).toFloat().coerceIn(0f, 0.99f)
                    update(job.id) { it.copy(progress = maxOf(it.progress, fraction)) }
                }
            },
        )
        runningSession = session.sessionId
        val code = finished.await()
        runningSession = null
        if (statusOf(job.id) != JobStatus.RUNNING || ReturnCode.isCancel(code)) throw CancelledError()
        if (!ReturnCode.isSuccess(code)) Log.w(TAG, "FFmpeg terminó con $code: ${session.allLogsAsString?.takeLast(2000)}")
        return ReturnCode.isSuccess(code)
    }
}
