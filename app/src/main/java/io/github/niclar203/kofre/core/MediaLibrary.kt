package io.github.niclar203.kofre.core

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

data class MediaFile(
    val path: String,
    val kind: MediaKind,
    val size: Long,
    /** The file's own date: when it was recorded or made. */
    val date: Long,
    val durationMs: Long = 0,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val modified: Long = date,
    val width: Int = 0,
    val height: Int = 0,
    val track: Int = 0,
    /** When it reached the phone. */
    val arrived: Long = date,
) {
    /** Width/height, bounded so a panorama does not break the mosaic. 1 if unknown. */
    val ratio: Float get() = if (width > 0 && height > 0) (width.toFloat() / height).coerceIn(0.5f, 2.2f) else 1f
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
    val folderName: String get() = folder.substringAfterLast('/')
    val displayTitle: String get() = title.ifBlank { name.substringBeforeLast('.') }
}

data class Album(val folder: String, val name: String, val items: List<MediaFile>) {
    val cover: MediaFile get() = items.first()
}

/** Reads Android's media index and adds the formats Android does not recognise. */
class MediaLibrary(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    /** Changes when Android's index changes. Avoids rereading thousands of files for no reason. */
    fun version(): String? = if (Build.VERSION.SDK_INT < 30) null else runCatching {
        MediaStore.getExternalVolumeNames(context).sorted().joinToString { "$it:${MediaStore.getGeneration(context, it)}:${MediaStore.getVersion(context, it)}" }
    }.getOrNull()

    /** Blocking: call from Dispatchers.IO. Newest first. */
    fun load(): List<MediaFile> {
        val found = LinkedHashMap<String, MediaFile>()
        fun add(item: MediaFile?) {
            if (item != null && item.path !in found) found[item.path] = item
        }
        val common = arrayOf(
            MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_ADDED,
        )
        val size = arrayOf(WIDTH, HEIGHT)
        query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, common + DATE_TAKEN + size + ORIENTATION) { add(read(it, MediaKind.IMAGE)) }
        query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, common + DATE_TAKEN + DURATION + size) { add(read(it, MediaKind.VIDEO)) }
        query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            common + DURATION + MediaStore.Audio.Media.TITLE + MediaStore.Audio.Media.ARTIST + MediaStore.Audio.Media.ALBUM +
                MediaStore.Audio.Media.TRACK,
        ) { cursor -> add(read(cursor, MediaKind.AUDIO)?.takeUnless { isSystemTone(it.path) }) }

        // Formats like .rmvb, .flv or .ape usually end up indexed as files with no type. Only those
        // are checked: going by name through the thousands of rows already classified was the slowest part of loading.
        val where = "${MediaStore.Files.FileColumns.MEDIA_TYPE} NOT IN (1, 2, 3) AND ${MediaStore.MediaColumns.SIZE} > 0"
        query(MediaStore.Files.getContentUri("external"), common, where) { cursor ->
            val path = cursor.string(MediaStore.MediaColumns.DATA) ?: return@query
            val kind = MediaTypes.kindOf(path)
            if (kind != MediaKind.OTHER && path !in found && "/${Trash.DIR}/" !in path && "/." !in path) {
                add(read(cursor, kind)?.takeUnless { kind == MediaKind.AUDIO && isSystemTone(it.path) })
            }
        }
        return found.values.sortedByDescending { it.arrived }
    }

    private fun query(
        uri: Uri, columns: Array<String>, where: String? = null, args: Array<String>? = null, each: (Cursor) -> Unit,
    ) {
        // A table that fails on some manufacturer must not leave the whole gallery empty: it retries with
        // the basic columns, which always exist.
        runCatching { run(uri, columns, where, args, each) }
            .recoverCatching { run(uri, columns.copyOf(4).requireNoNulls(), where, args, each) }
            .onFailure { android.util.Log.w("MediaLibrary", "Falló la consulta de $uri", it) }
    }

    private fun run(uri: Uri, columns: Array<String>, where: String?, args: Array<String>?, each: (Cursor) -> Unit) {
        resolver.query(uri, columns, where, args, null)?.use { while (it.moveToNext()) each(it) }
    }

    private fun read(c: Cursor, kind: MediaKind): MediaFile? {
        val path = c.string(MediaStore.MediaColumns.DATA) ?: return null
        val size = c.long(MediaStore.MediaColumns.SIZE)
        // The index may keep files that were already deleted.
        if (size <= 0 && File(path).length() <= 0) return null
        val modified = c.long(MediaStore.MediaColumns.DATE_MODIFIED) * 1000
        val taken = c.long(DATE_TAKEN)
        val artist = c.string(MediaStore.Audio.Media.ARTIST).orEmpty()
        val sideways = c.long(ORIENTATION) % 180 != 0L
        val width = c.long(WIDTH).toInt()
        val height = c.long(HEIGHT).toInt()
        return MediaFile(
            path = path,
            kind = kind,
            size = size,
            date = if (taken > 0) taken else modified,
            durationMs = c.long(DURATION),
            title = c.string(MediaStore.Audio.Media.TITLE).orEmpty(),
            artist = if (artist == MediaStore.UNKNOWN_STRING) "" else artist,
            album = c.string(MediaStore.Audio.Media.ALBUM).orEmpty(),
            modified = modified,
            width = if (sideways) height else width,
            height = if (sideways) width else height,
            // "1003" is track 3 of disc 1.
            track = c.long(MediaStore.Audio.Media.TRACK).toInt(),
            arrived = arrivalOf(path, taken, c.long(MediaStore.MediaColumns.DATE_ADDED) * 1000, modified),
        )
    }

    private fun Cursor.string(column: String): String? = getColumnIndex(column).let { if (it < 0 || isNull(it)) null else getString(it) }
    private fun Cursor.long(column: String): Long = getColumnIndex(column).let { if (it < 0 || isNull(it)) 0 else getLong(it) }

    companion object {
        private const val DATE_TAKEN = "datetaken"
        private const val DURATION = "duration"
        private const val WIDTH = "width"
        private const val HEIGHT = "height"
        private const val ORIENTATION = "orientation"
        private val toneFolders = listOf("/Ringtones/", "/Notifications/", "/Alarms/")

        /**
         * The day a file reached the phone: downloaded, copied, extracted… What the camera records goes by when it was recorded,
         * because after changing phones Android would say it all arrived on the same day.
         */
        fun arrivalOf(path: String, taken: Long, added: Long, modified: Long): Long = when {
            taken > 0 && "/DCIM/Camera/" in path -> taken
            added > 0 -> added
            else -> modified
        }

        fun isSystemTone(path: String) = toneFolders.any { it in path }

        /** What is not a photo, video or music: folders, documents, ZIP… */
        fun isPlainFile(file: File) = MediaTypes.kindOf(file) == MediaKind.OTHER || file.isDirectory

        /** Storage roots: internal storage first, then SD cards or USB drives. */
        fun storageRoots(context: Context): List<File> =
            context.getExternalFilesDirs(null).filterNotNull()
                .map { File(it.path.substringBefore("/Android/data")) }
                .distinct()

        fun hasAllFilesAccess(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= 30) android.os.Environment.isExternalStorageManager()
            else context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    }
}
