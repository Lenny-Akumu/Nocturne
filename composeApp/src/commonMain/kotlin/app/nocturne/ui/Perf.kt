package app.nocturne.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import app.nocturne.AppGraph
import app.nocturne.data.Settings
import kotlinx.coroutines.flow.first

/** Lighter effects for weak machines, and whether anything is on screen at all. */
object Perf {
    /** Set by the platform at start (few cores, little RAM, software rendering, low-RAM phone). */
    var weakDevice by mutableStateOf(false)
    /** Why it was picked, for logs. */
    var weakReason: String? = null
    /** Window minimised or hidden in the tray: nothing to draw. */
    var hidden by mutableStateOf(false)
    var focused by mutableStateOf(true)

    /** Wait until the window is on screen again (for frame loops). */
    suspend fun awaitShown() {
        if (hidden) snapshotFlow { hidden }.first { !it }
    }

    /** Frame loops the user asked for (visualizer, seek wave): stop while hidden; lite mode also stops them unfocused. */
    val livePaused: Boolean get() = hidden || (!focused && AppGraph.instance.settings.value.lite)

    suspend fun awaitLive() {
        if (livePaused) snapshotFlow { livePaused }.first { !it }
    }
}

/** null = auto (follows [Perf.weakDevice]). */
val Settings.lite: Boolean get() = lighterEffects ?: Perf.weakDevice

@Composable
fun lightEffects(): Boolean = AppGraph.instance.settings.state.collectAsState().value.lite

/** Decorative motion (flowing colours, aurora, snow): off in lite mode, paused while hidden. */
@Composable
fun ambientMotion(): Boolean = !lightEffects() && !Perf.hidden

/**
 * Blurred artwork backdrop. Lite mode skips the per-frame Gaussian blur and upscales a tiny copy
 * instead: looks about the same, costs one decode.
 */
@Composable
fun BlurredArtwork(url: String?, modifier: Modifier, radius: Dp, alpha: Float = 1f) {
    if (url == null) return
    if (!lightEffects()) {
        coil3.compose.AsyncImage(url, null, modifier.blur(radius), contentScale = ContentScale.Crop, alpha = alpha)
        return
    }
    val context = coil3.compose.LocalPlatformContext.current
    val request = remember(url, context) {
        // own cache key, or Coil hands back the sharp full-size bitmap
        coil3.request.ImageRequest.Builder(context).data(url).size(24).memoryCacheKey("$url#soft").build()
    }
    coil3.compose.AsyncImage(request, null, modifier, contentScale = ContentScale.Crop, alpha = alpha, filterQuality = FilterQuality.High)
}
