package io.github.niclar203.kofre.ui

import androidx.exifinterface.media.ExifInterface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.PhotoEditor
import io.github.niclar203.kofre.core.Preview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

class PhotoActions(
    val back: () -> Unit = {},
    val share: (String) -> Unit = {},
    val delete: (String, Boolean) -> Unit = { _, _ -> },
    val edit: (String) -> Unit = {},
    /** Saves the rotation seen on screen into the file. */
    val saveRotation: (String, Int) -> Unit = { _, _ -> },
    val useAs: (String) -> Unit = {},
    val openWith: (String) -> Unit = {},
    val favorite: (String) -> Unit = {},
    val systemBars: (Boolean) -> Unit = {},
)

@Composable
fun PhotoScreen(
    photos: List<String>, start: Int, actions: PhotoActions, favorites: Set<String> = emptySet(), private: Boolean = false, trashDays: Int = 30,
    slideSeconds: Int = 4, slideShuffle: Boolean = false, versions: Map<String, Long> = emptyMap(),
) {
    val pager = rememberPagerState(start) { photos.size }
    var bars by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var rotation by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sliding by remember { mutableStateOf(false) }
    val current = photos[pager.currentPage.coerceAtMost(photos.lastIndex)]
    // A photo opened from another app arrives as content:// and cannot be deleted or shared again.
    val isFile = current.startsWith("/") && !private
    val favorite = current in favorites

    LaunchedEffect(bars) { actions.systemBars(bars) }
    LaunchedEffect(pager.currentPage, versions[current]) {
        zoomed = false
        rotation = 0
    }
    LaunchedEffect(sliding, photos.size) {
        if (!sliding) return@LaunchedEffect
        bars = false
        while (photos.size > 1) {
            delay(slideSeconds * 1000L)
            val next = if (slideShuffle) generateSequence { photos.indices.random() }.first { it != pager.currentPage } else (pager.currentPage + 1) % photos.size
            // Going from the last back to the first by swiping through all of them would be dizzying.
            if (next == pager.currentPage + 1) pager.animateScrollToPage(next) else pager.scrollToPage(next)
        }
    }
    val view = LocalView.current
    DisposableEffect(sliding) {
        view.keepScreenOn = sliding
        onDispose { view.keepScreenOn = false }
    }
    BackHandler(sliding) { sliding = false; bars = true }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { photos[it] }, pageSpacing = 16.dp) { page ->
                ZoomablePhoto(
                    photos[page], versions[photos[page]] ?: 0, if (page == pager.currentPage) rotation else 0,
                    onTap = { if (sliding) { sliding = false; bars = true } else bars = !bars },
                    onZoomed = { if (page == pager.currentPage) zoomed = it },
                )
            }
            AnimatedVisibility(bars, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().background(Color(0x99000000)).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(actions.back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(if (current.startsWith("/")) current.substringAfterLast('/') else stringResource(R.string.photo), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (photos.size > 1) Text(stringResource(R.string.n_of_m, pager.currentPage + 1, photos.size), style = MaterialTheme.typography.bodySmall)
                    }
                    if (isFile) IconButton({ actions.favorite(current) }) {
                        Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add))
                    }
                    if (photos.size > 1) IconButton({ sliding = true }) { Icon(Icons.Rounded.Slideshow, stringResource(R.string.slideshow)) }
                    if (isFile) Box {
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(stringResource(R.string.use_as)) }, { menu = false; actions.useAs(current) })
                            DropdownMenuItem({ Text(stringResource(R.string.open_with)) }, { menu = false; actions.openWith(current) })
                            DropdownMenuItem({ Text(stringResource(R.string.details)) }, { menu = false; dialog = "detalles" })
                        }
                    }
                }
            }
            AnimatedVisibility(bars, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Column(Modifier.fillMaxWidth().background(Color(0x99000000)).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (rotation % 360 != 0 && isFile && PhotoEditor.canEdit(current)) {
                        TextButton({ actions.saveRotation(current, rotation / 90) }) { Text(stringResource(R.string.save_rotation)) }
                    }
                    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        IconButton({ rotation += 90 }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.rotate)) }
                        if (isFile) {
                            if (PhotoEditor.canEdit(current)) IconButton({ actions.edit(current) }) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit)) }
                            IconButton({ actions.share(current) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                            IconButton({ dialog = "eliminar" }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                        }
                    }
                }
            }
        }
    }
    when (dialog) {
        "eliminar" -> ConfirmDelete(1, current.substringAfterLast('/'), trashDays, { dialog = null }) { forever -> dialog = null; actions.delete(current, forever) }
        "detalles" -> PhotoDetails(current) { dialog = null }
    }
}

@Composable
private fun ZoomablePhoto(path: String, version: Long, rotation: Int, onTap: () -> Unit, onZoomed: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var photo by remember { mutableStateOf(Size.Zero) }
    val angle by animateFloatAsState(rotation.toFloat(), label = "giro")
    // Rotated 90°, the photo shrinks or grows to keep filling the whole screen.
    val fit by animateFloatAsState(if (rotation % 180 == 0) 1f else sidewaysFit(photo, box), label = "ajuste")
    val tap by rememberUpdatedState(onTap)
    val zoomChanged by rememberUpdatedState(onZoomed)

    fun apply(newScale: Float, newOffset: Offset, size: IntSize) {
        scale = newScale.coerceIn(1f, 8f)
        val maxX = size.width * (scale - 1) / 2
        val maxY = size.height * (scale - 1) / 2
        offset = Offset(newOffset.x.coerceIn(-maxX, maxX), newOffset.y.coerceIn(-maxY, maxY))
        zoomChanged(scale > 1.01f)
    }
    /** Keeps the same point of the photo under the finger when the scale changes. */
    fun zoomAround(point: Offset, factor: Float, pan: Offset, size: IntSize) {
        val target = (scale * factor).coerceIn(1f, 8f)
        val center = Offset(size.width / 2f, size.height / 2f)
        val fromCenter = point - center
        apply(target, fromCenter - (fromCenter - offset) * (target / scale) + pan, size)
    }

    Box(
        Modifier.fillMaxSize().onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { if (scale > 1.01f) apply(1f, Offset.Zero, size) else zoomAround(it, 2.5f, Offset.Zero, size) },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // With one finger and no zoom, the gesture is for moving to the next photo.
                        if (fingers > 1 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (zoom != 1f || pan != Offset.Zero) {
                                zoomAround(event.calculateCentroid(useCurrent = false), zoom, pan, size)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        Alignment.Center,
    ) {
        val context = LocalContext.current
        val request = remember(path, version) {
            val model: Any = if (path.startsWith("/")) Preview.modelFor(path, File(path).lastModified()) ?: File(path) else path
            // More resolution than the screen so zooming keeps the detail.
            ImageRequest.Builder(context).data(model).size(3072, 3072)
                .memoryCacheKeyExtra("modificado", if (path.startsWith("/")) File(path).lastModified().toString() else "").build()
        }
        AsyncImage(
            request, path.substringAfterLast('/'),
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale * fit
                scaleY = scale * fit
                translationX = offset.x
                translationY = offset.y
                rotationZ = angle
            },
            contentScale = ContentScale.Fit,
            onState = {
                loading = it is AsyncImagePainter.State.Loading
                failed = it is AsyncImagePainter.State.Error
                if (it is AsyncImagePainter.State.Success) photo = it.painter.intrinsicSize
            },
        )
        if (loading) CircularProgressIndicator(color = Color.White)
        if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.BrokenImage, null)
            Text(stringResource(R.string.err_photo_open))
        }
    }
}

/** Factor that makes a landscape photo fit in [box] where it fitted before in portrait. */
internal fun sidewaysFit(photo: Size, box: IntSize): Float {
    if (photo == Size.Unspecified || photo.width <= 0 || photo.height <= 0 || box == IntSize.Zero) return 1f
    val upright = minOf(box.width / photo.width, box.height / photo.height)
    val sideways = minOf(box.width / photo.height, box.height / photo.width)
    return sideways / upright
}

@Composable
private fun PhotoDetails(path: String, onDismiss: () -> Unit) {
    val details by produceState(emptyList<Pair<Int, String>>(), path) {
        value = withContext(Dispatchers.IO) {
            val file = File(path)
            buildList {
                add(R.string.name to file.name)
                add(R.string.location to file.parent.orEmpty())
                add(R.string.sort_size to Format.size(file.length()))
                add(R.string.sort_modified to Format.date(file.lastModified()))
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth > 0) add(R.string.resolution to "${bounds.outWidth} × ${bounds.outHeight}")
                runCatching { ExifInterface(path) }.getOrNull()?.let { exif ->
                    val camera = listOfNotNull(exif.getAttribute(ExifInterface.TAG_MAKE), exif.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").trim()
                    if (camera.isNotEmpty()) add(R.string.camera to camera)
                    exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { add(R.string.taken to it) }
                    exif.latLong?.let { (lat, lon) -> add(R.string.coordinates to String.format(java.util.Locale.ROOT, "%.5f, %.5f", lat, lon)) }
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(R.string.details)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { details.forEach { (label, value) -> Detail(stringResource(label), value) } } },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
