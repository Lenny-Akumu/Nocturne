package app.nocturne.ui.player

import android.view.Gravity
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.max
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.source.InnerTube
import androidx.media3.ui.AspectRatioFrameLayout
import kotlin.math.abs

// One ExoPlayer per url, shared by the artwork and the Live video backdrop.
private class SharedVideo(val player: ExoPlayer) {
    var refs = 0
    var cover by mutableStateOf<TextureView?>(null)
}

private val shared = HashMap<String, SharedVideo>()

@OptIn(UnstableApi::class)
private fun acquire(context: android.content.Context, url: String): SharedVideo = shared.getOrPut(url) {
    val http = DefaultHttpDataSource.Factory().setUserAgent(InnerTube.USER_AGENT).setAllowCrossProtocolRedirects(true)
    SharedVideo(ExoPlayer.Builder(context.applicationContext).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build().apply {
        repeatMode = Player.REPEAT_MODE_OFF
        volume = 0f
        setMediaItem(MediaItem.fromUri(url))
        prepare()
    })
}.also { it.refs++ }

private fun release(url: String) {
    val v = shared[url] ?: return
    if (--v.refs <= 0) {
        shared.remove(url)
        v.player.clearVideoSurface()
        v.player.release()
    }
}

@Composable
private fun rememberShared(url: String, positionMs: Long, playing: Boolean, speed: Float): SharedVideo {
    val context = LocalContext.current
    val v = remember(url) { acquire(context, url) }
    DisposableEffect(v) { onDispose { release(url) } }
    val player = v.player
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    LaunchedEffect(player, speed) { player.playbackParameters = PlaybackParameters(speed) }
    LaunchedEffect(player, positionMs / 1000) {
        if (abs(player.currentPosition - positionMs) > 700) player.seekTo(positionMs)
    }
    return v
}

// TextureView (not PlayerView's SurfaceView): it follows Compose clipping, alpha and slide animations,
// so the video never punches through sheets or lingers while the player collapses.
@OptIn(UnstableApi::class)
@Composable
private fun VideoTexture(v: SharedVideo, modifier: Modifier, fit: Boolean, cover: Boolean) {
    val player = v.player
    key(player) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                val texture = TextureView(ctx)
                val aspect = AspectRatioFrameLayout(ctx).apply {
                    addView(texture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                player.videoSize.takeIf { it.height > 0 }?.let { aspect.setAspectRatio(it.width * it.pixelWidthHeightRatio / it.height) }
                player.addListener(object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.height > 0) aspect.setAspectRatio(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
                    }
                })
                player.setVideoTextureView(texture)
                if (cover) v.cover = texture
                FrameLayout(ctx).apply {
                    clipChildren = true
                    addView(aspect, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                }
            },
            update = {
                (it.getChildAt(0) as? AspectRatioFrameLayout)?.resizeMode =
                    if (fit) AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            },
            onRelease = {
                val t = ((it.getChildAt(0) as? ViewGroup)?.getChildAt(0) as? TextureView)
                if (cover && v.cover === t) v.cover = null
                if (t != null) player.clearVideoTextureView(t)
            },
        )
    }
}

@Composable
actual fun VideoSurface(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier, fit: Boolean) {
    val v = rememberShared(url, positionMs, playing, speed)
    VideoTexture(v, modifier, fit, cover = true)
}

@Composable
actual fun VideoBackdrop(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier) {
    val v = rememberShared(url, positionMs, playing, speed)
    val cover = v.cover
    if (cover == null) {
        // nothing on the artwork: this view gets the frames itself
        VideoTexture(v, modifier.blur(48.dp), fit = false, cover = false)
        return
    }
    // the artwork already shows it: copy small frames off its texture, they get blurred anyway
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(cover, playing) {
        while (true) {
            if (cover.isAvailable) runCatching { cover.getBitmap(96, 54) }.getOrNull()?.let { frame = it.asImageBitmap() }
            if (!playing && frame != null) break
            delay(80)
        }
    }
    Canvas(modifier.blur(48.dp)) {
        val img = frame ?: return@Canvas
        val scale = max(size.width / img.width, size.height / img.height)
        val w = (img.width * scale).toInt()
        val h = (img.height * scale).toInt()
        drawImage(img, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = IntSize(w, h), filterQuality = FilterQuality.Low)
    }
}
