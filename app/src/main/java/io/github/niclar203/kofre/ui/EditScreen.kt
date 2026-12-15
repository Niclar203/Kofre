package io.github.niclar203.kofre.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.CropRect
import io.github.niclar203.kofre.core.PhotoEdit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Rotates the view 90° to the right, also when the photo is flipped, and the crop follows it. */
internal fun PhotoEdit.turnRight(): PhotoEdit = copy(
    quarterTurns = (quarterTurns + if (flipped) 3 else 1) % 4,
    crop = CropRect(1 - crop.bottom, crop.left, 1 - crop.top, crop.right),
)

internal fun PhotoEdit.mirror(): PhotoEdit = copy(flipped = !flipped, crop = CropRect(1 - crop.right, crop.top, 1 - crop.left, crop.bottom))

/** Centered crop with the requested aspect ratio. [imageRatio] is width/height of the photo already rotated. */
internal fun centeredCrop(imageRatio: Float, wanted: Float): CropRect {
    val w = if (wanted >= imageRatio) 1f else wanted / imageRatio
    val h = if (wanted >= imageRatio) imageRatio / wanted else 1f
    return CropRect((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
}

private const val MIN_CROP = 0.05f

/** Due to rounding, the free space can come out a millionth below zero: coerceIn would fail. */
private fun Float.clampTo(max: Float) = coerceIn(0f, max.coerceAtLeast(0f))

/**
 * Moves a side, a corner or the whole crop. [handle] holds -1/0/1 per axis (0,0 = move the whole crop).
 * With [ratio] (in fractions of the photo) the aspect ratio is kept.
 */
internal fun CropRect.drag(handle: Pair<Int, Int>, dx: Float, dy: Float, ratio: Float?): CropRect {
    val (hx, hy) = handle
    if (hx == 0 && hy == 0) {
        val w = right - left
        val h = bottom - top
        val x = (left + dx).clampTo(1 - w)
        val y = (top + dy).clampTo(1 - h)
        return CropRect(x, y, x + w, y + h)
    }
    var l = left
    var t = top
    var r = right
    var b = bottom
    if (hx < 0) l = (l + dx).clampTo(r - MIN_CROP)
    if (hx > 0) r = (r + dx).coerceIn(minOf(l + MIN_CROP, 1f), 1f)
    if (hy < 0) t = (t + dy).clampTo(b - MIN_CROP)
    if (hy > 0) b = (b + dy).coerceIn(minOf(t + MIN_CROP, 1f), 1f)
    if (ratio == null) return CropRect(l, t, r, b)
    // With a fixed ratio the width rules (or the height if a horizontal edge is dragged) and it is fitted to what fits.
    var w = r - l
    var h = b - t
    if (hx != 0) h = w / ratio else w = h * ratio
    val roomX = if (hx < 0) r else if (hx > 0) 1 - l else 1f
    val roomY = if (hy < 0) b else if (hy > 0) 1 - t else 1f
    val k = minOf(1f, roomX / w, roomY / h)
    w *= k
    h *= k
    val cx = (left + right) / 2
    val cy = (top + bottom) / 2
    val x0 = if (hx < 0) r - w else if (hx > 0) l else (cx - w / 2).clampTo(1 - w)
    val y0 = if (hy < 0) b - h else if (hy > 0) t else (cy - h / 2).clampTo(1 - h)
    return CropRect(x0, y0, x0 + w, y0 + h)
}

private enum class Ratio(@param:StringRes val label: Int?, val text: String, val value: Float?) {
    FREE(R.string.crop_free, "", null), SQUARE(null, "1:1", 1f), R43(null, "4:3", 4f / 3), R34(null, "3:4", 3f / 4),
    R169(null, "16:9", 16f / 9), R916(null, "9:16", 9f / 16),
}

@Composable
fun EditScreen(bitmap: Bitmap?, failed: Boolean, saving: Boolean, onCancel: () -> Unit, onSave: (PhotoEdit, Boolean) -> Unit) {
    var edit by remember { mutableStateOf(PhotoEdit()) }
    var ratio by remember { mutableStateOf(Ratio.FREE) }
    var colors by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val close = { if (edit.isEmpty) onCancel() else leaving = true }
    BackHandler(!saving) { close() }

    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close, enabled = !saving) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) }
                Text(stringResource(R.string.edit), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                if (!edit.isEmpty) TextButton({ edit = PhotoEdit(); ratio = Ratio.FREE }, enabled = !saving) { Text(stringResource(R.string.reset)) }
                Button({ asking = true }, Modifier.padding(end = 8.dp), enabled = !edit.isEmpty && !saving) { Text(stringResource(R.string.save)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                when {
                    failed -> Text(stringResource(R.string.err_photo_open))
                    bitmap == null -> CircularProgressIndicator(color = Color.White)
                    else -> CropCanvas(bitmap, edit, ratio.value) { edit = edit.copy(crop = it) }
                }
                if (saving) Box(Modifier.fillMaxSize().background(Color(0x99000000)), Alignment.Center) { CircularProgressIndicator(color = Color.White) }
            }
            if (bitmap == null) return@Column
            fun imageRatio(e: PhotoEdit) = if (e.quarterTurns % 2 == 0) bitmap.width.toFloat() / bitmap.height else bitmap.height.toFloat() / bitmap.width
            if (colors) {
                Adjust(R.string.brightness, edit.brightness) { edit = edit.copy(brightness = it) }
                Adjust(R.string.contrast, edit.contrast) { edit = edit.copy(contrast = it) }
                Adjust(R.string.saturation, edit.saturation) { edit = edit.copy(saturation = it) }
            } else {
                Row(Modifier.fillMaxWidth(), Arrangement.Center) {
                    IconButton({
                        edit = edit.turnRight()
                        ratio.value?.let { edit = edit.copy(crop = centeredCrop(imageRatio(edit), it)) }
                    }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.rotate)) }
                    IconButton({ edit = edit.mirror() }) { Icon(Icons.Rounded.Flip, stringResource(R.string.flip)) }
                }
                ChipRow {
                    Ratio.entries.forEach { r ->
                        FilterChip(ratio == r, {
                            ratio = r
                            edit = edit.copy(crop = r.value?.let { centeredCrop(imageRatio(edit), it) } ?: CropRect())
                        }, { Text(r.label?.let { stringResource(it) } ?: r.text) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.Center) {
                FilterChip(!colors, { colors = false }, { Text(stringResource(R.string.crop)) }, Modifier.padding(horizontal = 4.dp))
                FilterChip(colors, { colors = true }, { Text(stringResource(R.string.adjust)) }, Modifier.padding(horizontal = 4.dp))
            }
        }
    }
    if (asking) androidx.compose.material3.AlertDialog(
        onDismissRequest = { asking = false }, title = { Text(stringResource(R.string.save)) }, text = { Text(stringResource(R.string.edit_save_text)) },
        confirmButton = { TextButton({ asking = false; onSave(edit, false) }) { Text(stringResource(R.string.save_copy)) } },
        dismissButton = { TextButton({ asking = false; onSave(edit, true) }) { Text(stringResource(R.string.replace)) } },
    )
    if (leaving) ConfirmDialog(
        stringResource(R.string.discard_title), stringResource(R.string.discard_text), stringResource(R.string.discard), danger = true, onDismiss = { leaving = false },
    ) { leaving = false; onCancel() }
}

@Composable
private fun Adjust(@StringRes label: Int, value: Float, onChange: (Float) -> Unit) {
    val name = stringResource(label)
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(name, Modifier.width(88.dp), style = MaterialTheme.typography.labelMedium)
        Slider(
            // A small magnet at the center makes it easy to return to "no change".
            value, { onChange(if (abs(it) < 0.04f) 0f else it) }, Modifier.weight(1f).semantics { contentDescription = name }, valueRange = -1f..1f,
        )
        Text("${(value * 100).roundToInt()}", Modifier.width(36.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun CropCanvas(bitmap: Bitmap, edit: PhotoEdit, ratio: Float?, onCrop: (CropRect) -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val sideways = edit.quarterTurns % 2 != 0
    val imageWidth = (if (sideways) bitmap.height else bitmap.width).toFloat()
    val imageHeight = (if (sideways) bitmap.width else bitmap.height).toFloat()
    val filter = if (edit.hasColor) ColorFilter.colorMatrix(ColorMatrix(edit.colorMatrix())) else null
    val margin = with(LocalDensity.current) { 24.dp.toPx() }
    val touch = with(LocalDensity.current) { 36.dp.toPx() }
    val crop by rememberUpdatedState(edit.crop)
    val changed by rememberUpdatedState(onCrop)
    // The chosen ratio is in pixels; the crop is measured in fractions of the photo.
    val fractionRatio = ratio?.let { it * imageHeight / imageWidth }
    val description = stringResource(R.string.crop_area)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val box = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val scale = minOf((box.width - 2 * margin) / imageWidth, (box.height - 2 * margin) / imageHeight).coerceAtLeast(0.001f)
        val frame = Rect(Offset((box.width - imageWidth * scale) / 2, (box.height - imageHeight * scale) / 2), Size(imageWidth * scale, imageHeight * scale))
        fun onScreen(c: CropRect) = Rect(
            frame.left + c.left * frame.width, frame.top + c.top * frame.height, frame.left + c.right * frame.width, frame.top + c.bottom * frame.height,
        )
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = description }.pointerInput(frame, fractionRatio) {
                var handle: Pair<Int, Int>? = null
                detectDragGestures(
                    onDragStart = { p ->
                        val area = onScreen(crop)
                        fun near(a: Float, b: Float) = abs(a - b) < touch
                        val x = if (near(p.x, area.left)) -1 else if (near(p.x, area.right)) 1 else 0
                        val y = if (near(p.y, area.top)) -1 else if (near(p.y, area.bottom)) 1 else 0
                        handle = if (area.inflate(touch).contains(p)) x to y else null
                    },
                ) { change, amount ->
                    val h = handle ?: return@detectDragGestures
                    change.consume()
                    changed(crop.drag(h, amount.x / frame.width, amount.y / frame.height, fractionRatio))
                }
            }
        ) {
            withTransform({
                translate(frame.center.x, frame.center.y)
                // Same as when saving: first rotate, then flip.
                if (edit.flipped) scale(-1f, 1f, Offset.Zero)
                rotate(90f * edit.quarterTurns, Offset.Zero)
                scale(scale, scale, Offset.Zero)
            }) { drawImage(image, Offset(-bitmap.width / 2f, -bitmap.height / 2f), colorFilter = filter) }
            drawCropFrame(frame, onScreen(edit.crop))
        }
    }
}

private fun DrawScope.drawCropFrame(frame: Rect, area: Rect) {
    val shade = Color(0xA6000000)
    drawRect(shade, frame.topLeft, Size(frame.width, area.top - frame.top))
    drawRect(shade, Offset(frame.left, area.bottom), Size(frame.width, frame.bottom - area.bottom))
    drawRect(shade, Offset(frame.left, area.top), Size(area.left - frame.left, area.height))
    drawRect(shade, Offset(area.right, area.top), Size(frame.right - area.right, area.height))
    val line = Color(0x80FFFFFF)
    for (i in 1..2) {
        drawLine(line, Offset(area.left + area.width * i / 3, area.top), Offset(area.left + area.width * i / 3, area.bottom), 1.dp.toPx())
        drawLine(line, Offset(area.left, area.top + area.height * i / 3), Offset(area.right, area.top + area.height * i / 3), 1.dp.toPx())
    }
    drawRect(Color.White, area.topLeft, area.size, style = Stroke(2.dp.toPx()))
    val arm = minOf(20.dp.toPx(), area.width / 3, area.height / 3)
    val thick = 5.dp.toPx()
    listOf(area.topLeft to (1 to 1), area.topRight to (-1 to 1), area.bottomLeft to (1 to -1), area.bottomRight to (-1 to -1)).forEach { (p, d) ->
        drawLine(Color.White, p, p + Offset(arm * d.first, 0f), thick)
        drawLine(Color.White, p, p + Offset(0f, arm * d.second), thick)
    }
}
