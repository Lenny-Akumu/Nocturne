package app.nocturne.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TimeStretchTest {
    private val rate = 48000

    private fun sine(freq: Double, seconds: Double, amp: Double = 0.5): FloatArray {
        val n = (rate * seconds).toInt()
        return FloatArray(n * 2) { i -> (sin(2 * PI * freq * (i / 2) / rate) * amp).toFloat() }
    }

    /** Runs [inp] through in VLC-sized blocks; returns the joined output. */
    private fun stretch(inp: FloatArray, speed: Double, block: Int = 1024): FloatArray {
        val ts = TimeStretch(rate)
        val tmp = FloatArray(block * 2)
        val res = ArrayList<Float>()
        var off = 0
        while (off < inp.size) {
            val len = minOf(block * 2, inp.size - off)
            inp.copyInto(tmp, 0, off, off + len)
            val n = ts.process(tmp, len / 2, speed)
            for (i in 0 until n * 2) res += ts.out[i]
            off += len
        }
        return res.toFloatArray()
    }

    /** Frequency from rising zero crossings of the left channel, skipping the start. */
    private fun freqOf(buf: FloatArray): Double {
        val frames = buf.size / 2
        val from = rate / 10
        var first = -1
        var last = -1
        var count = 0
        for (f in from + 1 until frames) {
            if (buf[(f - 1) * 2] < 0f && buf[f * 2] >= 0f) {
                if (first < 0) first = f else count++
                last = f
            }
        }
        return count * rate.toDouble() / (last - first)
    }

    private fun maxJump(buf: FloatArray): Float {
        var m = 0f
        for (i in 2 until buf.size) m = maxOf(m, abs(buf[i] - buf[i - 2]))
        return m
    }

    @Test
    fun keepsPitchAndChangesLength() {
        val inp = sine(440.0, 4.0)
        for (speed in listOf(0.75, 1.5)) {
            val out = stretch(inp, speed)
            val f = freqOf(out)
            assertTrue(abs(f - 440.0) < 440.0 * 0.01, "speed $speed: $f Hz")
            val want = inp.size / 2 / speed
            val got = out.size / 2
            // only what the stretch still holds (a few tens of ms) is missing
            assertTrue(abs(got - want) < rate * 0.06, "speed $speed: $got frames, want ~$want")
        }
    }

    @Test
    fun noClicksOnASine() {
        val inp = sine(440.0, 3.0)
        val clean = maxJump(inp) // ≈ 0.5 · 2π · 440 / 48000
        for (speed in listOf(0.5, 0.75, 0.9, 1.25, 1.5, 2.0)) {
            val out = stretch(inp, speed, block = 997)
            val j = maxJump(out)
            assertTrue(j < clean * 1.3f, "speed $speed: jump $j vs $clean")
        }
    }

    @Test
    fun stereoMovesInLockstep() {
        // right = left · 0.5: any per-channel offset would break the ratio
        val n = rate * 2
        val inp = FloatArray(n * 2)
        val rnd = Random(1)
        var v = 0f
        for (f in 0 until n) { v = v * 0.95f + (rnd.nextFloat() - 0.5f) * 0.2f; inp[f * 2] = v; inp[f * 2 + 1] = v * 0.5f }
        val out = stretch(inp, 1.3)
        for (f in 0 until out.size / 2) assertTrue(abs(out[f * 2] * 0.5f - out[f * 2 + 1]) < 1e-5f, "frame $f")
    }

    @Test
    fun speedOneIsBypassed() {
        val ts = TimeStretch(rate)
        val inp = sine(440.0, 0.1)
        val n = ts.process(inp, inp.size / 2, 1.0)
        assertSame(inp, ts.out)
        assertTrue(n == inp.size / 2)
    }

    @Test
    fun backToOnePlaysOutWithoutSkipping() {
        val inp = sine(440.0, 2.0)
        val ts = TimeStretch(rate)
        val block = 1024
        val tmp = FloatArray(block * 2)
        val res = ArrayList<Float>()
        var off = 0
        var k = 0
        while (off < inp.size) {
            val len = minOf(block * 2, inp.size - off)
            inp.copyInto(tmp, 0, off, off + len)
            val n = ts.process(tmp, len / 2, if (k++ < 40) 1.4 else 1.0)
            for (i in 0 until n * 2) res += ts.out[i]
            off += len
        }
        val out = res.toFloatArray()
        assertTrue(maxJump(out) < maxJump(inp) * 1.3f, "jump ${maxJump(out)}")
        assertTrue(ts.latencyFrames == 0)
    }

    @Test
    fun offIsBitExact() {
        // Keep pitch off (at any speed) or at 1x: exactly what the plain resampler gives, as before
        val rnd = Random(7)
        val inp = FloatArray(rate * 2) { rnd.nextFloat() * 2 - 1 }
        for ((speed, keep) in listOf(1.5f to false, 0.8f to false, 1f to true)) {
            val stage = SpeedStage(rate).apply { this.speed = speed; keepPitch = keep; reset() }
            val ref = VariSpeed()
            val tmp = FloatArray(2048)
            var off = 0
            while (off < inp.size) {
                val len = minOf(tmp.size, inp.size - off)
                inp.copyInto(tmp, 0, off, off + len)
                val a = stage.process(tmp, len / 2)
                val b = ref.process(tmp, len / 2)
                assertContentEquals(ref.out.copyOf(b * 2), stage.out.copyOf(a * 2))
                off += len
            }
        }
        // and the plain resampler at 1x hands the samples on untouched (two frames late)
        val ref = VariSpeed()
        val n = ref.process(inp, inp.size / 2)
        for (i in 4 until n * 2) assertTrue(ref.out[i] == inp[i - 4])
    }

    @Test
    fun keepPitchStageHoldsLengthAndPitch() {
        // what VLC sends at 1.5x without time-stretch: the 440 Hz tone pitched up to 660 Hz
        val vlc = sine(660.0, 3.0)
        val stage = SpeedStage(rate).apply { speed = 1.5f; keepPitch = true; reset() }
        val tmp = FloatArray(2048)
        val res = ArrayList<Float>()
        var off = 0
        while (off < vlc.size) {
            val len = minOf(tmp.size, vlc.size - off)
            vlc.copyInto(tmp, 0, off, off + len)
            val n = stage.process(tmp, len / 2)
            for (i in 0 until n * 2) res += stage.out[i]
            off += len
        }
        val out = res.toFloatArray()
        assertTrue(abs(freqOf(out) - 440.0) < 5.0, "${freqOf(out)} Hz")
        // same number of frames out as in, so VLC's clock (position, duration) stays right
        assertTrue(abs(out.size - vlc.size) / 2 < rate * 0.06, "${out.size / 2} vs ${vlc.size / 2}")
    }

    @Test
    fun fastEnough() {
        val inp = sine(440.0, 60.0)
        // a bit of noise so the search can't shortcut
        val rnd = Random(3)
        for (i in inp.indices) inp[i] += (rnd.nextFloat() - 0.5f) * 0.05f
        for (speed in listOf(0.75, 1.5)) {
            val ts = TimeStretch(rate)
            val block = 1024
            val tmp = FloatArray(block * 2)
            ts.process(tmp, block, speed) // warm up the buffers
            ts.reset()
            val t0 = System.nanoTime()
            var off = 0
            var frames = 0L
            while (off < inp.size) {
                val len = minOf(block * 2, inp.size - off)
                inp.copyInto(tmp, 0, off, off + len)
                frames += ts.process(tmp, len / 2, speed)
                off += len
            }
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue(frames > 0)
            assertTrue(ms < 6000, "60 s at $speed took $ms ms")
        }
    }
}
