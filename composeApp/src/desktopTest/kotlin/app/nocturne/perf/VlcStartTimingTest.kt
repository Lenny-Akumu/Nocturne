package app.nocturne.perf

import app.nocturne.model.ResolvedStream
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.player.EngineListener
import app.nocturne.player.VlcAudioEngine
import kotlin.test.Test

// VLC_TIMING=1 (needs libVLC and ffmpeg): time from "play" to the clock moving, over a local HTTP server
// that adds a little latency and caps the speed: a plain load, and Play on a song opened paused beforehand (Quick start).
// The clock moves in ~250 ms steps, so that is the floor here.
class VlcStartTimingTest {
    private fun log(msg: String) = println("VLC_TIMING $msg")

    private fun serve(file: java.io.File, rttMs: Long, bytesPerSec: Int): com.sun.net.httpserver.HttpServer {
        val data = file.readBytes()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.createContext("/") { ex ->
            Thread.sleep(rttMs)
            val range = ex.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.split('-')
            val from = range?.getOrNull(0)?.toIntOrNull() ?: 0
            val to = range?.getOrNull(1)?.toIntOrNull()?.coerceAtMost(data.lastIndex) ?: data.lastIndex
            ex.responseHeaders.add("Content-Type", "audio/webm")
            ex.responseHeaders.add("Accept-Ranges", "bytes")
            if (range != null) ex.responseHeaders.add("Content-Range", "bytes $from-$to/${data.size}")
            ex.sendResponseHeaders(if (range != null) 206 else 200, (to - from + 1).toLong())
            runCatching {
                ex.responseBody.use { out ->
                    var i = from
                    val chunk = bytesPerSec / 20
                    while (i <= to) {
                        val n = minOf(chunk, to - i + 1)
                        out.write(data, i, n)
                        out.flush()
                        i += n
                        Thread.sleep(50)
                    }
                }
            }
        }
        server.start()
        return server
    }

    @Test
    fun timing() {
        if (System.getenv("VLC_TIMING") == null) return
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-vlc-timing-" + System.nanoTime()).apply { mkdirs() }
        val song = java.io.File(dir, "song.webm")
        val ff = ProcessBuilder("ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=330:duration=60", "-ac", "2", "-c:a", "libopus", "-b:a", "128k", song.absolutePath)
            .redirectErrorStream(true).start()
        ff.waitFor()
        if (!song.exists()) { log("ffmpeg failed: " + ff.inputStream.bufferedReader().readText()); return }

        val t0 = System.nanoTime()
        val engine = VlcAudioEngine()
        val ok = engine.available
        log("boot available=$ok dsp=${engine.dspActive} ${(System.nanoTime() - t0) / 1_000_000} ms")
        if (!ok) return
        engine.setListener(object : EngineListener {
            override fun onEnded() {}
            override fun onError(error: Throwable) { log("error $error") }
            override fun onPlayingChanged(playing: Boolean) {}
            override fun onBufferingChanged(buffering: Boolean) {}
        })
        // ~40 ms round trip, 2 MB/s (a fair home connection)
        val server = serve(song, 40, 2_000_000)
        val url = "http://127.0.0.1:${server.address.port}/song.webm"
        val track = Track("t", Source.YOUTUBE_MUSIC, "Timing", durationMs = 60_000)

        fun untilMoving(from: Long): Long {
            val s = System.nanoTime()
            while (engine.positionMs <= from + 50) {
                if (System.nanoTime() - s > 10_000_000_000L) return -1
                Thread.sleep(5)
            }
            return (System.nanoTime() - s) / 1_000_000
        }

        fun run(name: String, quick: Boolean, preload: Boolean, startMs: Long): Long {
            VlcAudioEngine.quickOverride = quick
            engine.stop()
            Thread.sleep(500)
            val ms = if (preload) {
                engine.load(ResolvedStream("$url?$name${System.nanoTime()}"), track, startMs, false)
                Thread.sleep(2500)
                val s = System.nanoTime()
                engine.play()
                val w = untilMoving(startMs)
                if (w < 0) -1 else (System.nanoTime() - s) / 1_000_000
            } else {
                val s = System.nanoTime()
                engine.load(ResolvedStream("$url?$name${System.nanoTime()}"), track, startMs, true)
                val w = untilMoving(startMs)
                if (w < 0) -1 else (System.nanoTime() - s) / 1_000_000
            }
            log("$name start=$startMs -> ${ms} ms (pos ${engine.positionMs})")
            return ms
        }

        val results = mutableMapOf<String, MutableList<Long>>()
        repeat(4) {
            for ((name, quick, preload) in listOf(Triple("off", false, false), Triple("quick+preload", true, true))) {
                for (start in listOf(0L, 30_000L)) results.getOrPut("$name@$start") { mutableListOf() } += run(name, quick, preload, start)
            }
        }
        results.forEach { (k, v) -> log("summary $k median=${v.sorted()[v.size / 2]} all=$v") }
        VlcAudioEngine.quickOverride = null
        engine.stop()
        server.stop(0)
        engine.release()
    }
}
