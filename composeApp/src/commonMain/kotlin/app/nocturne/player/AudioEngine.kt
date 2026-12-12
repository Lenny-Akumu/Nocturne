package app.nocturne.player

import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track

interface EngineListener {
    fun onEnded()
    fun onError(error: Throwable)
    fun onPlayingChanged(playing: Boolean)
    fun onBufferingChanged(buffering: Boolean)
    /** Gapless: the song readied with [AudioEngine.queueNext] took over at the end of the previous one (no onEnded for that end). */
    fun onAdvanced(track: Track) {}
}

enum class AudioFx { NORMALIZE, SPATIAL, EIGHT_D, VOCAL_REMOVER, EQUALIZER }

interface AudioEngine {
    /** Effects this engine really applies; the UI hides the rest. */
    val fx: Set<AudioFx> get() = emptySet()
    /** Promo recordings: no real stream is resolved. */
    val fake: Boolean get() = false
    /** Audio already handed to the device but not heard yet, ms (positions run ahead of the speaker by this). */
    val outputLatencyMs: Long get() = 0
    /** A paused load is cheap and silent here, so a restored song can be opened before Play is pressed. */
    val preloads: Boolean get() = false
    fun clearCache(): Long = 0
    val positionMs: Long
    val durationMs: Long
    val isPlaying: Boolean

    fun setListener(listener: EngineListener)
    fun load(stream: ResolvedStream, track: Track, startPositionMs: Long, playWhenReady: Boolean)
    /** Quick start: opens the restored song paused at [startPositionMs], ready for Play. */
    fun preload(stream: ResolvedStream, track: Track, startPositionMs: Long) = load(stream, track, startPositionMs, false)
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setVolume(volume: Float)
    /**
     * Crossfade: starts [stream] on a second player while the current song keeps going underneath.
     * From then on position, duration, volume and events are the new song's. false = can't overlap now.
     */
    fun overlapTo(stream: ResolvedStream, track: Track): Boolean = false
    /** Volume of the song fading out under the new one. */
    fun setOutgoingVolume(volume: Float) {}
    /** The faded-out song stops. */
    fun endOutgoing() {}
    /**
     * Gapless: readies [stream] to start the moment the current song ends, then reports onAdvanced instead of onEnded.
     * Replaces whatever was readied before; load, stop and overlapTo drop it. false = this engine can't.
     */
    fun queueNext(stream: ResolvedStream, track: Track): Boolean = false
    /** Drops what queueNext readied; the current song ends normally again. */
    fun clearNext() {}
    fun setSkipSilence(enabled: Boolean) {}
    fun setPlaybackSpeed(speed: Float) {}
    /** Speed changes tempo only, the notes stay where they are (off: pitch follows speed, as with a record). */
    fun setKeepPitch(on: Boolean) {}
    fun setEqualizer(enabled: Boolean, gains: List<Float>) {}
    fun setEffects(normalize: Boolean, spatial: Boolean, eightD: Boolean, vocalRemover: Boolean) {}
    fun onQueueChanged(hasPrevious: Boolean, hasNext: Boolean) {}
    /** Live 5-band levels (0..1, low→high) of what is audible now; null when the engine has no PCM access. */
    fun levels(): FloatArray? = null
    /** cava-style spectrum of what's heard now, [bands] bars 0..1; null when the engine can't see the audio. */
    fun spectrum(bands: Int): FloatArray? = null
    /** Receives what's playing as 16 kHz mono, for live transcription; null stops it. */
    fun setPcmTap(tap: ((FloatArray, Int) -> Unit)?) {}
    fun release()
}

/** Buffered share of the song in 0..100; 0 while the length is unknown (negative, e.g. Media3's TIME_UNSET). */
fun bufferedPercent(bufferedMs: Long, durationMs: Long): Int {
    if (durationMs <= 0) return 0
    return (bufferedMs.coerceIn(0, durationMs).toDouble() / durationMs * 100).toInt().coerceIn(0, 100)
}
