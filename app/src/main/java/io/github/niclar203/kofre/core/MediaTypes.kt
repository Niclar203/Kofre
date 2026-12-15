package io.github.niclar203.kofre.core

import android.webkit.MimeTypeMap
import java.io.File
import java.util.Locale

enum class MediaKind { VIDEO, AUDIO, IMAGE, OTHER }

/** Classifies files by extension. libVLC decides what actually plays. */
object MediaTypes {
    val video = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "qt", "wmv", "asf", "flv", "f4v", "3gp", "3g2",
        "mpg", "mpeg", "mpe", "m1v", "m2v", "vob", "ts", "m2ts", "mts", "trp", "tp", "tod",
        "ogv", "ogm", "rm", "rmvb", "divx", "xvid", "dv", "mxf", "nut", "nsv", "gxf", "amv",
        "h264", "264", "h265", "265", "hevc", "ivf", "y4m", "wtv", "mjpg", "mjpeg",
    )
    val audio = setOf(
        "mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav", "wave", "wma", "amr", "awb",
        "aif", "aiff", "aifc", "ape", "alac", "ac3", "eac3", "dts", "mka", "mid", "midi", "mp2",
        "mpc", "ra", "tta", "wv", "au", "snd", "caf", "spx", "dsf", "dff", "xm", "s3m", "it",
    )

    /** Formats Android cannot decode on its own: they are opened with FFmpeg. */
    val imageViaFfmpeg = setOf(
        "tif", "tiff", "tga", "pcx", "ppm", "pgm", "pbm", "pnm", "psd", "dds", "jp2", "j2k", "exr", "hdr", "sgi", "xbm",
    )
    val image = setOf(
        "jpg", "jpeg", "jpe", "jfif", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "ico",
        "dng", "cr2", "nef", "arw", "rw2", "orf", "raf", "pef", "srw", "wbmp",
    ) + imageViaFfmpeg

    private val mimeOverrides = mapOf(
        "mkv" to "video/x-matroska", "flv" to "video/x-flv", "rmvb" to "video/vnd.rn-realvideo",
        "rm" to "video/vnd.rn-realvideo", "vob" to "video/mpeg", "ts" to "video/mp2t", "m2ts" to "video/mp2t",
        "mts" to "video/mp2t", "opus" to "audio/ogg", "mka" to "audio/x-matroska", "ape" to "audio/x-ape",
    )

    fun extension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot < name.lastIndexOf('/') + 2) "" else name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun kindOf(name: String): MediaKind = when (extension(name)) {
        in video -> MediaKind.VIDEO
        in audio -> MediaKind.AUDIO
        in image -> MediaKind.IMAGE
        else -> MediaKind.OTHER
    }

    fun kindOf(file: File): MediaKind = kindOf(file.name)

    fun mimeOf(name: String): String {
        val ext = extension(name)
        mimeOverrides[ext]?.let { return it }
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        return when (kindOf(name)) {
            MediaKind.VIDEO -> "video/*"
            MediaKind.AUDIO -> "audio/*"
            MediaKind.IMAGE -> "image/*"
            MediaKind.OTHER -> "application/octet-stream"
        }
    }
}
