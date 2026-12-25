package io.github.niclar203.kofre.core

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Coil model for anything Android cannot show directly as an image. */
data class Preview(val path: String, val modified: Long, val type: Type) {
    enum class Type { VIDEO_FRAME, AUDIO_COVER, EXOTIC_IMAGE }

    val cacheKey: String get() = "$type:$modified:$path"

    companion object {
        /** The right model to draw a file's thumbnail (or the full photo). */
        fun modelFor(path: String, modified: Long): Any? = when (MediaTypes.kindOf(path)) {
            MediaKind.VIDEO -> Preview(path, modified, Type.VIDEO_FRAME)
            MediaKind.AUDIO -> Preview(path, modified, Type.AUDIO_COVER)
            MediaKind.IMAGE ->
                if (MediaTypes.extension(path) in MediaTypes.imageViaFfmpeg) Preview(path, modified, Type.EXOTIC_IMAGE)
                else File(path)
            MediaKind.OTHER -> null
        }
    }
}

class PreviewKeyer : Keyer<Preview> {
    override fun key(data: Preview, options: Options): String = data.cacheKey
}

class PreviewFetcher(private val data: Preview, private val context: Context) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val cached = File(cacheDir(context), hash(data.cacheKey))
        if (cached.length() == 0L) {
            slots.withPermit {
                if (cached.length() == 0L) create(cached)
            }
        }
        cached.setLastModified(System.currentTimeMillis())
        SourceFetchResult(ImageSource(cached.toOkioPath(), FileSystem.SYSTEM), null, DataSource.DISK)
    }

    private fun create(target: File) {
        val temp = File.createTempFile("frame", ".tmp", target.parentFile)
        try {
            val ok = when (data.type) {
                Preview.Type.VIDEO_FRAME -> androidFrame(temp) || ffmpegFrame(temp, seek = true) || ffmpegFrame(temp, seek = false)
                Preview.Type.AUDIO_COVER -> embeddedCover(temp)
                Preview.Type.EXOTIC_IMAGE -> ffmpegImage(temp)
            }
            if (!ok || temp.length() == 0L || !temp.renameTo(target)) throw IOException("Sin vista previa: ${data.path}")
        } finally {
            temp.delete()
        }
    }

    private fun androidFrame(out: File): Boolean = withRetriever { r ->
        val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        val timeUs = minOf(duration / 10, 10_000) * 1000
        val sync = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val frame = if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(timeUs, sync, SIZE, SIZE) else r.getFrameAtTime(timeUs, sync)
        frame != null && out.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 82, it) }
    }

    private fun embeddedCover(out: File): Boolean = withRetriever { r ->
        r.embeddedPicture?.let { out.writeBytes(it); true } ?: false
    }

    private fun withRetriever(block: (MediaMetadataRetriever) -> Boolean): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(data.path)
            block(retriever)
        } catch (_: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun ffmpegFrame(out: File, seek: Boolean): Boolean = ffmpeg(
        buildList {
            if (seek) addAll(listOf("-ss", "2"))
            addAll(listOf("-i", data.path, "-an", "-sn", "-frames:v", "1", "-vf", "scale=$SIZE:-2", "-q:v", "4"))
            addAll(listOf("-c:v", "mjpeg", "-pix_fmt", "yuvj420p", "-f", "image2", "-update", "1", out.path))
        },
        out,
    )

    private fun ffmpegImage(out: File): Boolean = ffmpeg(
        listOf("-i", data.path, "-frames:v", "1", "-c:v", "png", "-f", "image2", "-update", "1", out.path), out,
    )

    private fun ffmpeg(args: List<String>, out: File): Boolean = try {
        val session = FFmpegKit.executeWithArguments((listOf("-y", "-hide_banner") + args).toTypedArray())
        ReturnCode.isSuccess(session.returnCode) && out.length() > 0
    } catch (_: Throwable) {
        false
    }

    class Factory(private val context: Context) : Fetcher.Factory<Preview> {
        override fun create(data: Preview, options: Options, imageLoader: ImageLoader): Fetcher = PreviewFetcher(data, context)
    }

    companion object {
        private const val SIZE = 512
        private const val MAX_CACHE_BYTES = 200L * 1024 * 1024
        private val slots = Semaphore(3)

        private fun cacheDir(context: Context) = File(context.cacheDir, "previews").apply { mkdirs() }

        private fun hash(text: String) =
            MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        /** Deletes the least used thumbnails when the cache goes over 200 MB. */
        fun trimCache(context: Context) {
            val files = cacheDir(context).listFiles().orEmpty().sortedByDescending { it.lastModified() }
            var total = 0L
            files.forEach {
                total += it.length()
                if (total > MAX_CACHE_BYTES) it.delete()
            }
        }
    }
}
