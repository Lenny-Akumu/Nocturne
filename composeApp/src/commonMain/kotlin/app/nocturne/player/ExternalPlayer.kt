package app.nocturne.player

import app.nocturne.model.Track
import kotlin.math.abs

/** Plays some tracks in another app (Spotify via Connect) while Nocturne keeps the queue. */
interface ExternalPlayer {
    val name: String
    fun handles(track: Track): Boolean
    /** Starts [tracks] there (the current one first, then what follows it); throws when it can't, and it then plays here. */
    suspend fun start(tracks: List<Track>, ms: Long, play: Boolean)
    suspend fun command(op: String, ms: Long = 0, vol: Float = -1f)
    /** Where the other app is; [ExternalState.positionMs] already counts the time the answer took to arrive. */
    suspend fun poll(): ExternalState?
    /** Puts [track] right after the current one there, so it follows without a gap. False when it can't. */
    suspend fun enqueue(track: Track): Boolean = false
}

data class ExternalState(val trackId: String?, val positionMs: Long, val durationMs: Long, val playing: Boolean)

/**
 * The other app's playback between its slow reports: the position counts on here, and what the user
 * just asked for (pause, seek) holds until the other app catches up instead of flicking back.
 */
class ExternalClock(private val graceMs: Long = 3000, private val jitterMs: Long = 400) {
    var trackId: String? = null
        private set
    var playing = false
        private set
    var durationMs = 0L
        private set
    private var anchor = 0L
    private var anchorAt = 0L
    private var wantPlaying: Boolean? = null
    private var wantPlayingUntil = 0L
    private var seekUntil = 0L

    fun reset(id: String?, ms: Long, duration: Long, playing: Boolean, now: Long) {
        trackId = id
        anchor = ms.coerceAtLeast(0)
        anchorAt = now
        durationMs = duration
        this.playing = playing
        wantPlaying = null
        seekUntil = 0
    }

    fun position(now: Long): Long {
        val p = if (playing) anchor + (now - anchorAt).coerceAtLeast(0) else anchor
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }

    fun play(now: Long) = setPlaying(true, now)
    fun pause(now: Long) = setPlaying(false, now)

    private fun setPlaying(on: Boolean, now: Long) {
        anchor = position(now)
        anchorAt = now
        playing = on
        wantPlaying = on
        wantPlayingUntil = now + graceMs
    }

    fun seek(ms: Long, now: Long) {
        anchor = ms.coerceAtLeast(0)
        anchorAt = now
        seekUntil = now + graceMs
    }

    /** Takes a report from the other app; false when it was older than what the user just did. */
    fun report(st: ExternalState, now: Long): Boolean {
        if (st.trackId != trackId) {
            reset(st.trackId, st.positionMs, st.durationMs, st.playing, now)
            return true
        }
        if (st.durationMs > 0) durationMs = st.durationMs
        wantPlaying?.let { want ->
            if (now > wantPlayingUntil || st.playing == want) wantPlaying = null
            else return false // the pause / play hasn't landed there yet
        }
        if (seekUntil > 0) {
            if (now > seekUntil || abs(st.positionMs - position(now)) <= 2000) seekUntil = 0
            else return false // still the spot from before the seek
        }
        val guess = position(now)
        playing = st.playing
        val err = st.positionMs - guess
        // small differences are request jitter: ease them in, so the bar doesn't twitch
        anchor = if (!st.playing || abs(err) > jitterMs) st.positionMs else guess + err / 4
        anchorAt = now
        return true
    }
}
