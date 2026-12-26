package app.nocturne.player

import app.nocturne.data.enabled
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track
import app.nocturne.source.StreamAgent
import java.io.File
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import kotlin.math.roundToInt
import uk.co.caprica.vlcj.player.base.callback.AudioCallbackAdapter

class VlcAudioEngine : AudioEngine {
    // libVLC loads in the background (plugin scan takes seconds on Linux); calls made meanwhile queue up behind it
    private val boot = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "vlc-boot").apply { isDaemon = true } }
    private val ready = java.util.concurrent.CountDownLatch(1)

    private fun loadNative(): Boolean = runCatching {
        val bundled = bundledDir()
        val mac = macBundledLib()
        if (mac != null) {
            // vlcj looks here first and points VLC_PLUGIN_PATH at ../plugins
            System.setProperty("jna.library.path", mac.absolutePath)
            systemVlc = NativeDiscovery().discover()
        } else if (bundled != null) {
            NativeLibrary.addSearchPath("libvlc", bundled.absolutePath)
            NativeLibrary.addSearchPath("libvlccore", bundled.absolutePath)
            NativeLibrary.getInstance(File(bundled, "libvlccore.dll").absolutePath)
        } else {
            systemVlc = NativeDiscovery().discover()
        }
        true
    }.getOrDefault(false)

    // libVLC decodes (and applies rate) and hands us PCM; effects run in our own Dsp, output goes to a Java Sound line.
    @Volatile private var factory: MediaPlayerFactory? = null
    // A deck is one VLC player with its own DSP and output line. Crossfades start the next song on the second deck
    // while the first one fades out underneath.
    private inner class Deck(val p: MediaPlayer, val sink: Sink) {
        val dsp get() = sink.dsp
        /** VLC's rate and the pitch keeper's idea of it move together. */
        fun rate(s: Float) { sink.stage.speed = s; p.controls().setRate(s) }
        /** What it was given, for the error message: VLC itself says nothing useful. */
        @Volatile var what = ""
    }
    private val decks = java.util.concurrent.CopyOnWriteArrayList<Deck>()
    @Volatile private var deck: Deck? = null
    @Volatile private var old: Deck? = null
    private val player: MediaPlayer? get() = deck?.p
    private val dsp: Dsp get() = deck?.dsp ?: idle
    private val idle = newDsp()
    private val sink: Sink get() = deck?.sink ?: idleSink
    private val idleSink by lazy { Sink(idle) }
    private fun newDsp() = Dsp(RATE).apply { analyzer.latencyMs = 250 } // ≈ Java Sound line buffer
    @Volatile var dspActive = false
        private set
    private var listener: EngineListener? = null
    @Volatile private var volume = 100
    @Volatile private var time = 0L
    @Volatile private var length = 0L
    @Volatile private var playing = false
    @Volatile private var ended = false
    // every load/stop bumps [seq]; the media VLC plays belongs to [mediaSeq]. Events from a media
    // that was already stopped or replaced (VLC delivers them late) are not about what plays now.
    @Volatile private var seq = 0
    @Volatile private var mediaSeq = -1
    private val stale: Boolean get() = mediaSeq != seq

    val available: Boolean get() { ready.await(); return player != null }
    val mediaFactory: MediaPlayerFactory? get() = factory

    // without our own audio path (VLC plays to the system itself) only VLC's equalizer is left
    override val fx: Set<AudioFx> get() = if (dspActive) AudioFx.entries.toSet() else if (player != null) setOf(AudioFx.EQUALIZER) else emptySet()

    override fun levels(): FloatArray? = if (dspActive) dsp.analyzer.levels() else null
    override fun spectrum(bands: Int): FloatArray? = if (dspActive && playing) dsp.analyzer.spectrum(bands) else null

    @Volatile private var pcmTap: ((FloatArray, Int) -> Unit)? = null
    override fun setPcmTap(tap: ((FloatArray, Int) -> Unit)?) { pcmTap = tap }

    /** VLC's own output: the Windows mixer row moved (VLC reports it as a volume change we didn't make). */
    @Volatile var onExternalVolume: ((Float) -> Unit)? = null
    @Volatile private var sentVlc = -1
    @Volatile private var sentAt = 0L
    /** The user's volume, so fades can be told apart from it. */
    @Volatile var userLevel = 1f
    /** When the last song started: outputs get rebuilt then and report levels nobody set. */
    @Volatile var trackStartedAt = 0L
    val settling: Boolean get() = System.currentTimeMillis() - trackStartedAt < 4000

    private val events = object : MediaPlayerEventAdapter() {
        override fun volumeChanged(mediaPlayer: MediaPlayer, volume: Float) {
            if (mediaPlayer !== player || dspActive || volume < 0f) return
            val pct = (volume * 100).roundToInt()
            // VLC reports our own changes late; during fades (crossfade, sleep timer, alarm) those stale levels
            // used to be read as the mixer moving and got saved as the user's volume, so it kept sinking
            val fading = kotlin.math.abs(level - userLevel) > 0.01f
            if (fading || settling || overlapping || System.currentTimeMillis() - sentAt < 1500) return
            if (sentVlc >= 0 && kotlin.math.abs(pct - sentVlc) > 1 && kotlin.math.abs(volume - userLevel) > 0.015f) {
                sentVlc = pct
                onExternalVolume?.invoke(volume.coerceIn(0f, 1f))
            }
        }

        override fun playing(mediaPlayer: MediaPlayer) {
            if (mediaPlayer !== player) return
            playing = true
            mediaPlayer.submit {
                if (!dspActive) { sentVlc = volume; sentAt = System.currentTimeMillis(); mediaPlayer.audio().setVolume(volume) }
                if (speed != 1f) decks.firstOrNull { it.p === mediaPlayer }?.rate(speed) ?: mediaPlayer.controls().setRate(speed)
            }
            listener?.onPlayingChanged(true)
            listener?.onBufferingChanged(false)
        }

        override fun paused(mediaPlayer: MediaPlayer) {
            if (mediaPlayer !== player) return
            playing = false
            listener?.onPlayingChanged(false)
        }

        override fun stopped(mediaPlayer: MediaPlayer) {
            if (mediaPlayer !== player) return
            playing = false
            listener?.onPlayingChanged(false)
        }

        override fun finished(mediaPlayer: MediaPlayer) {
            // gapless: the readied song takes over (when the drain didn't hand off already)
            val handed = synchronized(handLock) {
                if (draining?.p === mediaPlayer) { draining = null; trimLater() }
                if (mediaPlayer !== player || stale) return
                handOff(deck ?: return, ended = true)
            }
            if (handed) return
            playing = false
            ended = true
            listener?.onPlayingChanged(false)
            listener?.onEnded()
        }

        override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) {
            if (mediaPlayer === player && !stale) time = newTime.coerceAtLeast(0)
        }

        override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) {
            if (mediaPlayer === player && !stale) length = newLength.coerceAtLeast(0)
            // the readied song learns its length before it plays; handOff applies it
            else readied.get()?.takeIf { it.deck.p === mediaPlayer && newLength > 0 }?.length = newLength
        }

        override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) {
            if (mediaPlayer === player && !stale) listener?.onBufferingChanged(newCache < 100f)
        }

        override fun error(mediaPlayer: MediaPlayer) {
            // the readied song can't play: no handoff, the song after this one loads the normal way
            readied.get()?.takeIf { it.deck.p === mediaPlayer }?.bad = true
            if (mediaPlayer !== player || stale) return
            playing = false
            val what = deck?.what.orEmpty()
            listener?.onError(IllegalStateException("VLC could not play this stream" + if (what.isNotEmpty()) " ($what)" else ""))
        }
    }

    init {
        boot.execute {
            try { start() } finally { ready.countDown() }
        }
    }

    private fun start() {
        if (loadNative()) {
            val f = runCatching {
                MediaPlayerFactory("--no-video", "--quiet", "--intf=dummy", "--http-reconnect", "--network-caching=1000", "--no-audio-time-stretch")
            }.getOrNull()
            val p = runCatching { f?.mediaPlayers()?.newMediaPlayer() }.getOrNull()
            if (p == null) runCatching { f?.release() }
            else {
                p.events().addMediaPlayerEventListener(events)
                val sk = Sink(idle).also { it.stage.keepPitch = keepPitch }
                // only reroute audio when a Java Sound line is really available, else keep VLC's own output
                if (sk.open()) dspActive = runCatching { p.audio().callback("S16N", RATE, 2, sk, true); true }.getOrDefault(false)
                factory = f
                val d = Deck(p, sk)
                decks += d
                deck = d
                // the second deck is ready before the first crossfade, so it never stalls the UI.
                // Quick start: built after the loads already queued, so the first song doesn't wait for it.
                if (quickAtBoot()) boot.execute { spareDeck() } else newDeck()
            }
        }
    }

    /** Receives decoded S16 stereo from libVLC, puts the pitch back if asked ([stage]), runs [dsp] and writes to a ~120 ms Java Sound buffer. */
    private inner class Sink(val dsp: Dsp) : AudioCallbackAdapter() {
        private val current: Boolean get() = deck?.sink === this
        private val format = AudioFormat(RATE.toFloat(), 16, 2, true, false)
        @Volatile private var line: SourceDataLine? = null
        private var shorts = ShortArray(0)
        private var floats = FloatArray(0)
        private var bytes = ByteArray(0)
        private var mono = FloatArray(0)
        val stage = SpeedStage(RATE)
        // a readied (gapless) deck keeps what it decodes until it takes over
        @Volatile var held = false
        private val pending = java.io.ByteArrayOutputStream()

        /** Frames written but not played yet, as ms (plus what the pitch keeper holds). */
        fun queuedMs(): Long = (line?.let { l -> runCatching { (l.bufferSize - l.available()) / 4 * 1000L / RATE }.getOrDefault(0L) } ?: 0L) +
            stage.latencyFrames * 1000L / RATE

        fun open(): Boolean = line != null || runCatching {
            val l = pickLine()
            // a quarter second: Bluetooth drivers stutter on a shorter line
            l.open(format, RATE / 4 * 4)
            line = l
        }.isSuccess

        // Linux: Java Sound talks to ALSA directly and may grab a raw card (HDMI, an idle sound card) that nobody hears.
        // Only the "default" device goes through PipeWire / PulseAudio; without it VLC keeps its own output.
        private fun pickLine(): SourceDataLine {
            if (!System.getProperty("os.name").orEmpty().startsWith("Linux", ignoreCase = true)) return AudioSystem.getSourceDataLine(format)
            val info = javax.sound.sampled.DataLine.Info(SourceDataLine::class.java, format)
            val mixer = AudioSystem.getMixerInfo().firstOrNull { m ->
                val n = m.name.lowercase()
                (n.startsWith("default") || "pipewire" in n || "pulse" in n) && runCatching { AudioSystem.getMixer(m).isLineSupported(info) }.getOrDefault(false)
            } ?: error("no default ALSA device")
            return AudioSystem.getMixer(mixer).getLine(info) as SourceDataLine
        }

        override fun play(mediaPlayer: MediaPlayer, samples: Pointer, sampleCount: Int, pts: Long) {
            val n = sampleCount * 2
            if (n <= 0) return
            if (shorts.size < n) { shorts = ShortArray(n); floats = FloatArray(n); bytes = ByteArray(n * 2) }
            samples.read(0, shorts, 0, n)
            for (i in 0 until n) floats[i] = shorts[i] / 32768f
            if (current) pcmTap?.let { tap ->
                // 48 kHz stereo -> 16 kHz mono for speech recognition
                val m = sampleCount / 3
                if (mono.size < m) mono = FloatArray(m)
                for (k in 0 until m) {
                    var acc = 0f
                    for (j in 0 until 3) { val f = (k * 3 + j) * 2; acc += floats[f] + floats[f + 1] }
                    mono[k] = acc / 6f
                }
                runCatching { tap(mono, m) }
            }
            val frames = stage.process(floats, sampleCount)
            val out = stage.out
            dsp.process(out, frames)
            val m = frames * 2
            if (bytes.size < m * 2) bytes = ByteArray(m * 2)
            for (i in 0 until m) {
                val v = (out[i] * 32767f).toInt().coerceIn(-32768, 32767)
                bytes[2 * i] = v.toByte()
                bytes[2 * i + 1] = (v shr 8).toByte()
            }
            if (held) {
                if (pending.size() < RATE * 4) pending.write(bytes, 0, m * 2)
                return
            }
            if (m == 0 || !open()) return
            val l = line ?: return
            runCatching {
                if (!l.isRunning) l.start()
                if (pending.size() > 0) { l.write(pending.toByteArray(), 0, pending.size()); pending.reset() }
                l.write(bytes, 0, m * 2)
            }.onFailure { // device lost: reopen on the next buffer
                runCatching { l.close() }
                line = null
            }
        }

        override fun pause(mediaPlayer: MediaPlayer, pts: Long) { runCatching { line?.stop() } }
        override fun resume(mediaPlayer: MediaPlayer, pts: Long) { runCatching { line?.start() } }
        override fun flush(mediaPlayer: MediaPlayer, pts: Long) = flush()
        override fun drain(mediaPlayer: MediaPlayer) {
            // the song ran out: the readied one starts as the last of this one leaves the speaker
            if (current && !held) scheduleHandOff(queuedMs())
            runCatching { line?.drain() }
        }
        override fun setVolume(volume: Float, mute: Boolean) = Unit // gain is applied by dsp

        fun flush() {
            pending.reset()
            runCatching { line?.flush() }
            dsp.reset()
            stage.reset()
        }

        fun close() { runCatching { line?.close() }; line = null }
    }

    override val preloads: Boolean get() = true
    override val positionMs: Long get() = time
    override val outputLatencyMs: Long get() = if (dspActive) sink.queuedMs() else 0L
    override val durationMs: Long get() = length
    override val isPlaying: Boolean get() = playing

    override fun setListener(listener: EngineListener) {
        this.listener = listener
    }

    private fun async(block: MediaPlayer.() -> Unit) {
        if (ready.count > 0) {
            runCatching { boot.execute { async(block) } }
            return
        }
        val p = player ?: return
        // the player's executor is gone once it's released (quitting)
        runCatching { p.submit { runCatching { p.block() } } }
    }

    override fun load(stream: ResolvedStream, track: Track, startPositionMs: Long, playWhenReady: Boolean) {
        if (ready.count > 0) {
            runCatching { boot.execute { load(stream, track, startPositionMs, playWhenReady) } }
            return
        }
        if (player == null) {
            val linux = System.getProperty("os.name").orEmpty().startsWith("Linux", ignoreCase = true)
            listener?.onError(IllegalStateException(
                if (linux) "VLC isn't installed. Install the vlc package (Arch/Omarchy: sudo pacman -S vlc, Ubuntu: sudo apt install vlc) and restart Nocturne"
                else "The audio engine failed to load — reinstall Nocturne",
            ))
            return
        }
        endOutgoing()
        clearNext()
        start(deck ?: return, stream, track, startPositionMs, playWhenReady)
    }

    // Quick start's restored song only: other paused loads keep vlcj's startPaused, which reports no "playing" first
    override fun preload(stream: ResolvedStream, track: Track, startPositionMs: Long) {
        if (ready.count > 0) {
            runCatching { boot.execute { preload(stream, track, startPositionMs) } }
            return
        }
        if (player == null) return load(stream, track, startPositionMs, false)
        endOutgoing()
        clearNext()
        start(deck ?: return, stream, track, startPositionMs, false, preload = true)
    }

    // Gapless: the next song waits, opened and paused, on a spare deck; it starts the moment this one ends.
    private inner class Readied(val deck: Deck, val track: Track) {
        @Volatile var length = 0L
        @Volatile var bad = false
    }
    private val readied = java.util.concurrent.atomic.AtomicReference<Readied?>(null)
    // the deck whose last bit of audio still plays out after a handoff
    @Volatile private var draining: Deck? = null
    private val timer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { Thread(it, "vlc-handoff").apply { isDaemon = true } }
    @Volatile private var handOffTask: java.util.concurrent.ScheduledFuture<*>? = null

    override fun queueNext(stream: ResolvedStream, track: Track): Boolean {
        if (ready.count > 0) return false
        val cur = deck ?: return false
        clearNext()
        val d = synchronized(this) {
            val d = freeDeck(cur) ?: return false
            readied.set(Readied(d, track))
            d
        }
        val rate = speed
        val gain = gainOf(level).coerceIn(0f, 2f)
        val options = arrayOf(":http-user-agent=${StreamAgent.forUrl(stream.url)}", ":meta-title=${track.title}")
        d.sink.held = true
        d.what = describe(stream)
        d.dsp.song = EvenLoudness.levelFor(stream, track)
        d.p.submit {
            runCatching {
                d.sink.stage.speed = rate
                d.sink.flush()
                d.dsp.volume = gain
                d.dsp.snapVolume()
                d.rate(rate)
                d.p.media().startPaused(stream.url, *options)
            }
        }
        return true
    }

    override fun clearNext() {
        handOffTask?.cancel(false)
        handOffTask = null
        val r = readied.getAndSet(null) ?: return
        val d = r.deck
        d.p.submit { runCatching { d.p.controls().stop() }; d.sink.flush() }
    }

    private fun scheduleHandOff(queuedMs: Long) {
        val from = deck ?: return
        if (readied.get()?.bad != false) return
        val wait = (queuedMs - HANDOFF_LEAD_MS).coerceAtLeast(0)
        handOffTask = runCatching { timer.schedule(Runnable { handOff(from) }, wait, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull()
    }

    private val handLock = Any()

    /** Swaps to the readied deck and starts it; false when nothing (playable) is readied for [from]. [ended]: [from] has played out. */
    private fun handOff(from: Deck, ended: Boolean = false): Boolean = synchronized(handLock) {
        if (deck !== from) return false
        val r = readied.getAndSet(null) ?: return false
        handOffTask = null
        val d = r.deck
        val track = r.track
        if (r.bad) {
            d.p.submit { runCatching { d.p.controls().stop() }; d.sink.flush() }
            return false
        }
        trackStartedAt = System.currentTimeMillis()
        val my = ++seq
        mediaSeq = my
        time = 0
        length = r.length.takeIf { it > 0 } ?: track.durationMs
        this.ended = false
        // still playing its last bit only when handed off ahead of the end
        draining = if (ended) null else from
        deck = d
        d.dsp.volume = gainOf(level).coerceIn(0f, 2f)
        d.sink.held = false
        d.p.submit { runCatching { d.rate(speed); d.p.controls().play() } }
        listener?.onAdvanced(track)
        return true
    }

    private fun start(d: Deck, stream: ResolvedStream, track: Track, startPositionMs: Long, playWhenReady: Boolean, preload: Boolean = false) {
        trackStartedAt = System.currentTimeMillis()
        val my = ++seq
        time = startPositionMs
        length = track.durationMs
        val rate = speed
        d.sink.stage.speed = rate
        d.sink.held = false
        d.sink.flush()
        d.dsp.song = EvenLoudness.levelFor(stream, track)
        d.what = describe(stream)
        val options = buildList {
            add(":http-user-agent=${StreamAgent.forUrl(stream.url)}")
            if (startPositionMs > 0) add(":start-time=${startPositionMs / 1000.0}")
            add(":meta-title=${track.title}")
        }
        ended = false
        d.p.submit {
            runCatching {
                mediaSeq = my
                d.rate(rate)
                when {
                    playWhenReady -> d.p.media().play(stream.url, *options.toTypedArray())
                    // vlcj's startPaused waits for the stream and then seeks to 0, losing :start-time.
                    // VLC may say "playing" before "paused" here; the controller hides that for the preload.
                    preload -> d.p.media().play(stream.url, *(options + ":start-paused").toTypedArray())
                    else -> d.p.media().startPaused(stream.url, *options.toTypedArray())
                }
            }
        }
    }

    // "opus, googlevideo.com": no full host or query, those carry the user's region and signature
    private fun describe(stream: ResolvedStream): String {
        val host = runCatching { java.net.URI(stream.url).host }.getOrNull()?.split('.')?.takeLast(2)?.joinToString(".")
        return listOfNotNull(stream.codec ?: stream.mimeType, "HLS".takeIf { stream.isHls }, host).joinToString(", ")
    }

    override fun overlapTo(stream: ResolvedStream, track: Track): Boolean {
        if (ready.count > 0) return false
        val cur = deck ?: return false
        endOutgoing()
        clearNext()
        val next = synchronized(this) {
            val next = freeDeck(cur) ?: return false
            old = cur
            deck = next
            next
        }
        setVolume(0f) // the controller brings it up from silence
        start(next, stream, track, 0, true)
        return true
    }

    @Synchronized private fun spareDeck() { if (decks.size < 2) newDeck() }

    // a deck nobody uses now; a third one only while the last song still drains, trimLater drops it again
    @Synchronized private fun freeDeck(cur: Deck): Deck? {
        val busy = readied.get()?.deck
        return decks.firstOrNull { it !== cur && it !== old && it !== draining && it !== busy } ?: newDeck()
    }

    private fun trimLater() {
        runCatching { timer.schedule(Runnable { trim() }, 1, java.util.concurrent.TimeUnit.SECONDS) }
    }

    // back to two decks once the extra one is idle
    private fun trim() {
        val drop = synchronized(this) {
            val busy = readied.get()?.deck
            val idle = decks.filter { it !== deck && it !== old && it !== draining && it !== busy }
            idle.takeLast((decks.size - 2).coerceAtLeast(0)).also { decks.removeAll(it) }
        }
        drop.forEach { d ->
            runCatching { d.p.controls().stop() }
            runCatching { d.p.release() }
            d.sink.close()
        }
    }

    @Synchronized private fun newDeck(): Deck? = runCatching {
        val f = factory ?: return null
        val sk = Sink(newDsp().also { copySettings(it) }).also { it.stage.keepPitch = keepPitch }
        // with VLC's own output (no Java Sound line) the second deck plays straight to the system too
        if (dspActive && !sk.open()) return null
        val p = f.mediaPlayers().newMediaPlayer()
        p.events().addMediaPlayerEventListener(events)
        if (dspActive) p.audio().callback("S16N", RATE, 2, sk, true)
        Deck(p, sk).also { decks += it }
    }.getOrNull()

    /** A faded-out song is still playing under the current one. */
    val overlapping: Boolean get() = old != null

    override fun setOutgoingVolume(volume: Float) {
        val d = old ?: return
        val g = gainOf(volume).coerceIn(0f, 2f)
        if (dspActive) d.dsp.volume = g
        else d.p.submit { runCatching { d.p.audio().setVolume((g * 100).toInt()) } }
    }

    override fun endOutgoing() {
        val d = old ?: return
        old = null
        d.p.submit { runCatching { d.p.controls().stop() }; d.sink.flush() }
        trimLater()
    }

    override fun play() = async { controls().play() }

    override fun pause() {
        endOutgoing()
        // paused while the last bit plays out: the next song waits for the real end
        handOffTask?.cancel(false)
        handOffTask = null
        async { controls().setPause(true) }
    }

    override fun stop() {
        endOutgoing()
        clearNext()
        seq++
        playing = false
        // the old song's spot would otherwise read as this one's (restored position, "previous" restarting)
        time = 0
        length = 0
        async { controls().stop(); sink.flush() }
    }

    override fun seekTo(positionMs: Long) {
        handOffTask?.cancel(false)
        handOffTask = null
        time = positionMs
        async { controls().setTime(positionMs) }
    }

    @Volatile private var speed = 1f
    // VLC 3 takes small rate steps without flushing or dropping audio, so the controller's ramp goes straight to it.
    // Only the latest step waits in line: a slow libvlc call never lets the ramp pile up.
    private val rateQueued = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun setPlaybackSpeed(speed: Float) {
        val s = speed.coerceIn(0.5f, 2f)
        if (s == this.speed) return
        this.speed = s
        if (ready.count == 0L && player == null) return
        if (!rateQueued.compareAndSet(false, true)) return
        async { rateQueued.set(false); val v = this@VlcAudioEngine.speed; deck?.takeIf { it.p === this }?.rate(v) ?: controls().setRate(v) }
    }

    @Volatile private var keepPitch = false

    override fun setKeepPitch(on: Boolean) {
        keepPitch = on
        decks.forEach { it.sink.stage.keepPitch = on }
        idleSink.stage.keepPitch = on
    }

    override fun setEqualizer(enabled: Boolean, gains: List<Float>) {
        // called before VLC booted (app start): wait for it, or the saved preset never applies
        if (ready.count > 0) { runCatching { boot.execute { setEqualizer(enabled, gains) } }; return }
        eqOn = enabled
        eqGains = gains
        if (dspActive) return decks.forEach { it.dsp.setEq(enabled, gains) }
        val f = factory ?: return
        async {
            if (!enabled) { audio().setEqualizer(null); return@async }
            // VLC's 10 bands follow our 6-band curve
            val eq = f.equalizer().newEqualizer()
            val freqs = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
            freqs.forEachIndexed { i, hz -> eq.setAmp(i, app.nocturne.player.Eq.gainAt(hz, gains).coerceIn(-20f, 20f)) }
            audio().setEqualizer(eq)
        }
    }

    private var eqOn = false
    private var eqGains: List<Float> = emptyList()
    private var fxNow = BooleanArray(4)

    override fun setEffects(normalize: Boolean, spatial: Boolean, eightD: Boolean, vocalRemover: Boolean) {
        fxNow = booleanArrayOf(normalize, spatial, eightD, vocalRemover)
        decks.forEach { copySettings(it.dsp) }
        copySettings(idle)
    }

    private fun copySettings(d: Dsp) {
        d.normalize = fxNow[0]
        d.spatial = fxNow[1]
        d.eightD = fxNow[2]
        d.vocalRemover = fxNow[3]
        if (eqGains.isNotEmpty()) d.setEq(eqOn, eqGains)
    }

    @Volatile private var level = 1f

    /** Sound goes out through our own Java Sound line, so the system mixer's slider is ours alone (VLC's own output sets it itself). */
    val mixerReady: Boolean get() = dspActive && player != null

    override fun setVolume(volume: Float) {
        level = volume
        refreshGain()
    }

    /** When the system mixer holds the user's volume, only the fades (level ÷ user volume) are applied here. */
    private fun gainOf(v: Float): Float {
        val user = MixerSync.userVolume
        return if (user == null) v else if (user < 0.001f) 1f else (v / user)
    }

    fun refreshGain() {
        val gain = gainOf(level)
        this.volume = (gain * 100).toInt().coerceIn(0, 200)
        dsp.volume = gain.coerceIn(0f, 2f)
        if (!dspActive) { sentVlc = volume; sentAt = System.currentTimeMillis(); async { audio().setVolume(this@VlcAudioEngine.volume) } }
    }

    companion object {
        @Volatile var systemVlc = false
        const val RATE = 48000
        // about how long a resumed deck takes to be heard
        private const val HANDOFF_LEAD_MS = 60L
        /** Tests set this; otherwise the Quick start switch decides. */
        @Volatile internal var quickOverride: Boolean? = null

        fun quick(): Boolean = quickOverride
            ?: (app.nocturne.AppGraph.ready && runCatching { app.nocturne.data.Feature.QUICK_START.enabled }.getOrDefault(false))

        // the app graph (and its settings) may not exist yet while VLC boots: read the saved switch directly
        private fun quickAtBoot(): Boolean = quickOverride
            ?: if (app.nocturne.AppGraph.ready) quick()
            else runCatching { app.nocturne.FileStore.read("settings.json") }.getOrNull()
                ?.let { !Regex("\"QUICK_START\"\\s*:\\s*false").containsMatchIn(it) }
                ?: app.nocturne.data.Feature.QUICK_START.default

        /** macOS app: vlc/lib (libvlc.dylib) and vlc/plugins copied from VLC.app. */
        fun macBundledLib(): File? = System.getProperty("compose.application.resources.dir")
            ?.let { File(it, "vlc/lib") }
            ?.takeIf { File(it, "libvlc.dylib").exists() }

        fun bundledDir(): File? = System.getProperty("compose.application.resources.dir")
            ?.let { File(it, "vlc") }
            ?.takeIf { File(it, "libvlc.dll").exists() }
    }

    override fun release() {
        boot.shutdownNow()
        timer.shutdownNow()
        decks.forEach { runCatching { it.p.release() }; it.sink.close() }
        factory?.release()
    }
}

/** Varispeed resampler (pitch follows speed, like VLC without time-stretch): reads [ratio] input frames per output frame, gliding to [target]. */
internal class VariSpeed {
    @Volatile var target = 1.0
    private var ratio = 1.0
    private var src = FloatArray(0)
    private val hist = FloatArray(6) // last 3 stereo input frames
    private var pos = 1.0
    var out = FloatArray(0)
        private set

    fun reset() { hist.fill(0f); pos = 1.0; ratio = target }

    /** Jumps straight to [r] (used when VLC's own rate takes over). */
    fun snap(r: Double) { target = r; ratio = r }

    fun process(inp: FloatArray, frames: Int): Int {
        val goal = target.coerceIn(0.25, 4.0)
        val total = frames + 3
        if (src.size < total * 2) src = FloatArray(total * 2)
        hist.copyInto(src, 0)
        inp.copyInto(src, 6, 0, frames * 2)
        val cap = ((frames / minOf(ratio, goal)) + 8).toInt() * 2
        if (out.size < cap) out = FloatArray(cap)
        var p = pos
        var o = 0
        val end = total - 2
        while (p < end && o * 2 + 1 < out.size) {
            val i = p.toInt()
            val t = (p - i).toFloat()
            for (c in 0..1) {
                val y0 = src[(i - 1) * 2 + c]; val y1 = src[i * 2 + c]; val y2 = src[(i + 1) * 2 + c]; val y3 = src[(i + 2) * 2 + c]
                // 4-point Hermite
                val c1 = 0.5f * (y2 - y0)
                val c2 = y0 - 2.5f * y1 + 2f * y2 - 0.5f * y3
                val c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2)
                out[o * 2 + c] = ((c3 * t + c2) * t + c1) * t + y1
            }
            o++
            if (ratio != goal) ratio = if (kotlin.math.abs(goal - ratio) < 1e-5) goal else ratio + (goal - ratio) * 0.0005
            p += ratio
        }
        if (ratio == 1.0 && goal == 1.0) p = kotlin.math.round(p).coerceAtLeast(1.0)
        src.copyInto(hist, 0, (total - 3) * 2, total * 2)
        pos = p - (total - 3)
        return o
    }
}

/**
 * Speed as heard. VLC plays at [speed] itself (pitch follows, like a record). With [keepPitch] the pitch is taken back
 * down by resampling at 1/speed, and WSOLA then takes the length back to what VLC gave: same frame count in and out, so
 * VLC's clock, position and duration stay right. Off or at 1x the stretch is skipped and this is just [vari].
 */
internal class SpeedStage(rate: Int) {
    @Volatile var speed = 1f
    @Volatile var keepPitch = false
    val vari = VariSpeed()
    private val stretch = TimeStretch(rate)
    var out = FloatArray(0)
        private set

    private fun wanted() = keepPitch && speed != 1f

    /** Audio held by the stretch, frames at the output rate. */
    val latencyFrames: Int get() = stretch.latencyFrames

    fun process(inp: FloatArray, frames: Int): Int {
        val s = speed
        val keep = keepPitch && s != 1f
        vari.target = if (keep) 1.0 / s else 1.0
        val n = vari.process(inp, frames)
        val m = stretch.process(vari.out, n, if (keep) s.toDouble() else 1.0)
        out = stretch.out
        return m
    }

    /** Seek or new song: nothing old is held, and the resampler starts at the right ratio. */
    fun reset() {
        vari.target = if (wanted()) 1.0 / speed else 1.0
        vari.reset()
        stretch.reset()
    }
}
