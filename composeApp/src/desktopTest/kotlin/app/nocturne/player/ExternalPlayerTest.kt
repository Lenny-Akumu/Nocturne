package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExternalPlayerTest {
    private class FakeSpotify : ExternalPlayer {
        override val name = "Spotify"
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        @Volatile var now: ExternalState? = null
        override fun handles(track: Track) = track.source == Source.SPOTIFY
        override suspend fun start(tracks: List<Track>, ms: Long, play: Boolean) {
            calls += "start:" + tracks.joinToString(",") { it.id } + ":$play"
            now = ExternalState(tracks[0].id, ms, 200_000, play)
        }
        override suspend fun command(op: String, ms: Long, vol: Float) {
            calls += op
            if (op == "pause") now = now?.copy(playing = false)
        }
        override suspend fun poll() = now
    }

    private suspend fun until(what: String, ok: () -> Boolean) = withTimeout(8_000) { while (!ok()) delay(50) }.also { println("ok: $what") }

    @Test
    fun spotifySongsPlayInSpotifyAndTheQueueFollows() = runBlocking {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-ext-test").apply { deleteRecursively(); mkdirs() }
        val g = AppGraph.init(DemoAudioEngine())
        val fake = FakeSpotify()
        val p = g.player
        p.external = fake
        val s1 = Track("s1", Source.SPOTIFY, "One", durationMs = 200_000)
        val s2 = Track("s2", Source.SPOTIFY, "Two", durationMs = 200_000)
        val y1 = Track("y1", Source.YOUTUBE_MUSIC, "Three", durationMs = 200_000)
        p.play(listOf(s1, s2, y1), 0)

        until("started") { fake.calls.isNotEmpty() }
        assertEquals("start:s1,s2:true", fake.calls.first())
        until("shown as Spotify") { p.state.value.externalName == "Spotify" }

        // Spotify moved on to the next song of the run by itself
        fake.now = ExternalState("s2", 1_000, 200_000, true)
        until("queue follows") { p.state.value.current?.id == "s2" }
        assertEquals(1, p.state.value.index)

        p.pause()
        until("pause sent") { "pause" in fake.calls }
        assertFalse(p.state.value.isPlaying)

        // a YouTube Music song plays here again and Spotify gets paused
        val before = fake.calls.count { it == "pause" }
        p.next()
        until("left Spotify") { p.state.value.externalName == null && fake.calls.count { it == "pause" } > before }
        assertEquals("y1", p.state.value.current?.id)
        assertTrue(fake.calls.none { it.startsWith("start:y1") })
        assertNull(p.state.value.remoteName)
    }

    // the other app applies commands late and reports what it has, like Spotify through the Web API
    private class LaggySpotify : ExternalPlayer {
        override val name = "Spotify"
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        @Volatile private var base: ExternalState? = null
        @Volatile private var baseAt = 0L
        // what it plays, counting on while playing
        var now: ExternalState?
            get() = base?.let { b -> if (b.playing) b.copy(positionMs = minOf(b.durationMs, b.positionMs + System.currentTimeMillis() - baseAt)) else b }
            set(v) { base = v; baseAt = System.currentTimeMillis() }
        @Volatile var lag = 1500L
        override fun handles(track: Track) = track.source == Source.SPOTIFY
        override suspend fun start(tracks: List<Track>, ms: Long, play: Boolean) {
            calls += "start:" + tracks.joinToString(",") { it.id } + ":$play"
            now = ExternalState(tracks[0].id, ms, 200_000, play)
        }
        override suspend fun command(op: String, ms: Long, vol: Float) {
            calls += if (op == "seek") "seek:$ms" else op
            kotlinx.coroutines.GlobalScope.launch {
                delay(lag)
                when (op) {
                    "pause" -> now = now?.copy(playing = false)
                    "play" -> now = now?.copy(playing = true)
                    "seek" -> now = now?.copy(positionMs = ms)
                }
            }
        }
        override suspend fun enqueue(track: Track): Boolean { calls += "queue:${track.id}"; return true }
        override suspend fun poll() = now
    }

    private fun graph(): AppGraph {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-ext-test").apply { mkdirs() }
        return AppGraph.init(DemoAudioEngine())
    }

    @Test
    fun controlsAnswerAtOnceAndLateReportsDontUndoThem() = runBlocking {
        val p = graph().player
        val fake = LaggySpotify()
        p.external = fake
        val s1 = Track("c1", Source.SPOTIFY, "One", durationMs = 200_000)
        val s2 = Track("c2", Source.SPOTIFY, "Two", durationMs = 200_000)
        p.play(listOf(s1, s2), 0)
        until("on Spotify") { p.state.value.externalName == "Spotify" }
        fake.now = ExternalState("c1", 30_000, 200_000, true)
        until("position from Spotify") { p.state.value.positionMs >= 30_000 }

        p.pause()
        assertFalse(p.state.value.isPlaying)
        // Spotify still says playing for a while: the button stays paused
        repeat(10) { delay(100); assertFalse(p.state.value.isPlaying, "flicked back to playing") }
        until("pause landed") { fake.now?.playing == false }

        p.seekTo(100_000)
        assertEquals(100_000, p.state.value.positionMs)
        repeat(10) { delay(100); assertTrue(p.state.value.positionMs >= 100_000, "jumped back to ${p.state.value.positionMs}") }
        p.stop()
    }

    @Test
    fun positionMovesOnBetweenReports() = runBlocking {
        val p = graph().player
        val fake = LaggySpotify()
        p.external = fake
        val s1 = Track("m1", Source.SPOTIFY, "One", durationMs = 200_000)
        p.play(listOf(s1), 0)
        until("on Spotify") { p.state.value.externalName == "Spotify" }
        fake.now = ExternalState("m1", 40_000, 200_000, true)
        until("first report") { p.state.value.positionMs >= 40_000 }
        // the other app stops reporting new positions; the clock keeps counting
        val a = p.state.value.positionMs
        delay(1600)
        val b = p.state.value.positionMs
        assertTrue(b - a in 900..2600, "moved ${b - a} ms")
        p.stop()
    }

    @Test
    fun aSongAddedAsNextGoesIntoSpotifysQueueAndTheQueueFollows() = runBlocking {
        val p = graph().player
        val fake = LaggySpotify()
        p.external = fake
        val s1 = Track("q1", Source.SPOTIFY, "One", durationMs = 200_000)
        val s2 = Track("q2", Source.SPOTIFY, "Two", durationMs = 200_000)
        val s3 = Track("q3", Source.SPOTIFY, "Three", durationMs = 200_000)
        p.play(listOf(s1, s2), 0)
        until("on Spotify") { p.state.value.externalName == "Spotify" }
        assertEquals("start:q1,q2:true", fake.calls.first())
        // Spotify only knows q1, q2; the user puts q3 next
        p.playNext(listOf(s3))
        fake.now = ExternalState("q1", 190_000, 200_000, true)
        until("queued in Spotify") { "queue:q3" in fake.calls }
        // Spotify plays the queued song by itself: no new start, Nocturne's queue moves on
        fake.now = ExternalState("q3", 500, 200_000, true)
        until("queue follows") { p.state.value.current?.id == "q3" }
        assertEquals(1, fake.calls.count { it.startsWith("start:") })
        p.stop()
    }

    @Test
    fun aYouTubeSongNextTakesOverRightAtTheEnd() = runBlocking {
        val p = graph().player
        val fake = LaggySpotify()
        p.external = fake
        val s1 = Track("e1", Source.SPOTIFY, "One", durationMs = 200_000)
        val y1 = Track("ey1", Source.YOUTUBE_MUSIC, "Two", durationMs = 200_000)
        p.play(listOf(s1, y1), 0)
        until("on Spotify") { p.state.value.externalName == "Spotify" }
        assertEquals("start:e1:true", fake.calls.first())
        fake.now = ExternalState("e1", 198_000, 200_000, true)
        until("handed over") { p.state.value.current?.id == "ey1" && p.state.value.externalName == null }
        until("Spotify paused") { "pause" in fake.calls }
        p.stop()
    }
}
