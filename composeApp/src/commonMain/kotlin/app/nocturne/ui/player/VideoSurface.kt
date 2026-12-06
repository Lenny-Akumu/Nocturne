package app.nocturne.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Width / height of the video now playing, once its first frame is known. */
object VideoAspect {
    var ratio by mutableStateOf<Float?>(null)
}

@Composable
expect fun VideoSurface(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier = Modifier, fit: Boolean = false)

/** The same video as the artwork (one decoder when both show), blurred, for the Live video background. */
@Composable
expect fun VideoBackdrop(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier = Modifier)
