package io.github.niclar203.kofre.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import io.github.niclar203.kofre.R
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Crop as fractions (0..1) of the photo already rotated and flipped, as seen while editing. */
data class CropRect(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val isFull: Boolean get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f
}

data class PhotoEdit(
    val quarterTurns: Int = 0,
    val flipped: Boolean = false,
    val crop: CropRect = CropRect(),
    /** -1..1, 0 = no change. */
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
) {
    val hasColor: Boolean get() = brightness != 0f || contrast != 0f || saturation != 0f
    val isEmpty: Boolean get() = quarterTurns % 4 == 0 && !flipped && crop.isFull && !hasColor
    val onlyRotation: Boolean get() = quarterTurns % 4 != 0 && !flipped && crop.isFull && !hasColor

    /** 4×5 matrix in Android's format: works the same for the preview and for saving. */
    fun colorMatrix(): FloatArray {
        val c = if (contrast >= 0) 1 + contrast * 1.5f else 1 + contrast * 0.8f
        val offset = 128 * (1 - c) + brightness * 100
        val s = 1 + saturation * if (saturation >= 0) 1.5f else 1f
        val lr = 0.213f * (1 - s)
        val lg = 0.715f * (1 - s)
        val lb = 0.072f * (1 - s)
        return floatArrayOf(
            (lr + s) * c, lg * c, lb * c, 0f, offset,
            lr * c, (lg + s) * c, lb * c, 0f, offset,
            lr * c, lg * c, (lb + s) * c, 0f, offset,
            0f, 0f, 0f, 1f, 0f,
        )
    }
}

object PhotoEditor {
    private val editable = setOf("jpg", "jpeg", "jpe", "jfif", "png", "webp", "heic", "heif", "avif", "bmp")
    private val jpeg = setOf("jpg", "jpeg", "jpe", "jfif")

    fun canEdit(path: String) = path.startsWith("/") && MediaTypes.extension(path) in editable

    data class Saved(val file: File, val reduced: Boolean)

    /** Loads the photo already upright, with at most [maxPixels]. */
    fun load(file: File, maxPixels: Long): Pair<Bitmap, Boolean> {
        if (Build.VERSION.SDK_INT >= 28) {
            var reduced = false
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val sample = sampleFor(info.size.width, info.size.height, maxPixels)
                reduced = sample > 1
                decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
            return bitmap to reduced
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) throw UserError(R.string.err_photo_open)
        val sample = sampleFor(bounds.outWidth, bounds.outHeight, maxPixels)
        val raw = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw UserError(R.string.err_photo_open)
        val exif = runCatching { ExifInterface(file) }.getOrNull()
        val degrees = exif?.rotationDegrees ?: 0
        val flip = exif?.isFlipped == true
        if (degrees == 0 && !flip) return raw to (sample > 1)
        val matrix = Matrix().apply {
            if (flip) postScale(-1f, 1f)
            postRotate(degrees.toFloat())
        }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true) to (sample > 1)
    }

    internal fun sampleFor(width: Int, height: Int, maxPixels: Long): Int {
        var sample = 1
        while (width.toLong() / sample * (height / sample) > maxPixels) sample *= 2
        return sample
    }

    fun render(source: Bitmap, edit: PhotoEdit): Bitmap {
        val matrix = Matrix().apply {
            postRotate(90f * (edit.quarterTurns.mod(4)))
            if (edit.flipped) postScale(-1f, 1f)
        }
        val turned = if (matrix.isIdentity) source else Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        val x = (edit.crop.left.coerceIn(0f, 1f) * turned.width).roundToInt().coerceIn(0, turned.width - 1)
        val y = (edit.crop.top.coerceIn(0f, 1f) * turned.height).roundToInt().coerceIn(0, turned.height - 1)
        val w = max(1, (edit.crop.right.coerceIn(0f, 1f) * turned.width).roundToInt() - x).coerceAtMost(turned.width - x)
        val h = max(1, (edit.crop.bottom.coerceIn(0f, 1f) * turned.height).roundToInt() - y).coerceAtMost(turned.height - y)
        if (!edit.hasColor) return if (edit.crop.isFull) turned else Bitmap.createBitmap(turned, x, y, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(edit.colorMatrix())) }
        Canvas(out).drawBitmap(turned, -x.toFloat(), -y.toFloat(), paint)
        return out
    }

    /**
     * Saves the edit. With [replace] the original goes to the trash, it is never lost; without it a copy is created
     * next to it. Blocking.
     */
    fun save(context: Context, file: File, edit: PhotoEdit, replace: Boolean): Saved {
        val ext = MediaTypes.extension(file.name)
        val folder = file.parentFile ?: throw UserError(R.string.err_save)
        val temp = File(folder, ".editando-${System.nanoTime()}.tmp")
        val modified = file.lastModified()
        var reduced = false
        val outExt: String
        try {
            if (edit.onlyRotation && ext in jpeg) {
                // Rotating a JPG does not need recompressing it: marking the orientation is enough.
                file.copyTo(temp)
                ExifInterface(temp).apply {
                    // Without an orientation tag, rotate() would do nothing.
                    if (getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) == ExifInterface.ORIENTATION_UNDEFINED) resetOrientation()
                    rotate(90 * edit.quarterTurns.mod(4))
                    saveAttributes()
                }
                outExt = ext
            } else {
                val (format, extension) = when (ext) {
                    "png" -> Bitmap.CompressFormat.PNG to "png"
                    // WEBP_LOSSY does not exist before Android 11; earlier versions only have this one.
                    "webp" -> {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP to "webp"
                    }
                    in jpeg -> Bitmap.CompressFormat.JPEG to ext
                    else -> Bitmap.CompressFormat.JPEG to "jpg"
                }
                outExt = extension
                val result = renderSafely(file, edit).also { reduced = it.second }.first
                val written = temp.outputStream().use { result.compress(format, 95, it) }
                if (!written || temp.length() == 0L) throw UserError(R.string.err_save)
                copyExif(file, temp)
            }
            val base = file.name.substringBeforeLast('.')
            if (replace) {
                Trash.put(file, MediaLibrary.storageRoots(context))
                val target = File(folder, "$base.$outExt").let { if (it.exists()) FileOps.uniqueTarget(folder, it.name) else it }
                if (!temp.renameTo(target)) throw UserError(R.string.err_save)
                target.setLastModified(modified)
                return Saved(target, reduced)
            }
            val target = FileOps.uniqueTarget(folder, "${base}_${context.getString(R.string.edited_suffix)}.$outExt")
            if (!temp.renameTo(target)) throw UserError(R.string.err_save)
            return Saved(target, reduced)
        } finally {
            temp.delete()
        }
    }

    /** 100-megapixel photos do not fit in the memory of many phones: they are scaled down until they fit. */
    private fun renderSafely(file: File, edit: PhotoEdit): Pair<Bitmap, Boolean> {
        var limit = 64_000_000L
        while (true) {
            try {
                val (source, reduced) = load(file, limit)
                return render(source, edit) to reduced
            } catch (e: OutOfMemoryError) {
                limit /= 4
                if (limit < 2_000_000) throw UserError(R.string.err_memory, cause = e)
            }
        }
    }

    private val keptTags = listOf(
        ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
        ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    )

    private fun copyExif(from: File, to: File) {
        runCatching {
            val source = ExifInterface(from)
            val target = ExifInterface(to)
            keptTags.forEach { tag -> source.getAttribute(tag)?.let { target.setAttribute(tag, it) } }
            target.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            target.saveAttributes()
        }
    }

    /** Copy without location for sharing. Returns null if the format does not allow removing it. */
    fun withoutLocation(context: Context, file: File): File? {
        if (MediaTypes.extension(file.name) !in jpeg + setOf("png", "webp")) return null
        val dir = File(context.cacheDir, "compartir/${System.nanoTime()}").apply { mkdirs() }
        val copy = File(dir, file.name)
        return runCatching {
            file.copyTo(copy)
            ExifInterface(copy).apply {
                gpsTags.forEach { setAttribute(it, null) }
                saveAttributes()
            }
            copy
        }.getOrElse { copy.delete(); null }
    }

    private val gpsTags = listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_XMP,
    )
}
