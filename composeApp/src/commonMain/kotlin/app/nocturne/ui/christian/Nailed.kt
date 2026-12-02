package app.nocturne.ui.christian

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun Density.nail(size: Size): Pair<Float, Float> {
    val r = (minOf(size.width, size.height) * 0.055f).coerceIn(2.5.dp.toPx(), 7.dp.toPx())
    return r to r * 1.8f
}

/** A cover hung on a nail: it swings a little when the list moves. */
@Composable
fun Nailed(modifier: Modifier, content: @Composable () -> Unit) {
    val swing = remember { Animatable(0f) }
    val last = remember { floatArrayOf(Float.NaN, Float.NaN) }
    val scope = rememberCoroutineScope()
    Box(modifier.onGloballyPositioned { c ->
        val p = c.positionInRoot()
        if (!last[0].isNaN()) {
            val d = (p.y - last[1]) + (p.x - last[0]) * 0.6f
            if (abs(d) > 0.5f) scope.launch {
                swing.snapTo((swing.value - d * 0.12f).coerceIn(-9f, 9f))
                swing.animateTo(0f, spring(dampingRatio = 0.16f, stiffness = 55f))
            }
        }
        last[0] = p.x; last[1] = p.y
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            rotationZ = swing.value
            transformOrigin = TransformOrigin(0.5f, (nail(size).second / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f))
        }) { content() }
        Canvas(Modifier.fillMaxSize()) {
            val (r, y) = nail(size)
            val c = Offset(size.width / 2, y)
            drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.05f, c + Offset(r * 0.25f, r * 0.35f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFF4F4F4), Color(0xFF9A9A9A), Color(0xFF3C3C3C)), c - Offset(r * 0.35f, r * 0.35f), r * 1.6f), r, c)
            drawCircle(Color.White.copy(alpha = 0.7f), r * 0.28f, c - Offset(r * 0.38f, r * 0.38f))
        }
    }
}
