package app.nocturne.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Draws a still image or an animated GIF, cropped to fill.
 * [zoom] goes past plain cover-fill; [focusX] / [focusY] (0..1 of the image) is the centre of what shows.
 */
@Composable
expect fun AnimatedImage(bytes: ByteArray, modifier: Modifier = Modifier, zoom: Float = 1f, focusX: Float = 0.5f, focusY: Float = 0.5f)

/** Pixel size of an encoded image, or null if it can't be read. */
expect fun imageSize(bytes: ByteArray): Pair<Int, Int>?

/** Part of the image (fractions: left, top, width, height) that a [boxW] x [boxH] box shows. */
fun visiblePart(iw: Float, ih: Float, boxW: Float, boxH: Float, zoom: Float, fx: Float, fy: Float): FloatArray {
    val k = maxOf(boxW / iw, boxH / ih) * zoom.coerceAtLeast(1f)
    val w = (boxW / k / iw).coerceAtMost(1f)
    val h = (boxH / k / ih).coerceAtMost(1f)
    val cx = fx.coerceIn(w / 2, 1 - w / 2)
    val cy = fy.coerceIn(h / 2, 1 - h / 2)
    return floatArrayOf(cx - w / 2, cy - h / 2, w, h)
}
