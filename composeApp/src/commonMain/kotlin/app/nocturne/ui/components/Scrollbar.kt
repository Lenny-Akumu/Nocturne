package app.nocturne.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** Where the visible part sits in the whole content: start and length as fractions, null if it all fits. */
private class Span(val start: Float, val size: Float)

private interface BarSource {
    val scrollable: ScrollableState
    fun span(viewport: Float): Span?
    suspend fun jump(fraction: Float, viewport: Float)
}

private class ColumnSource(val s: ScrollState) : BarSource {
    override val scrollable get() = s
    override fun span(viewport: Float): Span? {
        if (s.maxValue <= 0 || s.maxValue == Int.MAX_VALUE) return null
        val total = viewport + s.maxValue
        return Span(s.value / total, viewport / total)
    }
    override suspend fun jump(fraction: Float, viewport: Float) { s.scrollTo((fraction * (viewport + s.maxValue)).toInt()) }
}

private class ListSource(val s: LazyListState) : BarSource {
    override val scrollable get() = s
    private fun avg(): Float? = s.layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let { v -> v.sumOf { it.size }.toFloat() / v.size + s.layoutInfo.mainAxisItemSpacing }
    private fun total(): Float? {
        val info = s.layoutInfo
        val a = avg() ?: return null
        return a * info.totalItemsCount + info.beforeContentPadding + info.afterContentPadding
    }
    override fun span(viewport: Float): Span? {
        val total = total() ?: return null
        if (total <= viewport * 1.02f) return null
        val done = s.firstVisibleItemIndex * avg()!! + s.firstVisibleItemScrollOffset
        return Span(done / total, viewport / total)
    }
    override suspend fun jump(fraction: Float, viewport: Float) {
        val a = avg() ?: return
        val px = fraction * total()!!
        val index = (px / a).toInt().coerceIn(0, (s.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        s.scrollToItem(index, (px - index * a).toInt().coerceAtLeast(0))
    }
}

private class GridSource(val s: LazyGridState) : BarSource {
    override val scrollable get() = s
    private fun columns(): Int {
        val v = s.layoutInfo.visibleItemsInfo
        val y = v.firstOrNull()?.offset?.y ?: return 1
        return v.count { it.offset.y == y }.coerceAtLeast(1)
    }
    private fun line(): Float? = s.layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let { v -> v.maxOf { it.size.height }.toFloat() + s.layoutInfo.mainAxisItemSpacing }
    private fun total(): Float? {
        val l = line() ?: return null
        val info = s.layoutInfo
        return l * ceil(info.totalItemsCount / columns().toFloat()) + info.beforeContentPadding + info.afterContentPadding
    }
    override fun span(viewport: Float): Span? {
        val total = total() ?: return null
        if (total <= viewport * 1.02f) return null
        val done = (s.firstVisibleItemIndex / columns()) * line()!! + s.firstVisibleItemScrollOffset
        return Span(done / total, viewport / total)
    }
    override suspend fun jump(fraction: Float, viewport: Float) {
        val l = line() ?: return
        val px = fraction * total()!!
        val row = (px / l).toInt()
        val index = (row * columns()).coerceIn(0, (s.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        s.scrollToItem(index, (px - row * l).toInt().coerceAtLeast(0))
    }
}

fun Modifier.scrollbar(state: ScrollState, padding: PaddingValues = PaddingValues()): Modifier = bar(state, padding) { ColumnSource(state) }
fun Modifier.scrollbar(state: LazyListState, padding: PaddingValues = PaddingValues()): Modifier = bar(state, padding) { ListSource(state) }
fun Modifier.scrollbar(state: LazyGridState, padding: PaddingValues = PaddingValues()): Modifier = bar(state, padding) { GridSource(state) }

// thin thumb on the right: shows while scrolling or under the mouse, can be dragged
private fun Modifier.bar(key: Any, padding: PaddingValues, make: () -> BarSource): Modifier = composed {
    val source = remember(key) { make() }
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val color = MaterialTheme.colorScheme.onSurface
    val scope = rememberCoroutineScope()
    var hovered by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var lingering by remember { mutableStateOf(false) }
    val scrolling = source.scrollable.isScrollInProgress
    LaunchedEffect(scrolling) {
        if (scrolling) lingering = true else { delay(900); lingering = false }
    }
    val alpha by animateFloatAsState(if (dragging || hovered || lingering) 1f else 0f, tween(if (dragging || hovered || lingering) 120 else 400))
    val width = with(density) { 4.dp.toPx() }
    val wide = with(density) { 7.dp.toPx() }
    val inset = with(density) { 3.dp.toPx() }
    val grab = with(density) { 22.dp.toPx() }
    // a mouse aims well, so it only takes the thin strip under the thumb and rows stay clickable
    val mouseGrab = with(density) { 12.dp.toPx() }
    val minLen = with(density) { 36.dp.toPx() }
    // frameless desktop window: keep the thumb below the window buttons
    val caption = if (app.nocturne.ui.WindowChrome.bar != null) with(density) { (app.nocturne.ui.WindowChrome.height + 6.dp).toPx() } else 0f
    var windowY by remember { mutableStateOf(0f) }
    val top = maxOf(with(density) { padding.calculateTopPadding().toPx() }, caption - windowY) + inset
    val bottom = with(density) { padding.calculateBottomPadding().toPx() } + inset
    val end = with(density) { padding.calculateEndPadding(dir).toPx() }.coerceAtMost(with(density) { 8.dp.toPx() })

    fun thumb(size: Size): Pair<Float, Float>? {
        val span = source.span(size.height) ?: return null
        val track = size.height - top - bottom
        if (track <= minLen) return null
        val len = (span.size * track).coerceIn(minLen, track)
        val room = (1f - span.size).coerceAtLeast(0.0001f)
        val y = top + (span.start / room).coerceIn(0f, 1f) * (track - len)
        return y to len
    }

    this
        .onGloballyPositioned { windowY = it.positionInWindow().y }
        .pointerInput(source) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull() ?: continue
                    if (c.type != PointerType.Mouse) continue
                    hovered = e.type != PointerEventType.Exit
                }
            }
        }
        .pointerInput(source) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val box = Size(size.width.toFloat(), size.height.toFloat())
                val (y, len) = thumb(box) ?: return@awaitEachGesture
                val shown = alpha > 0.5f || down.type == PointerType.Mouse
                val x = box.width - end - inset
                val reach = if (down.type == PointerType.Mouse) mouseGrab else grab
                if (!shown || down.position.x < x - reach || down.position.y < y - grab / 2 || down.position.y > y + len + grab / 2) return@awaitEachGesture
                down.consume()
                dragging = true
                val offset = (down.position.y - y).coerceIn(0f, len)
                val track = box.height - top - bottom
                val span0 = source.span(box.height)
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    ch.consume()
                    val span = span0 ?: break
                    val pos = ((ch.position.y - offset - top) / (track - len).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val frac = pos * (1f - span.size)
                    scope.launch { source.jump(frac, box.height) }
                }
                dragging = false
            }
        }
        .drawWithContent {
            drawContent()
            if (alpha <= 0f) return@drawWithContent
            val (y, len) = thumb(size) ?: return@drawWithContent
            val w = if (dragging || hovered) wide else width
            drawRoundRect(
                color = color.copy(alpha = (if (dragging) 0.55f else 0.35f) * alpha),
                topLeft = Offset(size.width - end - inset - w, y),
                size = Size(w, len),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
}

/** verticalScroll with the scrollbar. */
@Composable
fun Modifier.scrollWithBar(state: ScrollState = rememberScrollState()): Modifier = scrollbar(state).verticalScroll(state)

/** LazyColumn with the scrollbar, same parameters. */
@Composable
fun BarLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    content: LazyListScope.() -> Unit,
) = LazyColumn(modifier.scrollbar(state, contentPadding), state, contentPadding, reverseLayout, verticalArrangement, horizontalAlignment, flingBehavior, userScrollEnabled, content = content)

/** LazyVerticalGrid with the scrollbar, same parameters. */
@Composable
fun BarLazyVerticalGrid(
    columns: GridCells,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    content: LazyGridScope.() -> Unit,
) = LazyVerticalGrid(columns, modifier.scrollbar(state, contentPadding), state, contentPadding, reverseLayout, verticalArrangement, horizontalArrangement, flingBehavior, userScrollEnabled, content = content)
