package app.nocturne.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import java.nio.ByteBuffer

@Composable
actual fun AnimatedImage(bytes: ByteArray, modifier: Modifier, zoom: Float, focusX: Float, focusY: Float) {
    val drawable: Drawable = remember(bytes) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
            else android.graphics.drawable.BitmapDrawable(null, android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        }.getOrNull()
    } ?: return
    var tick by remember { mutableIntStateOf(0) }
    val animated = Build.VERSION.SDK_INT >= 28 && drawable is AnimatedImageDrawable
    DisposableEffect(drawable) {
        if (animated) (drawable as AnimatedImageDrawable).start()
        onDispose { if (animated) (drawable as AnimatedImageDrawable).stop() }
    }
    LaunchedEffect(drawable) { if (animated) while (true) withFrameNanos { tick++ } }
    Canvas(modifier) {
        tick
        val iw = drawable.intrinsicWidth.toFloat().takeIf { it > 0 } ?: return@Canvas
        val ih = drawable.intrinsicHeight.toFloat().takeIf { it > 0 } ?: return@Canvas
        val part = visiblePart(iw, ih, size.width, size.height, zoom, focusX, focusY)
        // the whole image scaled so its visible part fills the box
        val w = size.width / part[2]
        val h = size.height / part[3]
        val l = (-part[0] * w).toInt()
        val t = (-part[1] * h).toInt()
        drawable.setBounds(l, t, l + w.toInt(), t + h.toInt())
        drawIntoCanvas { drawable.draw(it.nativeCanvas) }
    }
}

actual fun imageSize(bytes: ByteArray): Pair<Int, Int>? = runCatching {
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    (o.outWidth to o.outHeight).takeIf { it.first > 0 && it.second > 0 }
}.getOrNull()
