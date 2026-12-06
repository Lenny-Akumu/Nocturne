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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.source.InnerTube
import androidx.media3.ui.AspectRatioFrameLayout
import kotlin.math.abs

// One ExoPlayer for the whole app, shared by the artwork and the Live backdrop and reused from track to track:
// no build/release per song (release blocks the main thread) and never two decoders at once.
private object SharedVideo {
    private var player: ExoPlayer? = null
    private var url: String? = null
    private var refs = 0
    private var parked = false
    var cover by mutableStateOf<TextureView?>(null)

    @OptIn(UnstableApi::class)
    fun player(context: android.content.Context): ExoPlayer = player ?: run {
        val http = DefaultHttpDataSource.Factory().setUserAgent(InnerTube.USER_AGENT).setAllowCrossProtocolRedirects(true)
        // first frame after 0.5 s of data instead of 2.5 s, and ~15 s held in memory instead of 50 s
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(5_000, 15_000, 500, 1_000).build()
        ExoPlayer.Builder(context.applicationContext).setMediaSourceFactory(DefaultMediaSourceFactory(http)).setLoadControl(load).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
            volume = 0f
            // muxed fallback streams carry audio too; don't decode it
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        }.also { player = it }
    }

    fun acquire(p: ExoPlayer, url: String, startMs: Long) {
        if (url == this.url) { refs++; return }
        this.url = url
        refs = 1
        // start where the song is, not at 0 and then seek
        p.setMediaItem(MediaItem.fromUri(url), startMs)
        if (!parked) p.prepare()
    }

    fun release(url: String) {
        if (url != this.url || --refs > 0) return
        this.url = null
        // frees the codec and buffers, keeps the player for the next track
        player?.run { stop(); clearMediaItems() }
    }

    // app in the background: drop the decoder, pick up again on return
    fun park(bg: Boolean) {
        val p = player ?: return
        if (bg == parked) return
        parked = bg
        if (bg) p.stop() else if (url != null) p.prepare()
    }
}

@Composable
private fun rememberStarted(): Boolean {
    val owner = LocalLifecycleOwner.current
    fun now() = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    var started by remember(owner) { mutableStateOf(now()) }
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, _ -> started = now() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    return started
}

@Composable
private fun rememberShared(url: String, positionMs: Long, playing: Boolean, speed: Float): Pair<ExoPlayer, Boolean> {
    val context = LocalContext.current
    val player = remember { SharedVideo.player(context) }
    DisposableEffect(url) {
        SharedVideo.acquire(player, url, positionMs)
        onDispose { SharedVideo.release(url) }
    }
    val started = rememberStarted()
    LaunchedEffect(started) { SharedVideo.park(!started) }
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    LaunchedEffect(player, speed) { player.playbackParameters = PlaybackParameters(speed) }
    LaunchedEffect(player, positionMs / 1000) {
        if (abs(player.currentPosition - positionMs) > 700) player.seekTo(positionMs)
    }
    return player to started
}

// TextureView (not PlayerView's SurfaceView): it follows Compose clipping, alpha and slide animations,
// so the video never punches through sheets or lingers while the player collapses.
@OptIn(UnstableApi::class)
@Composable
private fun VideoTexture(player: ExoPlayer, modifier: Modifier, fit: Boolean, cover: Boolean) {
    key(player) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                val texture = TextureView(ctx)
                val aspect = AspectRatioFrameLayout(ctx).apply {
                    addView(texture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                player.videoSize.takeIf { it.height > 0 }?.let { aspect.setAspectRatio(it.width * it.pixelWidthHeightRatio / it.height); app.nocturne.ui.player.VideoAspect.ratio = it.width * it.pixelWidthHeightRatio / it.height }
                val sizes = object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.height > 0) {
                            val r = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                            aspect.setAspectRatio(r)
                            app.nocturne.ui.player.VideoAspect.ratio = r
                        }
                    }
                }
                player.addListener(sizes)
                player.setVideoTextureView(texture)
                if (cover) SharedVideo.cover = texture
                FrameLayout(ctx).apply {
                    tag = sizes // removed in onRelease: the player outlives this view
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
                if (cover && SharedVideo.cover === t) SharedVideo.cover = null
                if (t != null) player.clearVideoTextureView(t)
                (it.tag as? Player.Listener)?.let(player::removeListener)
            },
        )
    }
}

@Composable
actual fun VideoSurface(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier, fit: Boolean) {
    val (player, _) = rememberShared(url, positionMs, playing, speed)
    VideoTexture(player, modifier, fit, cover = true)
}

@Composable
actual fun VideoBackdrop(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier) {
    val (player, started) = rememberShared(url, positionMs, playing, speed)
    val cover = SharedVideo.cover
    if (cover == null) {
        // nothing on the artwork: this view gets the frames itself
        VideoTexture(player, modifier.blur(48.dp), fit = false, cover = false)
        return
    }
    // the artwork already shows it: copy small frames off its texture, they get blurred anyway
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(cover, playing, started) {
        while (started) { // nothing to copy while in the background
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
