package app.nocturne.player

import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * "Even loudness": every song gets one fixed gain (like ReplayGain) that brings it to about -14 LUFS.
 * The loudness comes from the source when it says (YouTube), from an earlier play, or is measured while playing.
 */
object EvenLoudness {
    const val TARGET_LUFS = -14f
    const val MAX_BOOST_DB = 6f
    const val MAX_CUT_DB = 15f
    /** Boost allowed when the peak isn't known (source metadata): the limiter catches the rest. */
    const val BLIND_BOOST_DB = 3f
    /** Boosts stop where the loudest peak would reach this. */
    const val CEILING_DB = -1f
    /** Measured songs settle their gain within this much audio after the first loud part; after that only cuts. */
    const val SETTLE_SEC = 20f
    /** A measured song isn't boosted before this much audio above [LOUD_LUFS] (a quiet intro says little). */
    const val BOOST_AFTER_SEC = 10f
    const val LOUD_LUFS = -30f
    /** After settling, a cut still follows when the song turns out this much louder. */
    const val LATE_CUT_DB = 2f
    /** Gain glides at most this fast, so a change never sounds like a jump. */
    const val RAMP_DB_PER_SEC = 3f

    /** Set by the player from the Even loudness switch; read on the audio thread. */
    @Volatile var enabled = false
        get() = forced ?: field
    // tests pin it so a live player elsewhere can't flip it mid-run
    @Volatile var forced: Boolean? = null
    @Volatile var memory: LoudnessMemory? = null
    /** A song's loudness was measured: (key, LUFS, peak). The player stores it. */
    @Volatile var onMeasured: ((String, Float, Float) -> Unit)? = null

    /** Gain (dB) that brings [lufs] to the target; boosts are kept under the clipping point when [peak] is known. */
    fun gainDb(lufs: Float, peak: Float? = null): Float {
        var g = TARGET_LUFS - lufs
        if (g > 0f) {
            val room = if (peak != null && peak > 0f) CEILING_DB - 20f * log10(peak) else BLIND_BOOST_DB
            g = min(g, max(0f, room))
        }
        return g.coerceIn(-MAX_CUT_DB, MAX_BOOST_DB)
    }

    /** YouTube's loudnessDb is how far over its -14 LUFS reference a song is. */
    fun lufsFromYouTube(loudnessDb: Float): Float = TARGET_LUFS + loudnessDb

    fun linear(db: Float): Float = if (db == 0f) 1f else 10f.pow(db / 20f)

    // the last few songs, so a reload of the same one (retry, seek, version swap) keeps its gain instead of starting over
    @Volatile private var recent = emptyList<TrackLevel>()

    /** The level a song should play at; engines hand it to their DSP. */
    fun levelFor(stream: ResolvedStream, track: Track): TrackLevel {
        val key = stream.levelKey ?: track.key
        // switched off: no file reads; the level is still handed out so switching on mid-song works
        val mem = memory?.takeIf { enabled }
        val fromSource = stream.loudnessDb?.let { lufsFromYouTube(it) }
        if (fromSource != null) {
            if (mem?.get(key) == null) mem?.put(key, fromSource, 0f)
            return remember(TrackLevel(key, gainDb(fromSource)))
        }
        recent.firstOrNull { it.key == key }?.let { return it }
        val known = mem?.get(key)
        val level = if (known != null) TrackLevel(key, gainDb(known.first, known.second.takeIf { it > 0f }))
        else TrackLevel(key, null, start = min(0f, mem?.typicalGainDb() ?: 0f))
        return remember(level)
    }

    private fun remember(l: TrackLevel): TrackLevel {
        recent = (listOf(l) + recent.filter { it.key != l.key }).take(6)
        return l
    }

    internal fun forget() { recent = emptyList() }
}

/**
 * One song's gain. Known up front ([known]) or measured from the first seconds that play:
 * a first guess after 3 s, refined each second until [EvenLoudness.SETTLE_SEC] past the first loud part.
 * Boosts wait for [EvenLoudness.BOOST_AFTER_SEC] of loud audio; until then it's [start] or a cut.
 */
class TrackLevel(val key: String, knownGainDb: Float?, private val start: Float = 0f) {
    val known = knownGainDb != null
    @Volatile var gainDb: Float = knownGainDb ?: start
        private set
    private var meter: LoudnessMeter? = null
    private var nextCheck = 3f
    private var reportedAt = 0f

    /** Raw input of the song (before any effect), on the audio thread. */
    fun feed(buf: FloatArray, frames: Int, rate: Int) {
        if (known) return
        val m = meter?.takeIf { it.rate == rate } ?: LoudnessMeter(rate).also { meter = it }
        m.feed(buf, frames)
        val sec = m.seconds
        if (sec < nextCheck) return
        nextCheck = sec + 1f
        val lufs = m.integrated() ?: return
        val want = EvenLoudness.gainDb(lufs, m.peak)
        val loudAt = m.firstLoudSec
        val settling = loudAt == null || sec <= loudAt + EvenLoudness.SETTLE_SEC + 1f
        if (settling) {
            val cap = when {
                m.loudSeconds >= EvenLoudness.BOOST_AFTER_SEC -> Float.MAX_VALUE
                loudAt != null -> max(0f, start)
                else -> start
            }
            gainDb = min(want, cap)
        } else if (want < gainDb - EvenLoudness.LATE_CUT_DB) gainDb = want
        // stored once 10 s of it were loud (an intro alone would be remembered as the song), then every half minute
        if (m.loudSeconds >= EvenLoudness.BOOST_AFTER_SEC && (reportedAt == 0f || sec - reportedAt >= 30f)) {
            reportedAt = sec
            EvenLoudness.onMeasured?.let { runCatching { it(key, lufs, m.peak) } }
        }
    }
}

/**
 * Integrated loudness after ITU BS.1770: K-weighting, 400 ms blocks with 75 % overlap,
 * -70 LUFS absolute gate and a relative gate 10 LU under the ungated mean. Stereo interleaved input.
 */
class LoudnessMeter(val rate: Int) {
    private val shelf = Biquad().apply { highShelf(1681.97, 4.0, 0.7072, rate) }
    private val hp = Biquad().apply { highPass(38.135, rate, 0.5003) }
    private val step = max(1, rate / 10)
    private var acc = 0.0
    private var n = 0
    private val sub = DoubleArray(4)
    private var subs = 0
    private var blocks = FloatArray(512)
    private var count = 0
    private var frames = 0L
    var peak = 0f
        private set
    val seconds: Float get() = frames.toFloat() / rate
    private var loudBlocks = 0
    /** Audio above [EvenLoudness.LOUD_LUFS] so far, s. */
    val loudSeconds: Float get() = loudBlocks / 10f
    /** Where the first block above [EvenLoudness.LOUD_LUFS] ended, s; null while it's all quiet. */
    var firstLoudSec: Float? = null
        private set

    fun feed(buf: FloatArray, frames: Int) {
        var i = 0
        for (f in 0 until frames) {
            val l = buf[i]
            val r = buf[i + 1]
            val a = max(abs(l), abs(r))
            if (a > peak) peak = a
            val kl = hp.left(shelf.left(l))
            val kr = hp.right(shelf.right(r))
            acc += (kl * kl + kr * kr).toDouble()
            if (++n >= step) {
                push(acc / n, this.frames + f + 1)
                acc = 0.0; n = 0
            }
            i += 2
        }
        this.frames += frames
    }

    private fun push(ms: Double, at: Long) {
        sub[subs and 3] = ms
        subs++
        if (subs < 4) return
        val block = (sub[0] + sub[1] + sub[2] + sub[3]) / 4
        if (block >= LOUD_GATE) {
            loudBlocks++
            if (firstLoudSec == null) firstLoudSec = at.toFloat() / rate
        }
        if (count >= MAX_BLOCKS) return
        if (count == blocks.size) blocks = blocks.copyOf(count * 2)
        blocks[count++] = block.toFloat()
    }

    /** LUFS so far; null before ~1.3 s of audio or when it was all silence. */
    fun integrated(): Float? {
        if (count < 10) return null
        val absGate = 10.0.pow((-70.0 + 0.691) / 10)
        var sum = 0.0
        var k = 0
        for (i in 0 until count) if (blocks[i] >= absGate) { sum += blocks[i]; k++ }
        if (k == 0) return null
        val gate = max(absGate, sum / k * 0.1)
        sum = 0.0; k = 0
        for (i in 0 until count) if (blocks[i] >= gate) { sum += blocks[i]; k++ }
        return (-0.691 + 10 * log10(sum / k)).toFloat()
    }

    companion object {
        private const val MAX_BLOCKS = 10 * 60 * 20 // 20 minutes
        private val LOUD_GATE = 10.0.pow((EvenLoudness.LOUD_LUFS + 0.691) / 10)
    }
}

/** Measured loudness per song (LUFS, peak), newest last, capped. [changed] runs after each put, to schedule a save. */
class LoudnessMemory(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val cap: Int = 4000,
    var changed: (() -> Unit)? = null,
) {
    @Serializable
    private class Entry(val k: String, val l: Float, val p: Float = 0f)

    private val json = Json { ignoreUnknownKeys = true }
    // read once; warm() does it off the main thread at startup
    private val stored by lazy {
        runCatching {
            json.decodeFromString(ListSerializer(Entry.serializer()), load() ?: "[]").associate { it.k to (it.l to it.p) }
        }.getOrDefault(emptyMap())
    }
    @Volatile private var map: Map<String, Pair<Float, Float>>? = null

    private fun all(): Map<String, Pair<Float, Float>> = map ?: stored

    /** Reads the file now, so the first song doesn't. */
    fun warm() { all() }

    fun get(key: String): Pair<Float, Float>? = all()[key]

    fun put(key: String, lufs: Float, peak: Float) {
        val m = LinkedHashMap(all())
        m.remove(key)
        m[key] = lufs to peak
        while (m.size > cap) m.remove(m.keys.first())
        map = m
        changed?.invoke()
    }

    /** Average gain songs got so far: a better first guess for an unknown one than none. */
    fun typicalGainDb(): Float? {
        val m = all()
        if (m.size < 5) return null
        return m.values.sumOf { EvenLoudness.gainDb(it.first, it.second.takeIf { p -> p > 0f }).toDouble() }.toFloat() / m.size
    }

    /** What [flush] writes; null when nothing changed since loading. */
    fun encode(): String? {
        val m = map ?: return null
        return json.encodeToString(ListSerializer(Entry.serializer()), m.map { (k, v) -> Entry(k, v.first, v.second) })
    }

    fun flush() {
        val text = encode() ?: return
        runCatching { save(text) }
    }
}
