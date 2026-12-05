package app.nocturne.ui

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.nocturne.data.AppBackground
import app.nocturne.i18n.t
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Width / height of the area the app background fills, so the editor's frame has the same shape. */
object BackgroundAspect {
    var value by androidx.compose.runtime.mutableStateOf(16f / 9f)
}

@Composable
fun BackgroundCropDialog(bytes: ByteArray, onDismiss: () -> Unit) {
    val dims = remember(bytes) { imageSize(bytes) }
    val crop by AppBackground.crop.collectAsState()
    val done = { AppBackground.setCrop(AppBackground.crop.value, save = true); onDismiss() }
    if (dims == null) return
    val iw = dims.first.toFloat()
    val ih = dims.second.toFloat()
    val aspect = BackgroundAspect.value

    fun apply(zoom: Float, cx: Float, cy: Float) {
        val z = zoom.coerceIn(1f, MAX_ZOOM)
        val p = visiblePart(iw, ih, aspect, 1f, z, cx, cy)
        AppBackground.setCrop(AppBackground.Crop(z, p[0] + p[2] / 2, p[1] + p[3] / 2), save = false)
    }
    fun center(c: AppBackground.Crop) = visiblePart(iw, ih, aspect, 1f, c.zoom, c.x, c.y).let { Offset(it[0] + it[2] / 2, it[1] + it[3] / 2) }

    AlertDialog(
        onDismissRequest = done,
        title = { Text(t("Background position")) },
        text = {
            Column {
                Text(t("Drag the frame to pick the part that shows. Pinch, scroll or use the slider to zoom."), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val ratio = iw / ih
                    val w = min(maxWidth.value, 300f * ratio)
                    Box(
                        Modifier.size(w.dp, (w / ratio).dp).clip(pxRound(10.dp))
                            .pointerInput(aspect, iw, ih) {
                                detectTransformGestures { _, pan, zoomChange, _ ->
                                    val c = AppBackground.crop.value
                                    val o = center(c)
                                    apply(c.zoom * zoomChange, o.x + pan.x / size.width, o.y + pan.y / size.height)
                                }
                            }
                            .pointerInput(aspect, iw, ih) {
                                detectTapGestures { p -> apply(AppBackground.crop.value.zoom, p.x / size.width, p.y / size.height) }
                            }
                            .pointerInput(aspect, iw, ih) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val e = awaitPointerEvent()
                                        if (e.type != PointerEventType.Scroll) continue
                                        val dy = e.changes.firstOrNull()?.scrollDelta?.y ?: continue
                                        val c = AppBackground.crop.value
                                        apply(c.zoom * 1.1f.pow(-dy), c.x, c.y)
                                        e.changes.forEach { it.consume() }
                                    }
                                }
                            },
                    ) {
                        AnimatedImage(bytes, Modifier.fillMaxSize())
                        Canvas(Modifier.fillMaxSize()) {
                            val p = visiblePart(iw, ih, aspect, 1f, crop.zoom, crop.x, crop.y)
                            val l = p[0] * size.width
                            val t = p[1] * size.height
                            val r = l + p[2] * size.width
                            val b = t + p[3] * size.height
                            val shade = Color.Black.copy(alpha = 0.55f)
                            drawRect(shade, Offset.Zero, Size(size.width, t))
                            drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                            drawRect(shade, Offset(0f, t), Size(l, b - t))
                            drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                            val thin = Color.White.copy(alpha = 0.35f)
                            for (i in 1..2) {
                                val x = l + (r - l) * i / 3
                                val y = t + (b - t) * i / 3
                                drawLine(thin, Offset(x, t), Offset(x, b), 1f)
                                drawLine(thin, Offset(l, y), Offset(r, y), 1f)
                            }
                            drawRoundRect(Color.White, Offset(l, t), Size(r - l, b - t), CornerRadius(4.dp.toPx()), style = Stroke(2.dp.toPx()))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Zoom"), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(12.dp))
                    Slider(crop.zoom, { z -> apply(z, crop.x, crop.y) }, Modifier.weight(1f), valueRange = 1f..MAX_ZOOM)
                    Spacer(Modifier.width(8.dp))
                    Text("${(crop.zoom * 10).roundToInt() / 10f}×", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(40.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = done) { Text(t("Done")) } },
        dismissButton = { TextButton(onClick = { AppBackground.setCrop(AppBackground.Crop(), save = false) }) { Text(t("Reset")) } },
    )
}

private const val MAX_ZOOM = 6f
