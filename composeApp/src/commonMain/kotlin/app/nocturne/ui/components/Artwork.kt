package app.nocturne.ui.components

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import app.nocturne.ui.style.pixel.coverFilter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.nocturne.source.artworkFallbacks
import app.nocturne.source.upscaleArtwork
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.nocturne.model.CollectionType
import coil3.compose.SubcomposeAsyncImage

@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    fallback: ImageVector = Icons.Rounded.MusicNote,
) {
    if (app.nocturne.ui.christian.Christian.active) app.nocturne.ui.christian.Nailed(modifier) { PlainArtwork(url, Modifier.fillMaxSize(), shape, fallback) }
    else PlainArtwork(url, modifier, shape, fallback)
}

@Composable
private fun PlainArtwork(url: String?, modifier: Modifier, shape: Shape, fallback: ImageVector) {
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (isGeneratedCover(url)) GeneratedCover(url!!, Modifier.fillMaxSize())
        else if (url != null) {
            val candidates = remember(url) { listOf(upscaleArtwork(url)) + artworkFallbacks(url) }
            var attempt by remember(url) { mutableIntStateOf(0) }
            val pixel = app.nocturne.ui.style.pixel.LocalPixelArt.current
            val ctx = coil3.compose.LocalPlatformContext.current
            val src = candidates[attempt.coerceAtMost(candidates.lastIndex)]
            SubcomposeAsyncImage(
                model = if (pixel == null) src else remember(src, pixel.coverPx) {
                    // decoded tiny, then blown up without smoothing: real pixels
                    coil3.request.ImageRequest.Builder(ctx).data(src).size(pixel.coverPx, pixel.coverPx)
                        .precision(coil3.size.Precision.EXACT).memoryCacheKey("px${pixel.coverPx}:$src").build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = if (pixel == null) androidx.compose.ui.graphics.FilterQuality.Low else androidx.compose.ui.graphics.FilterQuality.None,
                colorFilter = pixel?.coverFilter(),
                modifier = Modifier.fillMaxSize(),
                onError = { if (attempt < candidates.lastIndex) attempt++ },
                error = { Placeholder(fallback) },
                loading = { Placeholder(fallback) },
            )
        } else Placeholder(fallback)
    }
}

@Composable
private fun Placeholder(icon: ImageVector) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.fillMaxSize(0.4f).padding(2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
    }
}

fun CollectionType.fallbackIcon(): ImageVector = when (this) {
    CollectionType.ARTIST -> Icons.Rounded.Person
    CollectionType.ALBUM -> Icons.Rounded.Album
    else -> Icons.Rounded.MusicNote
}

@Composable
fun CollectionType.shape(): Shape = if (this == CollectionType.ARTIST) {
    if (app.nocturne.ui.style.pixel.LocalPixelArt.current != null) app.nocturne.ui.style.pixel.PixelCircleShape else pxCircle
} else MaterialTheme.shapes.medium
