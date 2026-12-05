package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertTrue

// The real player on libVLC: LIVE_AUDIO=1 (under xvfb-run) plays two generated songs through AppGraph's PlayerController.
// Local files, so no network is needed (and none reachable from VLC in a proxied sandbox).
class VlcPlaybackLiveTest {
    private fun log(msg: String) = println("LIVE_AUDIO $msg")

    private fun wav(file: java.io.File, seconds: Int, hz: Double) {
        val rate = 44_100
        val n = rate * seconds
        val data = java.io.ByteArrayOutputStream(n * 4)
        for (i in 0 until n) {
            val beat = if (i % rate < rate / 8) 1.0 else 0.4 // a pulse every second for the beat detector
            val v = (kotlin.math.sin(2 * Math.PI * hz * i / rate) * 9000 * beat).toInt()
            repeat(2) { data.write(v and 0xff); data.write((v shr 8) and 0xff) }
        }
        val fmt = javax.sound.sampled.AudioFormat(rate.toFloat(), 16, 2, true, false)
        javax.sound.sampled.AudioSystem.write(
            javax.sound.sampled.AudioInputStream(java.io.ByteArrayInputStream(data.toByteArray()), fmt, n.toLong()),
            javax.sound.sampled.AudioFileFormat.Type.WAVE, file,
        )
    }

    @Test
    fun live() = runBlocking {
        if (System.getenv("LIVE_AUDIO") == null) return@runBlocking
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-live-audio-" + System.nanoTime()).apply { mkdirs() }
        AppDirs.root = dir
        val songs = listOf(220.0 to "one", 330.0 to "two").map { (hz, name) ->
            val f = java.io.File(dir, "$name.wav").also { wav(it, 40, hz) }
            Track(f.absolutePath, Source.LOCAL, name, durationMs = 40_000)
        }
        val engine = VlcAudioEngine()
        log("vlc available=${engine.available} dsp=${engine.dspActive}")
        assertTrue(engine.available, "libVLC didn't load")
        val g = withContext(Dispatchers.Main) { AppGraph.init(engine) }
        val p = g.player
        withContext(Dispatchers.Main) {
            MixerSync.start(g, engine)
            g.settings.update { it.copy(autoplayRadio = false, volume = 0.8f) }
        }

        suspend fun main(block: () -> Unit) = withContext(Dispatchers.Main) { block() }
        suspend fun waitFor(what: String, ms: Long = 20_000, cond: () -> Boolean) {
            val t0 = System.currentTimeMillis()
            while (!withContext(Dispatchers.Main) { cond() }) {
                if (System.currentTimeMillis() - t0 > ms) error("timed out: $what; state=${p.state.value.let { "i=${it.index} playing=${it.isPlaying} buf=${it.isBuffering} pos=${it.positionMs} err=${it.error}" }} engine pos=${engine.positionMs} dur=${engine.durationMs}")
                delay(50)
            }
            log("$what after ${System.currentTimeMillis() - t0} ms (engine pos ${engine.positionMs}, state pos ${p.state.value.positionMs})")
        }

        main { p.play(songs, 0, "live") }
        waitFor("first song playing") { p.isLoaded && p.state.value.isPlaying && engine.positionMs > 300 }
        val a = engine.positionMs; delay(2000); val b = engine.positionMs
        log("advance over 2 s: ${b - a} ms, duration ${engine.durationMs}")
        assertTrue(b - a in 1200..3000, "position didn't advance in real time: ${b - a}")

        main { p.seekTo(20_000) }
        waitFor("seeked") { engine.positionMs in 20_000..25_000 }
        delay(1000)
        assertTrue(engine.positionMs in 20_500..25_000, "after seek: ${engine.positionMs}")

        main { p.pause() }
        waitFor("paused") { !p.state.value.isPlaying }
        delay(300)
        val c = engine.positionMs; delay(1500); val d = engine.positionMs
        log("paused drift ${d - c} ms")
        assertTrue(kotlin.math.abs(d - c) < 300)

        main { p.resume() }
        waitFor("resumed") { p.state.value.isPlaying && engine.positionMs > d + 500 }

        main { p.next() }
        waitFor("second song playing") { p.state.value.index == 1 && p.isLoaded && p.state.value.isPlaying && engine.positionMs in 200..8_000 }

        main { p.previous() } // < 3 s in: back to the first song
        waitFor("back to the first") { p.state.value.index == 0 && p.isLoaded && p.state.value.isPlaying && engine.positionMs in 200..8_000 }

        // played out: the end moves on by itself, once
        main { p.seekTo(36_000) }
        waitFor("moved on at the end") { p.state.value.index == 1 && p.isLoaded && p.state.value.isPlaying && engine.positionMs in 200..8_000 }

        // same with a crossfade: the faded tail is skipped and nothing gets skipped twice
        main { g.settings.update { it.copy(crossfadeSec = 4) }; p.skipTo(0) }
        waitFor("first again") { p.state.value.index == 0 && p.isLoaded && engine.positionMs > 200 }
        delay(1500) // the next song's stream is prefetched meanwhile
        main { p.seekTo(33_000) }
        val seekAt = System.currentTimeMillis()
        // the next song starts under the last 4 s of this one, not after it
        waitFor("second song came in under the first") { p.state.value.index == 1 }
        val took = System.currentTimeMillis() - seekAt
        log("overlap started ${took} ms after seeking 7 s before the end, outgoing=${engine.overlapping}")
        assertTrue(took < 5_000, "the next song only started after the first ended ($took ms)")
        assertTrue(engine.overlapping, "the first song isn't fading out underneath")
        waitFor("fade finished", 8_000) { !engine.overlapping }
        waitFor("crossfaded to the second") { p.state.value.index == 1 && p.isLoaded && p.state.value.isPlaying && engine.positionMs > 500 }
        delay(3000)
        assertTrue(p.state.value.index == 1, "skipped past the second song")

        // repeat one with a crossfade: plays the song again instead of moving on
        main { p.cycleRepeat(); p.cycleRepeat() }
        assertTrue(p.state.value.repeat == RepeatMode.ONE)
        main { p.seekTo(34_000) }
        waitFor("repeated", 15_000) { p.state.value.index == 1 && p.isLoaded && engine.positionMs in 300..5_000 }
        // fades never leak into the user's volume
        log("volume after fades ${g.settings.value.volume}")
        assertTrue(kotlin.math.abs(g.settings.value.volume - 0.8f) < 0.001f, "volume moved: ${g.settings.value.volume}")
        log("ok, error=${p.state.value.error}")
        main { p.stop() }
    }
}
