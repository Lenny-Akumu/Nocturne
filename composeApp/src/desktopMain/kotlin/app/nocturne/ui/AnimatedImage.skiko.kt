package app.nocturne.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

@Composable
actual fun AnimatedImage(bytes: ByteArray, modifier: Modifier, zoom: Float, focusX: Float, focusY: Float) {
    val codec = remember(bytes) { runCatching { Codec.makeFromData(Data.makeFromBytes(bytes)) }.getOrNull() } ?: return
    val bitmap = remember(codec) {
        Bitmap().apply {
            allocPixels(codec.imageInfo)
            runCatching { codec.readPixels(this, 0) }
        }
    }
    // the Skia image behind an ImageBitmap is a snapshot, so every frame gets a fresh one
    var image by remember(bitmap) { mutableStateOf(Image.makeFromBitmap(bitmap).toComposeImageBitmap()) }
    LaunchedEffect(codec) {
        val n = codec.frameCount
        if (n <= 1) return@LaunchedEffect
        val info = codec.framesInfo
        var frame = 0
        while (true) {
            delay(info[frame].duration.coerceAtLeast(20).toLong())
            // frames decode on the UI thread: none while the window is in the tray / minimised
            Perf.awaitShown()
            val next = (frame + 1) % n
            runCatching { codec.readPixels(bitmap, next, if (next == 0) -1 else frame) }
            bitmap.notifyPixelsChanged()
            frame = next
            image = Image.makeFromBitmap(bitmap).toComposeImageBitmap()
        }
    }
    Canvas(modifier) {
        val iw = image.width.toFloat()
        val ih = image.height.toFloat()
        if (iw <= 0 || ih <= 0) return@Canvas
        val (l, t, w, h) = visiblePart(iw, ih, size.width, size.height, zoom, focusX, focusY).toList()
        drawImage(
            image,
            srcOffset = IntOffset((l * iw).toInt(), (t * ih).toInt()),
            srcSize = IntSize((w * iw).toInt().coerceAtLeast(1), (h * ih).toInt().coerceAtLeast(1)),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        )
    }
}

actual fun imageSize(bytes: ByteArray): Pair<Int, Int>? = runCatching {
    Codec.makeFromData(Data.makeFromBytes(bytes)).let { it.width to it.height }
}.getOrNull()
