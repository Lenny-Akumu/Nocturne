package app.nocturne.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun VideoSurface(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier = Modifier, fit: Boolean = false)

/** The same video as the artwork (one decoder when both show), blurred, for the Live video background. */
@Composable
expect fun VideoBackdrop(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier = Modifier)
