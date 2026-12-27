package app.nocturne.ui.style.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.nocturne.ui.theme.LocalDarkTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

// Where and how hard a piece of glass is touched.
internal class GlassGel(private val scope: CoroutineScope) {
    private val amount = Animatable(0f)
    private val drag = Animatable(Offset.Zero, Offset.VectorConverter)
    private var at by mutableStateOf(Offset.Zero)

    // only watches, clicks and drags work as before
    val watch = Modifier.pointerInput(this) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            at = down.position
            scope.launch { amount.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 700f)) }
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    at = c.position
                    val d = c.position - down.position
                    scope.launch { drag.snapTo(d) }
                }
            } finally {
                scope.launch { amount.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 320f)) }
                scope.launch { drag.animateTo(Offset.Zero, spring(dampingRatio = 0.5f, stiffness = 320f)) }
            }
        }
    }

    val bend: GraphicsLayerScope.() -> Unit = {
        val p = amount.value
        val d = drag.value
        if ((p != 0f || d != Offset.Zero) && size.minDimension > 0f) {
            val s = 1f + minOf(0.1f, 8.dp.toPx() / size.maxDimension) * p
            val reach = 5.dp.toPx()
            val x = tanh(d.x / (reach * 24f))
            val y = tanh(d.y / (reach * 24f))
            translationX = reach * x
            translationY = reach * y
            // stretches along the pull, thins across it
            val pull = reach * 1.4f
            scaleX = s + pull / size.width * (abs(x) - abs(y) * 0.5f)
            scaleY = s + pull / size.height * (abs(y) - abs(x) * 0.5f)
        }
    }

    fun DrawScope.glow(strength: Float) {
        val a = amount.value.coerceIn(0f, 1f)
        if (a <= 0f) return
        drawRect(Color.White, alpha = a * strength * 0.25f, blendMode = BlendMode.Plus)
        drawRect(
            Brush.radialGradient(listOf(Color.White.copy(alpha = strength), Color.Transparent), at, maxOf(size.minDimension * 1.4f, 1f)),
            alpha = a, blendMode = BlendMode.Plus,
        )
    }
}

@Composable
internal fun rememberGlassGel(): GlassGel {
    val scope = rememberCoroutineScope()
    return remember { GlassGel(scope) }
}

// Selection lens of the tab bar: [pos] in tabs, [lift] 0 = resting pill, 1 = raised drop of glass.
internal class TabLens(var selected: Int) {
    val pos = Animatable(selected.toFloat())
    val lift = Animatable(0f)

    suspend fun settle(to: Float) = coroutineScope {
        if (abs(pos.value - to) > 0.01f) {
            launch { lift.animateTo(1f, spring(stiffness = 900f)) }
            pos.animateTo(to, spring(dampingRatio = 0.72f, stiffness = 380f))
        }
        lift.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 300f))
    }
}

internal fun Modifier.tabDrag(tabs: TabLens, itemWidth: Dp, last: Int, onSelect: (Int) -> Unit): Modifier = composed {
    val scope = rememberCoroutineScope()
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val select by rememberUpdatedState(onSelect)
    pointerInput(tabs, itemWidth, last, dir) {
        var from = 0f
        var moved = 0f
        fun home() { scope.launch { tabs.settle(tabs.selected.toFloat()) } }
        detectHorizontalDragGestures(
            onDragStart = {
                from = it.x
                moved = 0f
                scope.launch { tabs.lift.animateTo(1f, spring(stiffness = 900f)) }
            },
            onDragEnd = {
                val w = itemWidth.toPx()
                val tap = abs(moved) < w / 3
                // a mouse "drags" within a pixel: a short move is still a click on the tab under it
                val to = tabTarget(if (dir < 0) size.width - from else from, tabs.pos.targetValue, tap, w, last)
                if (to == tabs.selected) { home(); if (tap) select(to) }
                else { scope.launch { tabs.settle(to.toFloat()) }; select(to) }
            },
            onDragCancel = ::home,
        ) { c, dx ->
            c.consume()
            moved += dx
            scope.launch { tabs.pos.snapTo((tabs.pos.value + dir * dx / itemWidth.toPx()).coerceIn(0f, last.toFloat())) }
        }
    }
}

internal fun tabTarget(pressedAt: Float, lens: Float, tap: Boolean, itemWidth: Float, last: Int): Int =
    (if (tap) (pressedAt / itemWidth).toInt() else lens.roundToInt()).coerceIn(0, last)

@Composable
internal fun TabLensView(tabs: TabLens, backdrop: Backdrop, modifier: Modifier, alpha: () -> Float) {
    val dark = LocalDarkTheme.current
    val rest = if (dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.06f)
    Box(
        modifier.drawBackdrop(
            backdrop,
            shape = { RoundedCornerShape(50) },
            effects = {
                val l = tabs.lift.value.coerceIn(0f, 1f)
                if (l > 0.01f) lens(12.dp.toPx() * l, 18.dp.toPx() * l, chromaticAberration = true)
            },
            highlight = { Highlight.Default.copy(alpha = tabs.lift.value.coerceIn(0f, 1f)) },
            shadow = { Shadow(radius = 14.dp, color = Color.Black.copy(alpha = 0.22f * tabs.lift.value.coerceIn(0f, 1f))) },
            innerShadow = { InnerShadow(radius = 8.dp, color = Color.Black.copy(alpha = 0.16f * tabs.lift.value.coerceIn(0f, 1f))) },
            layerBlock = {
                this.alpha = alpha()
                val l = tabs.lift.value
                val v = (tabs.pos.velocity * 0.03f).coerceIn(-0.2f, 0.2f)
                scaleX = (1f + 0.14f * l) * (1f + abs(v))
                scaleY = (1f + 0.3f * l) * (1f - abs(v) * 0.5f)
            },
            onDrawSurface = { drawRect(rest, alpha = 1f - 0.7f * tabs.lift.value.coerceIn(0f, 1f)) },
        ),
    )
}
