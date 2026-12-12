package app.nocturne.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import android.os.Handler
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.nocturne.AppGraph
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track
import app.nocturne.source.InnerTube
import app.nocturne.source.StreamAgent
import java.io.File

@OptIn(UnstableApi::class)
class AndroidAudioEngine(context: Context, cacheMb: Int) : AudioEngine {
    override fun clearCache(): Long {
        val before = cache.cacheSpace
        cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
        return (before - cache.cacheSpace).coerceAtLeast(0)
    }

    private val cache = SimpleCache(
        File(context.cacheDir, "audio"),
        LeastRecentlyUsedCacheEvictor(cacheMb.coerceAtLeast(64) * 1024L * 1024L),
        StandaloneDatabaseProvider(context),
    )

    private val dataSourceFactory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(
            androidx.media3.datasource.ResolvingDataSource.Factory(
                androidx.media3.datasource.DefaultDataSource.Factory(
                    context,
                    DefaultHttpDataSource.Factory()
                        .setDefaultRequestProperties(mapOf("User-Agent" to InnerTube.USER_AGENT))
                        .setAllowCrossProtocolRedirects(true)
                        .setConnectTimeoutMs(15_000)
                        .setReadTimeoutMs(20_000),
                ),
            ) { spec ->
                // YouTube links want the client that asked for them
                val ua = StreamAgent.forUrl(spec.uri.toString())
                if (ua == InnerTube.USER_AGENT) spec else spec.withAdditionalHeaders(mapOf("User-Agent" to ua))
            }
        )
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    private val ctx = context
    private val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    private val attrs = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
    // both players share one audio session, so the system equalizer covers a crossfade too
    private val audioSession = androidx.media3.common.util.Util.generateAudioSessionIdV21(context)
    private val fxOf = HashMap<ExoPlayer, FxAudioProcessor>()
    private var fxNow = BooleanArray(4)

    override val fx = AudioFx.entries.toSet()

    override fun levels(): FloatArray? = fxOf[exo]?.levels()
    override fun spectrum(bands: Int): FloatArray? = fxOf[exo]?.spectrum(bands)

    private var listener: EngineListener? = null
    private val controller get() = AppGraph.instance.player

    private fun build(): ExoPlayer {
        val proc = FxAudioProcessor().also(::copyFx)
        val p = ExoPlayer.Builder(ctx)
            .setRenderersFactory(object : DefaultRenderersFactory(ctx) {
                // gapless: the next song's loudness switches in the moment its first audio reaches our processor
                override fun buildAudioRenderers(
                    context: Context,
                    extensionRendererMode: Int,
                    mediaCodecSelector: MediaCodecSelector,
                    enableDecoderFallback: Boolean,
                    audioSink: AudioSink,
                    eventHandler: Handler,
                    eventListener: AudioRendererEventListener,
                    out: ArrayList<Renderer>,
                ) {
                    val from = out.size
                    super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
                    val i = (from until out.size).firstOrNull { out[it].javaClass == MediaCodecAudioRenderer::class.java } ?: return
                    out[i] = object : MediaCodecAudioRenderer(context, getCodecAdapterFactory(), mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink) {
                        override fun onProcessedStreamChange() {
                            super.onProcessedStreamChange()
                            proc.streamChanged()
                        }
                    }
                }

                override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                    DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain(proc))
                        .build()
            })
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            // a deeper buffer rides out another app (Spotify syncing, a game) eating the network or CPU for a while;
            // the start stays quick, only the refill target grows. The byte cap keeps a long lossless stream
            // from taking more memory than that; low-RAM phones keep the old, shorter buffer.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(if (lowRam) 15_000 else 30_000, if (lowRam) 60_000 else 120_000, 800, 2_500)
                    .setTargetBufferBytes(if (lowRam) 8 * 1024 * 1024 else 16 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build(),
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        fxOf[p] = proc
        p.setAudioSessionId(audioSession)
        p.addListener(listenerFor(p))
        return p
    }

    // only the playing-now player holds audio focus, or starting the second one would pause the first
    private fun focus(p: ExoPlayer, on: Boolean) {
        p.setAudioAttributes(attrs, on)
        p.setHandleAudioBecomingNoisy(on)
    }

    /** The song that plays now; during a crossfade [fading] still plays the previous one underneath. */
    var exo: ExoPlayer = build().also { focus(it, true) }
        private set
    private var fading: ExoPlayer? = null
    private var spare: ExoPlayer? = null

    private fun wrap(p: ExoPlayer): Player = object : ForwardingPlayer(p) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .add(Player.COMMAND_PLAY_PAUSE)
            .build()

        override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

        // ExoPlayer can report odd buffered positions (live / HLS windows, TIME_UNSET maths) and
        // BasePlayer's percentage then overflows an Int in Media3's session updates. Keep it sane.
        override fun getDuration(): Long = super.getDuration().let { if (it == C.TIME_UNSET || it >= 0) it else C.TIME_UNSET }
        override fun getContentDuration(): Long = super.getContentDuration().let { if (it == C.TIME_UNSET || it >= 0) it else C.TIME_UNSET }
        override fun getCurrentPosition(): Long = super.getCurrentPosition().coerceAtLeast(0)
        override fun getContentPosition(): Long = super.getContentPosition().coerceAtLeast(0)
        override fun getBufferedPosition(): Long = super.getBufferedPosition().coerceAtLeast(0)
        override fun getContentBufferedPosition(): Long = super.getContentBufferedPosition().coerceAtLeast(0)
        override fun getTotalBufferedDuration(): Long = super.getTotalBufferedDuration().coerceAtLeast(0)
        override fun getBufferedPercentage(): Int = bufferedPercent(bufferedPosition, duration)
        override fun hasNextMediaItem() = true
        override fun hasPreviousMediaItem() = true
        override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
            if (!AutoBrowse.play(mediaItems, startIndex)) super.setMediaItems(mediaItems, startIndex, startPositionMs)
        }
        override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
            if (!AutoBrowse.play(mediaItems, 0)) super.setMediaItems(mediaItems, resetPosition)
        }
        override fun setMediaItem(mediaItem: MediaItem) {
            if (!AutoBrowse.play(listOf(mediaItem), 0)) super.setMediaItem(mediaItem)
        }
        override fun seekToNext() = controller.next()
        override fun seekToNextMediaItem() = controller.next()
        override fun seekToPrevious() = controller.previous()
        override fun seekToPreviousMediaItem() = controller.previous()
        // a queue tap on the readied song: the controller moves on, not ExoPlayer's own playlist
        override fun seekTo(mediaItemIndex: Int, positionMs: Long) = when {
            mediaItemIndex == p.currentMediaItemIndex -> super.seekTo(mediaItemIndex, positionMs)
            mediaItemIndex > p.currentMediaItemIndex -> controller.next()
            else -> controller.previous()
        }
        override fun seekToDefaultPosition(mediaItemIndex: Int) = when {
            mediaItemIndex == p.currentMediaItemIndex -> super.seekToDefaultPosition(mediaItemIndex)
            mediaItemIndex > p.currentMediaItemIndex -> controller.next()
            else -> controller.previous()
        }

        override fun play() {
            if (p.mediaItemCount == 0 || p.playbackState == Player.STATE_IDLE) controller.resume() else super.play()
        }

        // through the controller, so a pause from the notification / headset near a song's end
        // isn't taken for a stream that ran out
        override fun pause() = controller.pause()
    }

    /** What the media session (notification, lock screen, Bluetooth, Android Auto) drives; follows a crossfade. */
    var sessionPlayer: Player = wrap(exo)
        private set
    var onSessionPlayer: ((Player) -> Unit)? = null

    // events of the player that fades out aren't about what plays now
    private fun listenerFor(p: ExoPlayer) = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (p === exo) listener?.onPlayingChanged(isPlaying)
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (p !== exo) {
                if (state == Player.STATE_ENDED && p === fading) endOutgoing()
                return
            }
            when (state) {
                Player.STATE_BUFFERING -> listener?.onBufferingChanged(true)
                Player.STATE_READY -> listener?.onBufferingChanged(false)
                Player.STATE_ENDED -> listener?.onEnded()
                else -> Unit
            }
        }

        // gapless: the readied song followed on in the same player
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (p !== exo || reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
            val t = queued?.takeIf { it.key == mediaItem?.mediaId } ?: return
            queued = null
            // normally switched already, when its audio reached the processor
            fxOf[p]?.streamChanged()
            // the finished one goes, so the playlist only ever holds what plays now
            p.currentMediaItemIndex.takeIf { it > 0 }?.let { p.removeMediaItems(0, it) }
            listener?.onAdvanced(t)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (p !== exo) return
            equalizer?.release()
            equalizer = null
            applyEqualizer()
        }

        override fun onPlayerError(error: PlaybackException) {
            if (p === exo) listener?.onError(IllegalStateException(describe(error), error)) else if (p === fading) endOutgoing()
        }
    }

    // ExoPlayer says just "Source error" for every load failure; the report needs the why
    private fun describe(e: PlaybackException): String {
        val causes = generateSequence(e.cause) { it.cause }.take(10).toList()
        val base = e.message ?: e.errorCodeName
        val why = causes.firstNotNullOfOrNull { it as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException }?.let { "HTTP ${it.responseCode}" }
            ?: causes.firstOrNull { it is java.net.UnknownHostException || it is java.net.SocketTimeoutException }?.let { it.message ?: it::class.simpleName }
            ?: when {
                causes.any { it is androidx.media3.exoplayer.source.UnrecognizedInputFormatException } -> "unrecognized format"
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "failed to connect"
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "timed out"
                e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    e.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "unrecognized format"
                e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "unsupported codec"
                else -> e.errorCodeName
            }
        return "$base ($why)"
    }

    override val positionMs: Long get() = exo.currentPosition
    override val durationMs: Long get() = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0
    override val isPlaying: Boolean get() = exo.isPlaying

    override fun setListener(listener: EngineListener) {
        this.listener = listener
    }

    override fun load(stream: ResolvedStream, track: Track, startPositionMs: Long, playWhenReady: Boolean) {
        endOutgoing()
        queued = null
        fxOf[exo]?.level = EvenLoudness.levelFor(stream, track)
        exo.setMediaItem(item(stream, track), startPositionMs)
        exo.playWhenReady = playWhenReady
        exo.prepare()
    }

    override fun overlapTo(stream: ResolvedStream, track: Track): Boolean = runCatching {
        endOutgoing()
        clearNext()
        val from = exo
        val next = spare ?: build()
        spare = null
        next.playbackParameters = params()
        next.skipSilenceEnabled = from.skipSilenceEnabled
        next.volume = 0f
        fxOf[next]?.level = EvenLoudness.levelFor(stream, track)
        focus(from, false)
        focus(next, true)
        next.setMediaItem(item(stream, track), 0)
        next.playWhenReady = true
        next.prepare()
        fading = from
        exo = next
        sessionPlayer = wrap(next)
        onSessionPlayer?.invoke(sessionPlayer)
        true
    }.getOrDefault(false)

    override fun setOutgoingVolume(volume: Float) {
        fading?.volume = volume
    }

    override fun endOutgoing() {
        val p = fading ?: return
        fading = null
        p.stop()
        p.clearMediaItems()
        spare = p
    }

    // gapless: the next song sits in the same player's playlist, ExoPlayer moves on to it without a gap
    private var queued: Track? = null

    override fun queueNext(stream: ResolvedStream, track: Track): Boolean = runCatching {
        if (exo.mediaItemCount == 0) return false
        clearNext()
        exo.addMediaItem(item(stream, track))
        fxOf[exo]?.readyNext(EvenLoudness.levelFor(stream, track))
        queued = track
        true
    }.getOrDefault(false)

    override fun clearNext() {
        queued = null
        fxOf[exo]?.readyNext(null)
        val p = exo
        val after = p.currentMediaItemIndex + 1
        if (p.mediaItemCount > after) runCatching { p.removeMediaItems(after, p.mediaItemCount) }
    }

    private fun item(stream: ResolvedStream, track: Track): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artistNames)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUrl?.let(Uri::parse))
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder()
            .setMediaId(track.key)
            .setUri(stream.url)
            .setMediaMetadata(metadata)
            .apply {
                if (stream.isHls) setMimeType(MimeTypes.APPLICATION_M3U8)
                else cacheKey(track, stream)?.let { setCustomCacheKey(it) }
            }
            .build()
    }

    // Signed URLs change on every resolve, so the cache needs a stable key, but one per file: the instrumental
    // (loaded under the original track) or another quality is different audio, and mixing their cached bytes
    // with the original's breaks decoding.
    private fun cacheKey(track: Track, stream: ResolvedStream): String? {
        val uri = Uri.parse(stream.url)
        if (uri.scheme != "http" && uri.scheme != "https") return null // local files need no cache
        val q = { name: String -> runCatching { uri.getQueryParameter(name) }.getOrNull() }
        val file = q("id")?.let { id -> "$id:${q("itag").orEmpty()}" } ?: "${stream.mimeType}:${stream.bitrate}:${uri.path}"
        return "${track.key}:$file"
    }

    override fun play() = exo.play()
    override fun pause() { endOutgoing(); exo.pause() }
    override fun stop() { endOutgoing(); clearNext(); exo.stop() }
    override fun seekTo(positionMs: Long) = exo.seekTo(positionMs)
    override fun setVolume(volume: Float) {
        exo.volume = volume
    }

    override fun setSkipSilence(enabled: Boolean) {
        exo.skipSilenceEnabled = enabled
        fading?.skipSilenceEnabled = enabled
    }

    private var equalizer: android.media.audiofx.Equalizer? = null
    private var eqEnabled = false
    private var eqGains: List<Float> = emptyList()

    private var speed = 1f
    private var keepPitch = false

    override fun setPlaybackSpeed(speed: Float) {
        this.speed = speed.coerceIn(0.5f, 2f)
        applyParams()
    }

    override fun setKeepPitch(on: Boolean) {
        if (on == keepPitch) return
        keepPitch = on
        applyParams()
    }

    // keep pitch: Sonic stretches the tempo only; otherwise pitch follows speed like a record
    private fun params() = androidx.media3.common.PlaybackParameters(speed, if (keepPitch) 1f else speed)

    // gapless songs share the player, so they pick this up too; a crossfade copies it to the next player
    private fun applyParams() {
        val p = params()
        exo.playbackParameters = p
        fading?.playbackParameters = p
    }

    override fun setEqualizer(enabled: Boolean, gains: List<Float>) {
        eqEnabled = enabled
        eqGains = gains
        applyEqualizer()
    }

    private fun applyEqualizer() {
        runCatching {
            if (!eqEnabled) {
                equalizer?.enabled = false
                return
            }
            val session = exo.audioSessionId
            if (session == C.AUDIO_SESSION_ID_UNSET) return
            val eq = equalizer ?: android.media.audiofx.Equalizer(0, session).also { equalizer = it }
            val (min, max) = eq.bandLevelRange.let { it[0] to it[1] }
            for (band in 0 until eq.numberOfBands) {
                val freqHz = eq.getCenterFreq(band.toShort()) / 1000f
                val mb = (Eq.gainAt(freqHz, eqGains) * 100).toInt().coerceIn(min.toInt(), max.toInt())
                eq.setBandLevel(band.toShort(), mb.toShort())
            }
            eq.enabled = true
        }
    }

    // effects run in our own DSP (FxAudioProcessor) so they behave the same on every device
    override fun setEffects(normalize: Boolean, spatial: Boolean, eightD: Boolean, vocalRemover: Boolean) {
        fxNow = booleanArrayOf(normalize, spatial, eightD, vocalRemover)
        fxOf.values.forEach(::copyFx)
    }

    private fun copyFx(f: FxAudioProcessor) {
        f.normalize = fxNow[0]
        f.spatial = fxNow[1]
        f.eightD = fxNow[2]
        f.vocalRemover = fxNow[3]
    }

    override fun release() {
        fxOf.keys.forEach { runCatching { it.release() } }
        cache.release()
    }
}
