package app.nocturne.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/** A country flag as a small rounded tile with a soft shine (drawn from a hi-res image, not an emoji). */
@Composable
fun Flag(code: String, modifier: Modifier = Modifier, width: Dp = 24.dp) {
    val shape = RoundedCornerShape(width / 6)
    Box(modifier.size(width, width * 0.7f).clip(shape).background(Color(0x22888888))) {
        AsyncImage(
            "https://flagcdn.com/w160/${code.lowercase()}.png", code,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.28f), 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.14f)),
            ).border(0.5.dp, Color.Black.copy(alpha = 0.18f), shape),
        )
    }
}
