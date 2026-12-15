package io.github.niclar203.kofre.convert

import android.content.Context
import android.net.Uri
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.FFmpegKitConfig
import com.antonkarpenko.ffmpegkit.ReturnCode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/** Takes a still from a video with FFmpeg, which opens the same formats as the player. */
object FrameGrabber {
    /** [height] 0 keeps its real size. Fixes videos with non-square pixels, which would otherwise come out squashed. */
    fun arguments(input: String, output: String, positionMs: Long, height: Int = 0): List<String> = listOf(
        "-y", "-hide_banner", "-ss", String.format(Locale.ROOT, "%.3f", positionMs.coerceAtLeast(0) / 1000.0), "-i", input, "-frames:v", "1", "-an",
        "-vf", "scale=trunc(iw*sar/2)*2:ih,setsar=1" + if (height > 0) ",scale=-2:$height" else "", "-q:v", "2", "-f", "image2", "-update", "1", output,
    )

    /** [source] is a path or a content:// address. Returns whether it worked. When cancelled, FFmpeg stops. */
    suspend fun grab(context: Context, source: String, positionMs: Long, target: File, height: Int = 0): Boolean {
        // At the end of the video there may be no frame left after the requested point: try a little earlier.
        for (at in listOf(positionMs, positionMs - 500, positionMs - 2500)) {
            if (at < 0 && at != positionMs) return false
            val input = if (source.startsWith("/")) source else runCatching { FFmpegKitConfig.getSafParameterForRead(context, Uri.parse(source)) }.getOrNull() ?: return false
            if (run(arguments(input, target.path, at, height)) && target.length() > 0) return true
            target.delete()
        }
        return false
    }

    private suspend fun run(arguments: List<String>): Boolean = try {
        suspendCancellableCoroutine { continuation ->
            val session = FFmpegKit.executeWithArgumentsAsync(arguments.toTypedArray()) { done -> if (continuation.isActive) continuation.resume(ReturnCode.isSuccess(done.returnCode)) }
            continuation.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
        }
    } catch (_: LinkageError) {
        false
    }
}
