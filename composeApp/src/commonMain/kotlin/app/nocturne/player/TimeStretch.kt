package app.nocturne.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * WSOLA time-stretch for interleaved stereo: changes tempo, keeps pitch.
 * 30 ms Hann windows at 50% overlap; each new window is searched ±10 ms around its nominal spot for the place that
 * best continues the previous one. Both channels use the same offset (picked on L+R), so the stereo image holds.
 * At speed 1 it's a straight pass-through (the very same array comes back), and switching to 1 plays out what it holds
 * so nothing is skipped.
 */
class TimeStretch(rate: Int) {
    private val win = ((rate * 0.03).roundToInt() / 2 * 2).coerceAtLeast(64)
    private val hop = win / 2
    private val search = (rate * 0.010).roundToInt().coerceAtLeast(8)
    // periodic Hann: two halves overlapping by 50% add up to exactly 1
    private val w = FloatArray(win) { (0.5 - 0.5 * cos(2 * PI * it / win)).toFloat() }

    private var buf = FloatArray(0) // input, interleaved, from frame 0 of what is still needed
    private var mono = FloatArray(0) // L+R of the same frames, for the search
    private var len = 0
    private var at = 0.0 // nominal input spot of the next window
    private var prev = 0 // where the previous window was taken from
    private var first = true
    private var active = false

    private var own = FloatArray(0)
    /** Output of the last [process]; the input array itself when bypassed. */
    var out = own
        private set

    /** Input frames held but not played yet. */
    val latencyFrames: Int get() = if (active) (len - prev - hop).coerceAtLeast(0) else 0

    fun reset() { active = false; len = 0 }

    /** Stretches [frames] of [inp] to about frames / [speed]; returns how many frames are in [out]. */
    fun process(inp: FloatArray, frames: Int, speed: Double): Int {
        if (!active) {
            if (speed == 1.0) { out = inp; return frames }
            active = true
            len = 0
            at = 0.0
            prev = -hop // as if a window ended right here, so the first one comes out untouched
            first = true
        } else if (speed == 1.0) return drain(inp, frames)
        append(inp, frames)
        val s = speed.coerceIn(0.25, 4.0)
        var o = 0
        out = own
        while (true) {
            val nominal = at.roundToInt()
            if (prev + win > len || nominal + (if (first) hop else search + hop) > len) break
            val p = if (first) nominal else best(nominal)
            ensureOut((o + hop) * 2)
            val tail = prev + hop
            var i = 0
            while (i < hop) {
                val a = (tail + i) * 2
                val b = (p + i) * 2
                val wa = w[hop + i]
                val wb = w[i]
                out[(o + i) * 2] = buf[a] * wa + buf[b] * wb
                out[(o + i) * 2 + 1] = buf[a + 1] * wa + buf[b + 1] * wb
                i++
            }
            o += hop
            prev = p
            at += hop * s
            first = false
        }
        trim()
        return o
    }

    // back to speed 1: what's held plays out as it is (it continues the last window exactly), then the new input
    private fun drain(inp: FloatArray, frames: Int): Int {
        active = false
        val from = prev + hop
        val held = (len - from).coerceAtLeast(0)
        ensureOut((held + frames) * 2)
        buf.copyInto(out, 0, from * 2, (from + held) * 2)
        inp.copyInto(out, held * 2, 0, frames * 2)
        len = 0
        return held + frames
    }

    // the offset (±search) where the new window best continues the old one: normalized cross-correlation on L+R,
    // coarse every 4th offset / sample first, then exact around the winner
    private fun best(nominal: Int): Int {
        val target = prev + hop
        val lo = maxOf(0, nominal - search)
        val hi = nominal + search
        var bestC = nominal.coerceAtLeast(lo)
        var bestScore = Double.NEGATIVE_INFINITY
        var c = lo
        while (c <= hi) {
            val sc = score(target, c, 4)
            if (sc > bestScore) { bestScore = sc; bestC = c }
            c += 4
        }
        val center = bestC
        bestScore = Double.NEGATIVE_INFINITY
        for (d in -3..3) {
            val cc = center + d
            if (cc < lo || cc > hi) continue
            val sc = score(target, cc, 1)
            if (sc > bestScore) { bestScore = sc; bestC = cc }
        }
        return bestC
    }

    private fun score(target: Int, c: Int, step: Int): Double {
        var xy = 0f
        var yy = 0f
        var n = 0
        while (n < hop) {
            val y = mono[c + n]
            xy += mono[target + n] * y
            yy += y * y
            n += step
        }
        return xy / sqrt(yy + 1e-9)
    }

    private fun append(inp: FloatArray, frames: Int) {
        val need = len + frames
        if (buf.size < need * 2) {
            val cap = need + win * 2
            buf = buf.copyOf(cap * 2)
            mono = mono.copyOf(cap)
        }
        inp.copyInto(buf, len * 2, 0, frames * 2)
        for (k in 0 until frames) mono[len + k] = inp[k * 2] + inp[k * 2 + 1]
        len = need
    }

    // drop input that no window can reach any more
    private fun trim() {
        val keep = minOf(prev + hop, floor(at).toInt() - search).coerceAtLeast(0)
        if (keep <= 0) return
        buf.copyInto(buf, 0, keep * 2, len * 2)
        mono.copyInto(mono, 0, keep, len)
        len -= keep
        prev -= keep
        at -= keep
    }

    // grows only when a bigger block than ever before comes in; keeps what's written so far
    private fun ensureOut(size: Int) {
        if (own.size < size) own = own.copyOf(maxOf(size, own.size * 2))
        out = own
    }
}
