package app.nocturne.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import app.nocturne.AppGraph
import kotlin.math.abs

/**
 * Playback position that moves every frame instead of jumping when the player reports in.
 * Read the returned state in draw lambdas where possible, so only drawing reruns.
 */
@Composable
fun rememberGlide(positionMs: Long, durationMs: Long): State<Long> {
    val graph = AppGraph.instance
    val st by graph.player.state.collectAsState()
    val speed = graph.settings.state.collectAsState().value.playbackSpeed.coerceIn(0.25f, 4f)
    val running = st.isPlaying && !st.isBuffering && durationMs > 0
    val shown = remember { mutableLongStateOf(positionMs) }
    val target by rememberUpdatedState(positionMs)
    val dur by rememberUpdatedState(durationMs)
    LaunchedEffect(running, speed) {
        if (!running) { shown.longValue = target; return@LaunchedEffect }
        var anchor = target
        var anchorAt = withFrameMillis { it }
        var last = anchorAt
        while (true) {
            withFrameMillis { now ->
                if (target != anchor) { anchor = target; anchorAt = now }
                val est = anchor + ((now - anchorAt) * speed).toLong()
                val prev = shown.longValue
                var next = prev + ((now - last) * speed).toLong()
                last = now
                val err = est - next
                // a seek or a new song snaps; small drift is eased out without ever stepping back
                next = if (abs(err) > 1500) est else maxOf(prev, next + err / 8)
                shown.longValue = next.coerceIn(0, dur.coerceAtLeast(0))
            }
        }
    }
    if (!running) LaunchedEffect(positionMs) { shown.longValue = positionMs }
    return shown
}

@Composable
fun glide(positionMs: Long, durationMs: Long): Long = rememberGlide(positionMs, durationMs).value

@Composable
fun rememberGlideFraction(positionMs: Long, durationMs: Long): () -> Float {
    val g = rememberGlide(positionMs, durationMs)
    val d by rememberUpdatedState(durationMs)
    return { if (d > 0) (g.value.toFloat() / d).coerceIn(0f, 1f) else 0f }
}
