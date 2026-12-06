package app.nocturne.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import app.nocturne.player.VlcAudioEngine
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.awt.Frame
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private object VideoFactory {
    val factory: MediaPlayerFactory? by lazy {
        if (VlcAudioEngine.bundledDir() == null && !VlcAudioEngine.systemVlc) null
        else {
            val base = arrayOf("--quiet", "--intf=dummy", "--no-audio", "--http-reconnect")
            // no title/subtitle overlay blended into every frame; plain args if this VLC rejects them
            runCatching { MediaPlayerFactory(*base, "--no-video-title-show", "--no-spu", "--no-osd") }.getOrNull()
                ?: runCatching { MediaPlayerFactory(*base) }.getOrNull()
        }
    }
}

private class VideoFrame(val image: Image, val epoch: Int)

// One VLC player for the whole app, reused from track to track, so there is only ever one decoder.
// libvlc is only called on its own thread; the UI thread just posts.
private object Decoder {
    private val exec = Executors.newSingleThreadExecutor { Thread(it, "video-decoder").apply { isDaemon = true } }
    private fun vlc(block: (EmbeddedMediaPlayer) -> Unit) = exec.execute { runCatching { player?.let(block) } }

    private val player: EmbeddedMediaPlayer? by lazy {
        // the audio engine finds VLC first; asking before that would leave video off for good
        (app.nocturne.AppGraph.instance.engine as? VlcAudioEngine)?.available
        val f = VideoFactory.factory ?: return@lazy null
        val p = f.mediaPlayers().newEmbeddedMediaPlayer()
        p.videoSurface().set(f.videoSurfaces().newVideoSurface(Format, Render, true))
        p
    }

    // UI thread only
    var image by mutableStateOf<Image?>(null, neverEqualPolicy())
        private set
    private var url: String? = null
    private var refs = 0
    private var epoch = 0
    private var sharp = 0

    // set on the decoder thread once the old media is stopped, so late frames of the previous track get dropped
    @Volatile private var live = 0
    // blurred backdrop alone needs ~15 fps, the artwork ~30
    @Volatile private var minGapMs = 60L
    private val pending = AtomicReference<VideoFrame?>(null)

    private object Format : BufferFormatCallbackAdapter() {
        override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat = RV32BufferFormat(sourceWidth, sourceHeight)
    }

    private object Render : RenderCallback {
        private var bytes = ByteArray(0)
        private var lastAt = 0L
        override fun lock(mediaPlayer: MediaPlayer) = Unit
        override fun unlock(mediaPlayer: MediaPlayer) = Unit
        override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<ByteBuffer>, bufferFormat: BufferFormat, displayWidth: Int, displayHeight: Int) {
            val now = System.nanoTime() / 1_000_000
            if (now - lastAt < minGapMs) return // skip before copying anything
            val buf = nativeBuffers.firstOrNull() ?: return
            val w = bufferFormat.width
            val h = bufferFormat.height
            val pitch = bufferFormat.pitches.firstOrNull() ?: (w * 4)
            val need = pitch * h
            if (w <= 0 || h <= 0 || buf.capacity() < need) return
            lastAt = now
            if (bytes.size != need) bytes = ByteArray(need)
            buf.rewind()
            buf.get(bytes, 0, need)
            val img = runCatching { Image.makeRaster(ImageInfo.makeN32(w, h, ColorAlphaType.OPAQUE), bytes, pitch) }.getOrNull() ?: return
            // keep at most one frame in flight: a slow UI thread drops frames instead of queueing them
            val prev = pending.getAndSet(VideoFrame(img, live))
            if (prev != null) prev.image.close() else SwingUtilities.invokeLater(::publish)
        }
    }

    private fun publish() {
        val f = pending.getAndSet(null) ?: return
        if (f.epoch != epoch) { f.image.close(); return }
        val old = image
        image = f.image
        val r = f.image.width.toFloat() / f.image.height
        if (VideoAspect.ratio?.let { abs(it - r) > 0.01f } != false) VideoAspect.ratio = r
        old?.close() // native pixels go now, not whenever the GC gets to them
    }

    private fun clear() {
        val old = image
        image = null
        old?.close()
    }

    fun acquire(url: String, startMs: Long, paused: Boolean, sharp: Boolean) {
        if (sharp) setSharp(1)
        if (url == this.url) { refs++; return }
        this.url = url
        refs = 1
        val e = ++epoch
        clear()
        VideoAspect.ratio = null
        val opts = listOfNotNull(
            ":no-audio", ":input-repeat=0", ":network-caching=400",
            ":http-user-agent=${app.nocturne.source.InnerTube.USER_AGENT}",
            // open where the song is instead of at 0 and seeking after the first buffer
            ":start-time=${startMs / 1000.0}".takeIf { startMs > 1000 },
            ":start-paused".takeIf { paused },
        )
        vlc { p -> p.controls().stop(); live = e; p.media().play(url, *opts.toTypedArray()) }
    }

    fun release(url: String, sharp: Boolean) {
        if (sharp) setSharp(-1)
        if (url != this.url || --refs > 0) return
        this.url = null
        val e = ++epoch
        clear()
        vlc { p -> p.controls().stop(); live = e }
    }

    private fun setSharp(d: Int) {
        sharp += d
        minGapMs = if (sharp > 0) 28L else 60L
    }

    fun warm() = exec.execute { runCatching { player } }

    fun setPlaying(playing: Boolean) = vlc { it.controls().setPause(!playing) }
    fun setRate(speed: Float) = vlc { it.controls().setRate(speed) }
    fun sync(positionMs: Long) = vlc { p ->
        val t = p.status().time()
        if (t >= 0 && abs(t - positionMs) > 700) p.controls().setTime(positionMs)
    }
}

// Loads libVLC's video side in the background, so the first video doesn't wait for the plugin scan.
fun warmVideoDecoder() = Decoder.warm()

// Minimized or hidden to tray: nothing is drawn, so don't decode either.
@Composable
private fun rememberWindowShown(): Boolean {
    val window = app.nocturne.MainWindow.window ?: return true
    fun shown() = window.isVisible && window.extendedState and Frame.ICONIFIED == 0
    var shown by remember(window) { mutableStateOf(shown()) }
    DisposableEffect(window) {
        val w = object : WindowAdapter() {
            override fun windowIconified(e: WindowEvent) { shown = shown() }
            override fun windowDeiconified(e: WindowEvent) { shown = shown() }
        }
        val c = object : ComponentAdapter() {
            override fun componentShown(e: ComponentEvent) { shown = shown() }
            override fun componentHidden(e: ComponentEvent) { shown = shown() }
        }
        window.addWindowListener(w)
        window.addComponentListener(c)
        onDispose { window.removeWindowListener(w); window.removeComponentListener(c) }
    }
    return shown
}

@Composable
private fun rememberDecoder(url: String, positionMs: Long, playing: Boolean, speed: Float, sharp: Boolean) {
    val shown = rememberWindowShown()
    val run = playing && shown
    DisposableEffect(url) {
        Decoder.acquire(url, positionMs, !run, sharp)
        onDispose { Decoder.release(url, sharp) }
    }
    LaunchedEffect(url, run) { Decoder.setPlaying(run) }
    LaunchedEffect(url, speed) { Decoder.setRate(speed) }
    LaunchedEffect(url, positionMs / 1000) { if (shown) Decoder.sync(positionMs) }
}

// Draws straight from the Skia image: no per-draw copy into a Compose bitmap.
private fun DrawScope.drawFrame(img: Image, fit: Boolean) {
    val sw = size.width / img.width
    val sh = size.height / img.height
    val scale = if (fit) min(sw, sh) else max(sw, sh)
    val w = img.width * scale
    val h = img.height * scale
    drawContext.canvas.nativeCanvas.drawImageRect(
        img,
        Rect.makeWH(img.width.toFloat(), img.height.toFloat()),
        Rect.makeXYWH((size.width - w) / 2, (size.height - h) / 2, w, h),
        SamplingMode.LINEAR, null, true,
    )
}

@Composable
actual fun VideoBackdrop(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier) {
    rememberDecoder(url, positionMs, playing, speed, sharp = false)
    // the frame is read only while drawing, so a new frame redraws without recomposing
    Canvas(modifier.blur(48.dp)) { Decoder.image?.let { drawFrame(it, fit = false) } }
}

@Composable
actual fun VideoSurface(url: String, positionMs: Long, playing: Boolean, speed: Float, modifier: Modifier, fit: Boolean) {
    rememberDecoder(url, positionMs, playing, speed, sharp = true)
    Canvas(modifier) { Decoder.image?.let { drawFrame(it, fit) } }
}
