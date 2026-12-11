package app.nocturne.player

import app.nocturne.model.ResolvedStream
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoudnessTest {
    private val rate = 48000

    private fun sine(amp: Double, seconds: Double, freq: Double = 1000.0): FloatArray {
        val n = (rate * seconds).toInt()
        return FloatArray(n * 2) { i -> (sin(2 * PI * freq * (i / 2) / rate) * amp).toFloat() }
    }

    private fun run(dsp: Dsp, buf: FloatArray): FloatArray {
        val out = buf.copyOf()
        val chunk = 1024 * 2
        var off = 0
        val tmp = FloatArray(chunk)
        while (off < out.size) {
            val len = minOf(chunk, out.size - off)
            out.copyInto(tmp, 0, off, off + len)
            dsp.process(tmp, len / 2)
            tmp.copyInto(out, off, 0, len)
            off += len
        }
        return out
    }

    private fun rmsDb(buf: FloatArray, from: Int, to: Int): Double {
        var s = 0.0
        for (i in from until to) s += buf[i] * buf[i]
        return 20 * log10(sqrt(s / (to - from)) + 1e-12)
    }

    private fun track(id: String) = Track(id = id, source = Source.LOCAL, title = id)

    @AfterTest
    fun cleanUp() {
        EvenLoudness.enabled = false
        EvenLoudness.memory = null
        EvenLoudness.onMeasured = null
        EvenLoudness.forget()
    }

    @Test
    fun gainMath() {
        assertEquals(-6f, EvenLoudness.gainDb(-8f), 0.001f)
        // quiet song: boost limited to +6 dB
        assertEquals(6f, EvenLoudness.gainDb(-30f, peak = 0.1f), 0.001f)
        // boost stops where the peak reaches -1 dBFS
        assertEquals(-1f - 20f * log10(0.5f), EvenLoudness.gainDb(-22f, peak = 0.5f), 0.01f)
        assertEquals(0f, EvenLoudness.gainDb(-18f, peak = 1f), 0.001f)
        // no peak known: small boost only
        assertEquals(EvenLoudness.BLIND_BOOST_DB, EvenLoudness.gainDb(-20f), 0.001f)
        // very loud: cut capped
        assertEquals(-EvenLoudness.MAX_CUT_DB, EvenLoudness.gainDb(5f), 0.001f)
        assertEquals(-14f + 4.5f, EvenLoudness.lufsFromYouTube(4.5f), 0.001f)
        assertEquals(1f, EvenLoudness.linear(0f))
        assertEquals(0.5f, EvenLoudness.linear(-6.0206f), 0.001f)
    }

    @Test
    fun meterReadsSineLoudness() {
        // 1 kHz on both channels: LUFS ≈ 20·log10(amp) (K-weighting adds about what -0.691 takes away)
        for (amp in listOf(0.5, 0.1, 0.02)) {
            val m = LoudnessMeter(rate)
            m.feed(sine(amp, 5.0), rate * 5)
            val want = 20 * log10(amp)
            val got = m.integrated()!!
            assertTrue(abs(got - want) < 0.5, "amp $amp: $got vs $want")
            assertEquals(amp.toFloat(), m.peak, 0.001f)
        }
    }

    @Test
    fun meterGatesSilenceAndNeedsAudio() {
        val m = LoudnessMeter(rate)
        m.feed(FloatArray(rate * 2), rate / 2)
        assertNull(m.integrated()) // too short
        m.feed(FloatArray(rate * 2 * 3), rate * 3)
        assertNull(m.integrated()) // only silence
        // quiet passages don't drag the result down: half silence, half -20 LUFS
        m.feed(sine(0.1, 4.0), rate * 4)
        assertTrue(abs(m.integrated()!! + 20f) < 0.6f, "${m.integrated()}")
    }

    @Test
    fun knownLevelAppliesFromFirstSample() {
        EvenLoudness.enabled = true
        val dsp = Dsp(rate).apply { song = TrackLevel("a", -6f) }
        val out = run(dsp, sine(0.2, 0.5))
        val inDb = 20 * log10(0.2 / sqrt(2.0))
        assertEquals(inDb - 6, rmsDb(out, 0, 4800), 0.3)
    }

    @Test
    fun offLeavesAudioUntouched() {
        EvenLoudness.enabled = false
        val input = sine(0.2, 1.0)
        val plain = run(Dsp(rate), input)
        val withLevel = run(Dsp(rate).apply { song = TrackLevel("a", -6f) }, input)
        assertTrue(plain.contentEquals(withLevel))
    }

    @Test
    fun measuredSongSettlesSmoothly() {
        EvenLoudness.enabled = true
        var stored: Triple<String, Float, Float>? = null
        EvenLoudness.onMeasured = { k, l, p -> stored = Triple(k, l, p) }
        // a loud song, about -6 LUFS: should end up ~8 dB down
        val level = TrackLevel("loud", null)
        val dsp = Dsp(rate).apply { song = level }
        val input = sine(0.5, 15.0)
        val out = run(dsp, input)
        assertEquals(-8f, level.gainDb, 0.6f)
        val inDb = 20 * log10(0.5 / sqrt(2.0))
        assertEquals(inDb - 8, rmsDb(out, out.size - rate, out.size), 0.7)
        // no step between 10 ms windows bigger than a fraction of a dB
        val win = rate / 100 * 2
        var prev = rmsDb(out, 0, win)
        var off = win
        while (off + win <= out.size) {
            val d = rmsDb(out, off, off + win)
            assertTrue(abs(d - prev) < 0.2, "jump at ${off / 2 / rate.toDouble()} s: $prev -> $d")
            prev = d
            off += win
        }
        assertEquals("loud", stored?.first)
        assertEquals(-6f, stored!!.second, 0.6f)
    }

    // feeds [parts] (amp, seconds) through a Dsp; the song's gain after each second of audio
    private fun gainsOver(level: TrackLevel, vararg parts: Pair<Double, Double>): List<Float> {
        val dsp = Dsp(rate).apply { song = level }
        val out = mutableListOf<Float>()
        for ((amp, sec) in parts) {
            val buf = sine(amp, 1.0)
            repeat(sec.toInt()) { run(dsp, buf); out += level.gainDb }
        }
        return out
    }

    @Test
    fun longQuietIntroIsNotBoosted() {
        EvenLoudness.enabled = true
        // 25 s at -40 dBFS, then the song proper at about -6 LUFS
        val reports = mutableListOf<Float>()
        EvenLoudness.onMeasured = { _, l, _ -> reports += l }
        val level = TrackLevel("intro25", null)
        val g = gainsOver(level, 0.01 to 25.0, 0.5 to 25.0)
        assertTrue(g.take(25).all { it <= 0f }, "boosted in the intro: $g")
        assertTrue(g.all { it <= 0f }, "boosted: $g")
        assertEquals(-8f, level.gainDb, 0.6f)
        // the intro alone is never remembered as the song's loudness
        assertTrue(reports.isNotEmpty() && reports.all { it > -10f }, "$reports")
    }

    @Test
    fun shortQuietIntroSettlesRightAfterIt() {
        EvenLoudness.enabled = true
        val level = TrackLevel("intro8", null)
        val g = gainsOver(level, 0.01 to 8.0, 0.5 to 30.0)
        assertTrue(g.all { it <= 0f }, "boosted: $g")
        // a couple of seconds into the loud part the cut is there
        assertEquals(-8f, g[10], 0.6f)
        assertEquals(-8f, level.gainDb, 0.6f)
    }

    @Test
    fun quietSongIsBoostedOnlyAfterEnoughOfIt() {
        EvenLoudness.enabled = true
        // about -26 LUFS throughout
        val level = TrackLevel("quiet", null)
        val g = gainsOver(level, 0.05 to 15.0)
        assertTrue(g.take(9).all { it <= 0f }, "boosted too early: $g")
        assertEquals(EvenLoudness.MAX_BOOST_DB, g.last(), 0.6f)
    }

    @Test
    fun aLouderPartAfterSettlingStillCuts() {
        EvenLoudness.enabled = true
        val level = TrackLevel("late", null)
        // -20 LUFS for 30 s (settled at +6), then much louder for long enough to drag the average up
        gainsOver(level, 0.1 to 30.0)
        assertEquals(6f, level.gainDb, 0.6f)
        gainsOver(level, 0.9 to 60.0)
        assertTrue(level.gainDb < 0f, "${level.gainDb}")
    }

    @Test
    fun levelForPrefersSourceThenMemory() {
        EvenLoudness.enabled = true
        var saved: String? = null
        val mem = LoudnessMemory({ saved }, { saved = it })
        EvenLoudness.memory = mem
        val yt = EvenLoudness.levelFor(ResolvedStream("u", loudnessDb = 6f), track("x"))
        assertTrue(yt.known)
        assertEquals(-6f, yt.gainDb, 0.001f)
        mem.put("LOCAL:y", -10f, 0.9f)
        val remembered = EvenLoudness.levelFor(ResolvedStream("u"), track("y"))
        assertTrue(remembered.known)
        assertEquals(-4f, remembered.gainDb, 0.001f)
        // instrumental: its own key
        val inst = EvenLoudness.levelFor(ResolvedStream("u", levelKey = "LOCAL:y"), track("z"))
        assertEquals("LOCAL:y", inst.key)
        val fresh = EvenLoudness.levelFor(ResolvedStream("u"), track("new"))
        assertTrue(!fresh.known)
        // same song again keeps the same level object (no restart of the measurement)
        assertTrue(fresh === EvenLoudness.levelFor(ResolvedStream("u2"), track("new")))
        // the store survives a round trip
        mem.flush()
        val back = LoudnessMemory({ saved }, { })
        assertEquals(-10f, back.get("LOCAL:y")!!.first, 0.001f)
        assertEquals(-8f, back.get("LOCAL:x")!!.first, 0.001f)
    }

    @Test
    fun memoryIsCapped() {
        val mem = LoudnessMemory({ null }, { }, cap = 3)
        for (i in 0 until 5) mem.put("k$i", -10f, 0f)
        assertNull(mem.get("k0"))
        assertNull(mem.get("k1"))
        assertEquals(-10f, mem.get("k4")!!.first)
    }
}
