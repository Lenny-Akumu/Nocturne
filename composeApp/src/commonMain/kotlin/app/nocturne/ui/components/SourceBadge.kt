package app.nocturne.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nocturne.model.Source

val Source.brandColor: Color
    get() = when (this) {
        Source.YOUTUBE_MUSIC -> Color(0xFFFF0033)
        Source.SPOTIFY -> Color(0xFF1ED760)
        Source.SOUNDCLOUD -> Color(0xFFFF5500)
        Source.APPLE_MUSIC -> Color(0xFFFA2D48)
        Source.DEEZER -> Color(0xFFA238FF)
        Source.LOCAL -> Color(0xFF7C5CFF)
    }

private fun svg(d: String): Path = PathParser().parsePathString(d).toPath().apply { fillType = PathFillType.EvenOdd }

private val ytmPath by lazy { svg("M12 0C5.376 0 0 5.376 0 12s5.376 12 12 12 12-5.376 12-12S18.624 0 12 0zm0 19.104c-3.924 0-7.104-3.18-7.104-7.104S8.076 4.896 12 4.896s7.104 3.18 7.104 7.104-3.18 7.104-7.104 7.104zm0-13.332c-3.432 0-6.228 2.796-6.228 6.228S8.568 18.228 12 18.228s6.228-2.796 6.228-6.228S15.432 5.772 12 5.772zM9.684 15.54V8.46L15.816 12l-6.132 3.54z") }
private val spotifyPath by lazy { svg("M12 0C5.4 0 0 5.4 0 12s5.4 12 12 12 12-5.4 12-12S18.66 0 12 0zm5.521 17.34c-.24.359-.66.48-1.021.24-2.82-1.74-6.36-2.101-10.561-1.141-.418.122-.779-.179-.899-.539-.12-.421.18-.78.54-.9 4.56-1.021 8.52-.6 11.64 1.32.42.18.479.659.301 1.02zm1.44-3.3c-.301.42-.841.6-1.262.3-3.239-1.98-8.159-2.58-11.939-1.38-.479.12-1.02-.12-1.14-.6-.12-.48.12-1.021.6-1.141C9.6 9.9 15 10.561 18.72 12.84c.361.181.54.78.241 1.2zm.12-3.36C15.24 8.4 8.82 8.16 5.16 9.301c-.6.179-1.2-.181-1.38-.721-.18-.601.18-1.2.72-1.381 4.26-1.26 11.28-1.02 15.721 1.621.539.3.719 1.02.419 1.56-.299.421-1.02.599-1.559.3z") }
private val soundcloudPath by lazy { svg("M23.999 14.165c-.052 1.796-1.612 3.169-3.4 3.169h-8.18a.68.68 0 0 1-.675-.683V7.862a.747.747 0 0 1 .452-.724s.75-.513 2.333-.513a5.364 5.364 0 0 1 2.763.755 5.433 5.433 0 0 1 2.57 3.54c.282-.08.574-.121.868-.12.884 0 1.73.358 2.347.992s.948 1.49.922 2.373ZM10.721 8.421c.247 2.98.427 5.697 0 8.672a.264.264 0 0 1-.53 0c-.395-2.946-.22-5.718 0-8.672a.264.264 0 0 1 .53 0ZM9.072 9.448c.285 2.659.37 4.986-.006 7.655a.277.277 0 0 1-.55 0c-.331-2.63-.256-5.02 0-7.655a.277.277 0 0 1 .556 0Zm-1.663-.257c.27 2.726.39 5.171 0 7.904a.266.266 0 0 1-.532 0c-.38-2.69-.257-5.21 0-7.904a.266.266 0 0 1 .532 0Zm-1.647.77a26.108 26.108 0 0 1-.008 7.147.272.272 0 0 1-.542 0 27.955 27.955 0 0 1 0-7.147.275.275 0 0 1 .55 0Zm-1.67 1.769c.421 1.865.228 3.5-.029 5.388a.257.257 0 0 1-.514 0c-.21-1.858-.398-3.549 0-5.389a.272.272 0 0 1 .543 0Zm-1.655-.273c.388 1.897.26 3.508-.01 5.412-.026.28-.514.283-.54 0-.244-1.878-.347-3.54-.01-5.412a.283.283 0 0 1 .56 0Zm-1.668.911c.4 1.268.257 2.292-.026 3.572a.257.257 0 0 1-.514 0c-.241-1.262-.354-2.312-.023-3.572a.283.283 0 0 1 .563 0Z") }
internal val discordPath by lazy { svg("M20.317 4.3698a19.7913 19.7913 0 00-4.8851-1.5152.0741.0741 0 00-.0785.0371c-.211.3753-.4447.8648-.6083 1.2495-1.8447-.2762-3.68-.2762-5.4868 0-.1636-.3933-.4058-.8742-.6177-1.2495a.077.077 0 00-.0785-.037 19.7363 19.7363 0 00-4.8852 1.515.0699.0699 0 00-.0321.0277C.5334 9.0458-.319 13.5799.0992 18.0578a.0824.0824 0 00.0312.0561c2.0528 1.5076 4.0413 2.4228 5.9929 3.0294a.0777.0777 0 00.0842-.0276c.4616-.6304.8731-1.2952 1.226-1.9942a.076.076 0 00-.0416-.1057c-.6528-.2476-1.2743-.5495-1.8722-.8923a.077.077 0 01-.0076-.1277c.1258-.0943.2517-.1923.3718-.2914a.0743.0743 0 01.0776-.0105c3.9278 1.7933 8.18 1.7933 12.0614 0a.0739.0739 0 01.0785.0095c.1202.099.246.1981.3728.2924a.077.077 0 01-.0066.1276 12.2986 12.2986 0 01-1.873.8914.0766.0766 0 00-.0407.1067c.3604.698.7719 1.3628 1.225 1.9932a.076.076 0 00.0842.0286c1.961-.6067 3.9495-1.5219 6.0023-3.0294a.077.077 0 00.0313-.0552c.5004-5.177-.8382-9.6739-3.5485-13.6604a.061.061 0 00-.0312-.0286zM8.02 15.3312c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9555-2.4189 2.157-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.9555 2.4189-2.1569 2.4189zm7.9748 0c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9554-2.4189 2.1569-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.946 2.4189-2.1568 2.4189Z") }

@Composable
fun SourceBadge(source: Source, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val d = this.size.minDimension
        when (source) {
            Source.YOUTUBE_MUSIC -> {
                drawCircle(Color.White, d * 0.47f)
                scale(d / 24f, d / 24f, pivot = Offset.Zero) { drawPath(ytmPath, source.brandColor) }
            }
            Source.SPOTIFY -> {
                drawCircle(Color.Black, d * 0.47f)
                scale(d / 24f, d / 24f, pivot = Offset.Zero) { drawPath(spotifyPath, source.brandColor) }
            }
            Source.LOCAL -> {
                drawCircle(source.brandColor, d / 2)
                drawCircle(Color.White, d * 0.14f, androidx.compose.ui.geometry.Offset(d * 0.42f, d * 0.64f))
                drawRect(Color.White, androidx.compose.ui.geometry.Offset(d * 0.52f, d * 0.24f), androidx.compose.ui.geometry.Size(d * 0.07f, d * 0.42f))
                drawRect(Color.White, androidx.compose.ui.geometry.Offset(d * 0.52f, d * 0.24f), androidx.compose.ui.geometry.Size(d * 0.2f, d * 0.08f))
            }
            Source.APPLE_MUSIC -> {
                drawCircle(source.brandColor, d / 2)
                // two beamed eighth notes
                drawCircle(Color.White, d * 0.1f, Offset(d * 0.34f, d * 0.68f))
                drawCircle(Color.White, d * 0.1f, Offset(d * 0.64f, d * 0.62f))
                drawRect(Color.White, Offset(d * 0.4f, d * 0.3f), androidx.compose.ui.geometry.Size(d * 0.06f, d * 0.4f))
                drawRect(Color.White, Offset(d * 0.7f, d * 0.24f), androidx.compose.ui.geometry.Size(d * 0.06f, d * 0.4f))
                drawPath(Path().apply {
                    moveTo(d * 0.4f, d * 0.3f); lineTo(d * 0.76f, d * 0.22f); lineTo(d * 0.76f, d * 0.32f); lineTo(d * 0.4f, d * 0.4f); close()
                }, Color.White)
            }
            Source.DEEZER -> {
                drawCircle(source.brandColor, d / 2)
                // equalizer bars
                val w = d * 0.09f
                listOf(0.18f, 0.3f, 0.42f, 0.3f, 0.22f).forEachIndexed { i, h ->
                    val x = d * 0.24f + i * w * 1.3f
                    drawRect(Color.White, Offset(x, d * 0.7f - d * h), androidx.compose.ui.geometry.Size(w, d * h))
                }
            }
            Source.SOUNDCLOUD -> {
                drawCircle(source.brandColor, d / 2)
                val k = d * 0.68f / 24f
                translate(d * 0.16f, d * 0.15f) {
                    scale(k, k, pivot = Offset.Zero) { drawPath(soundcloudPath, Color.White) }
                }
            }
        }
    }
}

/** "Preview" pill while a song plays only as the service's 30 s preview. */
@Composable
fun PreviewTag(track: app.nocturne.model.Track, modifier: Modifier = Modifier) {
    val keys by app.nocturne.source.Previews.keys.collectAsState()
    if (track.key !in keys) return
    androidx.compose.material3.Text(
        app.nocturne.i18n.t("30 s preview"),
        modifier = modifier.padding(end = 6.dp)
            .background(track.source.brandColor, androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        color = Color.White,
        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
        maxLines = 1,
    )
}
