package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.data.Library
import app.nocturne.data.SettingsStore
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.FakeSpotifyApi
import app.nocturne.source.SourceUnavailableException
import app.nocturne.source.SpotifyConnect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

// The controller with Spotify as the other app: slow starts, handovers to songs played here, Spotify's own queue.
class ExternalHandoverTest {
    private val main = Executors.newSingleThreadExecutor { Thread(it, "ext-main") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val engine = FakeEngine()
    private lateinit var player: PlayerController

    private fun setup(external: ExternalPlayer): PlayerController {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-ext-" + System.nanoTime()).apply { mkdirs() }
        val settings = SettingsStore()
        settings.update { it.copy(autoplayRadio = false, crossfadeSec = 0) }
        val providers = mapOf(Source.YOUTUBE_MUSIC to FakeProvider(), Source.SPOTIFY to FakeProvider())
        return on { PlayerController(engine, providers, settings, Library(settings), scope).also { it.external = external } }.also { player = it }
    }

    private fun <T> on(block: () -> T): T = runBlocking(main) { block() }

    private fun waitFor(what: String, ms: Long = 8000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (on(cond)) return
            Thread.sleep(20)
        }
        val s = player.state.value
        fail("timed out waiting for: $what (current=${s.current?.id} ext=${s.externalName} playing=${s.isPlaying} pos=${s.positionMs})")
    }

    private val state get() = player.state.value

    @AfterTest
    fun tearDown() {
        on { player.stop() }
        scope.cancel()
        main.close()
    }

    private fun sp(id: String) = Track(id, Source.SPOTIFY, id, durationMs = 200_000)
    private fun yt(id: String) = Track(id, Source.YOUTUBE_MUSIC, id, durationMs = 200_000)

    // a start that sits pending until play, then takes its time; meanwhile Spotify still reports its old song
    private class SlowStart : ExternalPlayer {
        override val name = "Spotify"
        val calls = CopyOnWriteArrayList<String>()
        @Volatile var gone = false
        @Volatile var pending: Pair<String, Long>? = null
        @Volatile var now: ExternalState? = ExternalState("old", 50_000, 200_000, true)
        @Volatile var startTakes = 5_500L
        @Volatile var giveUp = false
        override fun handles(track: Track) = track.source == Source.SPOTIFY && !gone
        override suspend fun start(tracks: List<Track>, ms: Long, play: Boolean) {
            calls += "start:${tracks[0].id}:$play"
            if (!play) { pending = tracks[0].id to ms; return }
            now = ExternalState(tracks[0].id, ms, 200_000, true)
        }
        override suspend fun command(op: String, ms: Long, vol: Float) {
            calls += op
            val p = pending
            if (op == "play" && p != null) {
                pending = null
                delay(startTakes)
                if (giveUp) { gone = true; throw SourceUnavailableException("no Spotify app") }
                now = ExternalState(p.first, p.second, 200_000, true)
            }
        }
        override suspend fun poll(): ExternalState? = pending?.let { ExternalState(it.first, it.second, 200_000, false, live = false) } ?: now
    }

    @Test
    fun aSlowStartOfARestoredQueueIsWaitedFor() {
        val fake = SlowStart()
        setup(fake)
        on { player.playQueue(listOf(sp("r1"), sp("r2")), 0, 30_000, false) }
        waitFor("loaded paused") { state.externalName == "Spotify" && fake.pending != null }
        on { player.resume() }
        // longer than the old 5 s give-up: still Spotify, still playing, and the clock waits for the song
        val until = System.currentTimeMillis() + 5_200
        while (System.currentTimeMillis() < until) {
            val s = state
            assertEquals("Spotify", s.externalName, "let go of Spotify while it was starting")
            assertTrue(s.isPlaying, "shown paused while starting")
            assertEquals(30_000, s.positionMs, "the clock ran before Spotify played")
            Thread.sleep(100)
        }
        waitFor("counts on once it plays") { state.positionMs > 30_400 && state.externalName == "Spotify" }
        assertEquals("r1", state.current?.id)
    }

    @Test
    fun aStartThatGivesUpPlaysHere() {
        val fake = SlowStart()
        fake.giveUp = true
        fake.startTakes = 6_000
        setup(fake)
        on { player.playQueue(listOf(sp("g1"), sp("g2")), 0, 30_000, false) }
        waitFor("loaded paused") { state.externalName == "Spotify" && fake.pending != null }
        on { player.resume() }
        waitFor("plays here") { state.externalName == null && engine.loads.any { it.id == "g1" && it.play } }
        assertEquals(30_000, engine.loads.last { it.id == "g1" }.startMs)
        assertTrue(state.isPlaying)
    }

    // the other app as the tests in ExternalPlayerTest have it: reports count on while playing
    private class Steady : ExternalPlayer {
        override val name = "Spotify"
        val calls = CopyOnWriteArrayList<String>()
        @Volatile private var base: ExternalState? = null
        @Volatile private var baseAt = 0L
        var now: ExternalState?
            get() = base?.let { b -> if (b.playing) b.copy(positionMs = minOf(b.durationMs, b.positionMs + System.currentTimeMillis() - baseAt)) else b }
            set(v) { base = v; baseAt = System.currentTimeMillis() }
        @Volatile var enqueueTakes = 0L
        override fun handles(track: Track) = track.source == Source.SPOTIFY
        override suspend fun start(tracks: List<Track>, ms: Long, play: Boolean) {
            calls += "start:" + tracks.joinToString(",") { it.id }
            now = ExternalState(tracks[0].id, ms, 200_000, play)
        }
        override suspend fun command(op: String, ms: Long, vol: Float) {
            calls += op
            if (op == "pause") now = now?.copy(playing = false)
        }
        override suspend fun enqueue(track: Track): Boolean {
            calls += "queue:${track.id}"
            delay(enqueueTakes)
            return true
        }
        @Volatile var down = false
        override suspend fun poll() = (if (down) null else now).also { calls += "poll" }
    }

    @Test
    fun aSongHereNextIsOpenedEarlyAndJustStarts() {
        val fake = Steady()
        setup(fake)
        on { player.play(listOf(sp("h1"), yt("hy1"))) }
        waitFor("on Spotify") { state.externalName == "Spotify" }
        fake.now = ExternalState("h1", 194_000, 200_000, true)
        waitFor("opened early, paused") { engine.loads.any { it.id == "hy1" && !it.play } }
        assertEquals("h1", state.current?.id)
        assertEquals("Spotify", state.externalName)
        waitFor("handed over") { state.current?.id == "hy1" && state.externalName == null && engine.playing }
        // no second load: the opened one just started
        assertEquals(1, engine.loads.count { it.id == "hy1" }, engine.loads.toString())
        waitFor("Spotify paused") { "pause" in fake.calls }
    }

    @Test
    fun theHandoverAsksSpotifyOnceMoreFirst() {
        val fake = Steady()
        setup(fake)
        // out of sight: reports only every few seconds, so the clock here runs on its own for a while
        app.nocturne.AppForeground.visible.value = false
        try {
            on { player.play(listOf(sp("k1"), yt("ky1"))) }
            waitFor("on Spotify") { state.externalName == "Spotify" }
            fake.now = ExternalState("k1", 190_000, 200_000, true)
            waitFor("near the end") { state.positionMs >= 197_000 && state.current?.id == "k1" }
            // Spotify fell behind (it buffered): its end comes 2 s after the clock here says
            val p = state.positionMs
            val clockEnd = System.currentTimeMillis() + (200_000 - p)
            fake.now = ExternalState("k1", p - 2_000, 200_000, true)
            Thread.sleep((clockEnd - System.currentTimeMillis() + 600).coerceAtLeast(0))
            assertEquals("k1", state.current?.id, "handed over before Spotify got to the end")
            waitFor("handed over") { state.current?.id == "ky1" }
        } finally {
            app.nocturne.AppForeground.visible.value = true
        }
    }

    @Test
    fun aSlowEnqueueDoesntHoldUpTheClock() {
        val fake = Steady()
        fake.enqueueTakes = 10_000
        setup(fake)
        on { player.play(listOf(sp("w1"), sp("w2"))) }
        waitFor("on Spotify") { state.externalName == "Spotify" }
        on { player.playNext(listOf(sp("w3"))) }
        fake.now = ExternalState("w1", 194_000, 200_000, true)
        waitFor("enqueue sent") { "queue:w3" in fake.calls }
        // only the last seconds: not earlier
        assertTrue(state.positionMs >= 194_900, "queued at ${state.positionMs}")
        val p0 = state.positionMs
        Thread.sleep(1_000)
        assertTrue(state.positionMs - p0 >= 700, "the clock stood still while the queue call hung")
    }

    @Test
    fun pausedOutOfSightItHardlyAsks() {
        val fake = Steady()
        setup(fake)
        app.nocturne.AppForeground.visible.value = false
        try {
            on { player.play(listOf(sp("z1"), sp("z2"))) }
            waitFor("on Spotify") { state.externalName == "Spotify" }
            on { player.pause() }
            Thread.sleep(2_500)
            val n = fake.calls.count { it == "poll" }
            Thread.sleep(5_000)
            assertTrue(fake.calls.count { it == "poll" } - n <= 1, "asked ${fake.calls.count { it == "poll" } - n} times in 5 s")
            // back on screen: asked again at once
            app.nocturne.AppForeground.visible.value = true
            val m = fake.calls.count { it == "poll" }
            waitFor("asked on return", 2_000) { fake.calls.count { it == "poll" } > m }
        } finally {
            app.nocturne.AppForeground.visible.value = true
        }
    }

    @Test
    fun oneFailedReportAfterALongPauseIsNoOutage() {
        val fake = Steady()
        setup(fake)
        app.nocturne.AppForeground.visible.value = false
        try {
            on { player.play(listOf(sp("o1"), sp("o2"))) }
            waitFor("on Spotify") { state.externalName == "Spotify" }
            on { player.pause() }
            Thread.sleep(8_000)
            // play from the notification while Spotify's answers drop out for a moment
            fake.down = true
            on { player.resume() }
            Thread.sleep(3_000)
            assertEquals("Spotify", state.externalName, "played here after a single missed report")
            fake.down = false
            Thread.sleep(1_500)
            assertEquals("Spotify", state.externalName)
            assertTrue(engine.loads.none { it.id == "o1" })
        } finally {
            app.nocturne.AppForeground.visible.value = true
        }
    }

    // Spotify Connect itself, against a fake Web API that keeps its own queue like the real one

    @Test
    fun scenarioA_nextAfterAQueuedSongDoesntPlayItTwice() {
        val api = FakeSpotifyApi()
        setup(SpotifyConnect(api, { true }, kinds = setOf("smartphone")))
        on { player.play(listOf(sp("a1"), sp("a2"))) }
        waitFor("on Spotify") { state.externalName == "Spotify" && api.playing == "a1" }
        on { player.playNext(listOf(sp("a3"))) }
        api.progress = 196_000
        waitFor("queued in Spotify") { "a3" in api.userQueue }
        // the user presses Next before a1 ends: a3 starts on its own, its copy stays in Spotify's queue
        on { player.next() }
        waitFor("a3 on") { state.current?.id == "a3" && api.playing == "a3" && state.externalName == "Spotify" && !state.isBuffering }
        api.progress = 199_000
        waitFor("near the end") { state.positionMs >= 199_000 }
        val seen = CopyOnWriteArrayList<String>()
        api.finish()
        assertEquals("a3", api.playing)
        val end = System.currentTimeMillis() + 6_000
        while (System.currentTimeMillis() < end && state.current?.id != "a2") {
            val s = state
            seen += "${s.current?.id}@${s.positionMs}:${s.externalName}"
            Thread.sleep(50)
        }
        assertEquals("a2", state.current?.id, seen.toString())
        assertEquals("a2", api.playing)
        assertEquals("Spotify", state.externalName)
        assertEquals(1, api.calls.count { it.startsWith("POST me/player/next") })
        // a3 never came back from the top
        assertTrue(seen.none { it.startsWith("a3@") && it.substringAfter('@').substringBefore(':').toLong() < 100_000 }, seen.toString())
        assertTrue(seen.none { it.endsWith(":null") }, seen.toString())
    }

    @Test
    fun scenarioB_aLeftoverAfterAnotherAlbumIsSkippedAndNocturneStaysOn() {
        val api = FakeSpotifyApi()
        setup(SpotifyConnect(api, { true }, kinds = setOf("smartphone")))
        on { player.play(listOf(sp("b1"), sp("b2"))) }
        waitFor("on Spotify") { state.externalName == "Spotify" && api.playing == "b1" }
        on { player.playNext(listOf(sp("b3"))) }
        api.progress = 196_000
        waitFor("queued in Spotify") { "b3" in api.userQueue }
        // another album instead
        on { player.play(listOf(sp("d1"), sp("d2"))) }
        waitFor("d1 on") { state.current?.id == "d1" && api.playing == "d1" && state.externalName == "Spotify" && !state.isBuffering }
        val seen = CopyOnWriteArrayList<String>()
        api.finish()
        assertEquals("b3", api.playing)
        val end = System.currentTimeMillis() + 6_000
        while (System.currentTimeMillis() < end && state.current?.id != "d2") {
            seen += "${state.current?.id}:${state.externalName}"
            Thread.sleep(50)
        }
        assertEquals("d2", state.current?.id, api.calls.takeLast(30).toString())
        assertEquals("d2", api.playing)
        Thread.sleep(1_500)
        assertEquals("Spotify", state.externalName)
        assertTrue(seen.none { it.endsWith(":null") }, "let go while Spotify played the leftover: $seen")
        assertTrue(api.writes.all { "device_id=" in it }, api.writes.toString())
    }

    @Test
    fun aRateLimitIsNotAnOutage() {
        val api = FakeSpotifyApi()
        setup(SpotifyConnect(api, { true }, kinds = setOf("smartphone")))
        on { player.play(listOf(sp("l1"), sp("l2"))) }
        waitFor("on Spotify") { state.externalName == "Spotify" && api.playing == "l1" }
        api.calls.clear()
        api.limited = 8
        Thread.sleep(7_500)
        assertEquals("Spotify", state.externalName, "played here because of a 429")
        assertTrue(engine.loads.none { it.id == "l1" })
        // and it waited instead of asking again and again
        assertTrue(api.calls.count { it.startsWith("GET me/player?") } <= 2, api.calls.toString())
    }
}
