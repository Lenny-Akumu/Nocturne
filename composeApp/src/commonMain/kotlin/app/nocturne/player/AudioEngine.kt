package app.nocturne.player

import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track

interface EngineListener {
    fun onEnded()
    fun onError(error: Throwable)
    fun onPlayingChanged(playing: Boolean)
    fun onBufferingChanged(buffering: Boolean)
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
    fun setSkipSilence(enabled: Boolean) {}
    fun setPlaybackSpeed(speed: Float) {}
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
