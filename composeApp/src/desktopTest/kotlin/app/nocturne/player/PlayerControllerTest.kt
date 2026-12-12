package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.data.Library
import app.nocturne.data.SettingsStore
import app.nocturne.data.with
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.MusicProvider
import app.nocturne.source.SourceUnavailableException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Engine stand-in. Like VLC, stop() keeps the last position and nothing fires on a paused load. */
class FakeEngine(override val preloads: Boolean = false) : AudioEngine {
    data class Load(val id: String, val startMs: Long, val play: Boolean)

    @Volatile var pos = 0L
    @Volatile var dur = 0L
    @Volatile var playing = false
    /** false: the stream reports no length (live / some HLS). */
    @Volatile var reportsDuration = true
    val loads = CopyOnWriteArrayList<Load>()
    lateinit var l: EngineListener

    override val positionMs: Long get() = pos
    override val durationMs: Long get() = dur
    override val isPlaying: Boolean get() = playing
    override fun setListener(listener: EngineListener) { l = listener }

    override fun load(stream: ResolvedStream, track: Track, startPositionMs: Long, playWhenReady: Boolean) {
        next = null
        loads += Load(track.id, startPositionMs, playWhenReady)
        pos = startPositionMs
        dur = if (reportsDuration) track.durationMs else 0
        playing = playWhenReady
        if (playWhenReady) { l.onPlayingChanged(true); l.onBufferingChanged(false) }
        // VLC opening a paused song still reports it playing for a moment, then paused
        else if (preloads) { l.onBufferingChanged(true); l.onPlayingChanged(true); l.onPlayingChanged(false) }
    }

    override fun play() { playing = true; l.onPlayingChanged(true) }
    override fun pause() { playing = false; l.onPlayingChanged(false) }
    override fun stop() { playing = false; next = null }
    override fun seekTo(positionMs: Long) { pos = positionMs }
    override fun setVolume(volume: Float) {}
    override fun release() {}

    /** Speed and keep-pitch changes in order: "s:1.25", "k:true". */
    val speedLog = CopyOnWriteArrayList<String>()
    override fun setPlaybackSpeed(speed: Float) { speedLog += "s:$speed" }
    override fun setKeepPitch(on: Boolean) { speedLog += "k:$on" }

    /** true: takes a next song for gapless handoff. */
    @Volatile var gapless = false
    @Volatile var next: Track? = null
    val readied = CopyOnWriteArrayList<String>()

    override fun queueNext(stream: ResolvedStream, track: Track): Boolean {
        if (!gapless) return false
        next = track
        readied += track.id
        return true
    }

    override fun clearNext() { next = null }

    /** The song played out; a readied one follows on without a reload. */
    fun finishGapless() {
        val n = next ?: return finish()
        next = null
        pos = 0
        dur = n.durationMs
        l.onAdvanced(n)
    }

    /** The song played out. */
    fun finish() {
        pos = dur
        playing = false
        l.onPlayingChanged(false)
        l.onEnded()
    }
}

class FakeProvider : MusicProvider {
    override val source = Source.YOUTUBE_MUSIC
    val failing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val timingOut: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val slow = ConcurrentHashMap<String, Long>()
    val calls = CopyOnWriteArrayList<String>()
    @Volatile var related: suspend (Track) -> List<Track> = { emptyList() }

    override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> = emptyList()
    override suspend fun collection(ref: CollectionRef): CollectionPage = error("not here")
    override suspend fun related(track: Track): List<Track> = related.invoke(track)

    override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality): ResolvedStream {
        calls += track.id
        slow[track.id]?.let { delay(it) }
        if (track.id in failing) throw SourceUnavailableException("blocked")
        // a timeout inside the provider surfaces as a CancellationException
        if (track.id in timingOut) withTimeout(10) { delay(1000) }
        return ResolvedStream("https://fake/${track.id}")
    }
}

class PlayerControllerTest {
    private val main = Executors.newSingleThreadExecutor { Thread(it, "test-main") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val engine = FakeEngine()
    private val provider = FakeProvider()
    private lateinit var settings: SettingsStore
    private lateinit var player: PlayerController
    private lateinit var library: Library

    private fun t(id: String, ms: Long = 200_000) = Track(id, Source.YOUTUBE_MUSIC, id, durationMs = ms)

    private fun setup(
        dir: java.io.File? = null,
        engine: AudioEngine = this.engine,
        providers: Map<Source, MusicProvider> = mapOf(Source.YOUTUBE_MUSIC to provider),
        tweak: (app.nocturne.data.Settings) -> app.nocturne.data.Settings = { it },
    ): PlayerController {
        AppDirs.root = dir ?: java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-player-" + System.nanoTime()).apply { mkdirs() }
        settings = SettingsStore()
        settings.update { tweak(it.copy(autoplayRadio = false, crossfadeSec = 0)) }
        library = Library(settings)
        return on { PlayerController(engine, providers, settings, library, scope) }.also { player = it }
    }

    private fun <T> on(block: () -> T): T = runBlocking(main) { block() }

    private fun waitFor(what: String, ms: Long = 3000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (on(cond)) return
            Thread.sleep(20)
        }
        fail("timed out waiting for: $what (state ${player.state.value.let { "index=${it.index} queue=${it.queue.map { q -> q.id }} playing=${it.isPlaying} buffering=${it.isBuffering} error=${it.error}" }})")
    }

    private val current get() = player.state.value.current?.id
    private fun loaded(id: String) = waitFor("$id loaded") { player.isLoaded && current == id }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        main.close()
    }

    @Test
    fun playsAndSkipsThroughTheQueue() {
        setup()
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        on { player.next() }
        loaded("b")
        on { player.previous() }
        loaded("a")
        engine.finish()
        loaded("b")
        assertEquals(listOf("a", "b", "a", "b"), engine.loads.map { it.id })
    }

    @Test
    fun aDuplicateEndedEventAdvancesOnlyOnce() {
        // the crossfade loop and the engine's own "finished" can both report the same end
        setup()
        provider.slow["b"] = 300
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        // both reported before the controller got to move on
        on { engine.finish(); engine.l.onEnded() }
        loaded("b")
        Thread.sleep(400)
        assertEquals("b", current)
    }

    @Test
    fun crossfadeAdvanceIsNotFollowedBySecondSkip() {
        setup { it.copy(crossfadeSec = 2) }
        provider.slow["b"] = 400
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        engine.pos = 199_900 // inside the faded-out tail: the loop moves on by itself
        waitFor("crossfade moved on") { current == "b" }
        engine.finish() // VLC's late "finished" for a
        loaded("b")
        Thread.sleep(300)
        assertEquals("b", current)
        assertEquals(listOf("a", "b"), engine.loads.map { it.id })
    }

    @Test
    fun sleepAfterTrackStaysAsleepWhenTheEndIsReportedTwice() {
        setup()
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        on { player.sleepAfterCurrentTrack() }
        // both reported before the controller got to move on
        on { engine.finish(); engine.l.onEnded() }
        loaded("b")
        Thread.sleep(2500)
        assertEquals("b", current)
        assertFalse(player.state.value.isPlaying)
        assertFalse(engine.loads.last().play)
    }

    @Test
    fun aSongThatCannotLoadSkipsJustThatSong() {
        setup()
        provider.failing += "x"
        on { player.play(listOf(t("a"), t("x"), t("b"), t("c"))) }
        loaded("a")
        engine.pos = 199_500 // the stopped engine still reports a's position near its end
        engine.finish()
        loaded("b")
        Thread.sleep(2500)
        assertEquals("b", current)
    }

    @Test
    fun timeoutInsideTheProviderDoesNotHangLoading() {
        setup()
        provider.timingOut += "x"
        on { player.play(listOf(t("x"), t("b"))) }
        loaded("b")
        assertFalse(player.isLoading)
    }

    @Test
    fun failedLastSongWrapsWithRepeatAllButNeverSpins() {
        setup()
        provider.failing += "x"
        on { player.play(listOf(t("a"), t("x"))); player.cycleRepeat() }
        assertEquals(RepeatMode.ALL, player.state.value.repeat)
        loaded("a")
        on { player.next() }
        loaded("a") // wrapped around
        // everything broken: it stops after one round instead of looping forever
        provider.failing += listOf("y", "z")
        on { player.play(listOf(t("y"), t("z"))) }
        Thread.sleep(4500)
        val tries = provider.calls.size
        Thread.sleep(2000)
        assertEquals(tries, provider.calls.size)
        assertNotNull(player.state.value.error)
        assertEquals(RepeatMode.ALL, player.state.value.repeat)
    }

    @Test
    fun failedLoadWhilePausedDoesNotStartPlaying() {
        setup()
        provider.failing += "x"
        on { player.playQueue(listOf(t("x"), t("b")), 0, 0, playWhenReady = false) }
        loaded("b")
        assertFalse(engine.loads.last().play)
        assertFalse(player.state.value.isBuffering)
    }

    @Test
    fun engineErrorThatPersistsSkipsToTheNextSong() {
        setup()
        on { player.play(listOf(t("a"), t("b"))) }
        loaded("a")
        engine.pos = 0
        engine.l.onError(IllegalStateException("VLC could not play this stream"))
        waitFor("fresh link") { engine.loads.size == 2 }
        engine.l.onError(IllegalStateException("VLC could not play this stream"))
        waitFor("other format") { engine.loads.size == 3 }
        // nothing else has it: on to the next song
        engine.l.onError(IllegalStateException("VLC could not play this stream"))
        loaded("b")
    }

    @Test
    fun staleEngineErrorWhileTheNextSongLoadsIsIgnored() {
        setup()
        provider.slow["b"] = 500
        on { player.play(listOf(t("a"), t("b"))) }
        loaded("a")
        on { player.next() }
        engine.l.onError(IllegalStateException("old stream died"))
        loaded("b")
        Thread.sleep(800)
        assertEquals(listOf("a", "b"), engine.loads.map { it.id })
    }

    @Test
    fun previousWhileTheNextSongLoadsGoesBack() {
        setup()
        provider.slow["b"] = 600
        on { player.play(listOf(t("a"), t("b"))) }
        loaded("a")
        engine.pos = 100_000
        on { player.next() }
        on { player.previous() }
        loaded("a")
        Thread.sleep(800)
        assertEquals("a", current)
    }

    @Test
    fun radioFromTheOldQueueDoesNotLandInTheNewOne() {
        setup { it.copy(autoplayRadio = true) }
        var first = true
        provider.related = { seed ->
            if (seed.id == "a" && first) { first = false; emptyList() } // nothing at load time
            else { delay(500); (1..6).map { t("${seed.id}-r$it") } }
        }
        provider.slow["x"] = 800 // the old radio answers first
        on { player.play(listOf(t("a"))) }
        loaded("a")
        engine.finish() // queue ran out: radio is being fetched
        on { player.play(listOf(t("x"), t("y"))) }
        loaded("x")
        Thread.sleep(900)
        assertEquals("x", current)
        assertTrue(player.state.value.queue.none { it.id.startsWith("a-r") }, "queue: ${player.state.value.queue.map { it.id }}")
    }

    @Test
    fun restoredPositionIsKeptUntilPlayIsPressed() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-restore-" + System.nanoTime()).apply { mkdirs() }
        setup(dir)
        on { player.play(listOf(t("a"), t("b"), t("c")), 1) }
        loaded("b")
        engine.pos = 61_000
        on { player.pause() }
        Thread.sleep(300)
        scope.coroutineContext[kotlinx.coroutines.Job]!!.children.forEach { it.cancel() }

        // next launch
        val e2 = FakeEngine()
        val p2 = setup(dir, e2)
        assertEquals("b", p2.state.value.current?.id)
        Thread.sleep(1200)
        // a queue edit before pressing play must not overwrite the saved spot either
        on { p2.addToQueue(listOf(t("d"))) }
        assertEquals(61_000, p2.state.value.positionMs)
        on { p2.resume() }
        waitFor("resumed") { e2.loads.isNotEmpty() }
        assertEquals("b" to 61_000L, e2.loads.first().let { it.id to it.startMs })
    }

    @Test
    fun quickStartOpensTheRestoredSongPausedSoPlayOnlyUnpauses() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-preload-" + System.nanoTime()).apply { mkdirs() }
        setup(dir)
        on { player.play(listOf(t("a"), t("b")), 1) }
        loaded("b")
        engine.pos = 42_000
        on { player.pause() }
        Thread.sleep(300)
        scope.coroutineContext[kotlinx.coroutines.Job]!!.children.forEach { it.cancel() }

        val e2 = FakeEngine(preloads = true)
        val p2 = setup(dir, e2)
        waitFor("preloaded") { e2.loads.isNotEmpty() }
        assertEquals(FakeEngine.Load("b", 42_000, false), e2.loads.first())
        Thread.sleep(300)
        // its start-up events don't show as playing or buffering
        assertFalse(p2.state.value.isPlaying)
        assertFalse(p2.state.value.isBuffering)
        assertEquals(42_000, p2.state.value.positionMs)
        on { p2.resume() }
        waitFor("playing") { p2.state.value.isPlaying && e2.playing }
        // no second load: play just unpaused it
        assertEquals(1, e2.loads.size)
    }

    @Test
    fun quickStartOffLeavesTheRestoredSongUnloaded() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-preload-off-" + System.nanoTime()).apply { mkdirs() }
        setup(dir) { it.with(app.nocturne.data.Feature.QUICK_START, false) }
        on { player.play(listOf(t("a")), 0) }
        loaded("a")
        on { player.pause() }
        Thread.sleep(300)
        scope.coroutineContext[kotlinx.coroutines.Job]!!.children.forEach { it.cancel() }

        val e2 = FakeEngine(preloads = true)
        setup(dir, e2) { it.with(app.nocturne.data.Feature.QUICK_START, false) }
        Thread.sleep(800)
        assertTrue(e2.loads.isEmpty())
    }

    @Test
    fun movingTracksKeepsTheRightCopyCurrent() {
        setup()
        val a1 = t("a"); val b = t("b"); val a2 = t("a"); val c = t("c")
        on { player.play(listOf(a1, b, a2, c), 2) }
        waitFor("loaded") { player.isLoaded }
        on { player.move(0, 1) } // b, a1, a2, c
        assertEquals(2, player.state.value.index)
        on { player.next() }
        loaded("c")
    }

    @Test
    fun missingDurationStillPlaysAndAdvances() {
        setup()
        engine.reportsDuration = false
        on { player.play(listOf(t("a", 0), t("b", 0))) }
        loaded("a")
        engine.finish()
        loaded("b")
    }

    @Test
    fun gaplessHandsTheNextSongOverWithoutReloading() {
        setup()
        engine.gapless = true
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        Thread.sleep(600)
        assertTrue(engine.readied.isEmpty(), "readied too early")
        engine.pos = 185_000
        waitFor("b readied") { engine.next?.id == "b" }
        engine.finishGapless()
        loaded("b")
        assertEquals(listOf("a"), engine.loads.map { it.id })
        waitFor("b in history") { library.state.value.history.firstOrNull()?.track?.id == "b" }
        engine.pos = 190_000
        waitFor("c readied") { engine.next?.id == "c" }
    }

    @Test
    fun gaplessOffOrCrossfadeOnEndsTheOldWay() {
        setup { it.with(app.nocturne.data.Feature.GAPLESS, false) }
        engine.gapless = true
        on { player.play(listOf(t("a"), t("b"))) }
        loaded("a")
        engine.pos = 190_000
        Thread.sleep(800)
        assertTrue(engine.readied.isEmpty())
        on { settings.update { it.with(app.nocturne.data.Feature.GAPLESS, true).copy(crossfadeSec = 5) } }
        engine.pos = 197_000
        Thread.sleep(600)
        assertTrue(engine.readied.isEmpty())
    }

    @Test
    fun gaplessStepsAsideForRepeatOneAndQueueChanges() {
        setup()
        engine.gapless = true
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        engine.pos = 190_000
        waitFor("b readied") { engine.next?.id == "b" }
        on { player.move(2, 1) } // a, c, b
        waitFor("c readied") { engine.next?.id == "c" }
        on { player.setRepeat(RepeatMode.ONE) }
        waitFor("cleared") { engine.next == null }
        engine.finishGapless()
        waitFor("a again") { engine.loads.size == 2 }
        assertEquals("a", current)
    }

    @Test
    fun aRemovedSongIsNotHandedOffWhileTheNewNextOneResolves() {
        setup()
        engine.gapless = true
        provider.slow["d"] = 1500
        on { player.play(listOf(t("a"), t("b"), t("c"), t("d"))) }
        loaded("a")
        engine.pos = 190_000
        waitFor("b readied") { engine.next?.id == "b" }
        on { player.playNext(listOf(player.state.value.queue[3])) } // a, d, b, c
        on { player.removeAt(2) } // a, d, c
        assertEquals(null, engine.next?.id, "b still readied")
        Thread.sleep(400)
        assertEquals(null, engine.next?.id, "b readied again")
        waitFor("d readied") { engine.next?.id == "d" }
        engine.finishGapless()
        loaded("d")
        assertEquals(listOf("a"), engine.loads.map { it.id })
    }

    @Test
    fun skipWhileReadiedLoadsTheChosenSong() {
        setup()
        engine.gapless = true
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        engine.pos = 190_000
        waitFor("b readied") { engine.next?.id == "b" }
        on { player.skipTo(2) }
        loaded("c")
        assertEquals(listOf("a", "c"), engine.loads.map { it.id })
    }

    @Test
    fun handoffAfterSleepAfterTrackWasSetStillSleeps() {
        setup()
        engine.gapless = true
        on { player.play(listOf(t("a"), t("b"), t("c"))) }
        loaded("a")
        engine.pos = 190_000
        waitFor("b readied") { engine.next?.id == "b" }
        // the engine handed off before the controller noticed the setting
        val b = player.state.value.queue[1]
        on { player.sleepAfterCurrentTrack(); engine.l.onAdvanced(b) }
        loaded("b")
        Thread.sleep(300)
        assertFalse(player.state.value.isPlaying)
        assertFalse(engine.loads.last().play)
    }

    @Test
    fun armsOnlyInTheLastStretch() {
        assertFalse(Gapless.armNow(200_000, 100_000))
        assertTrue(Gapless.armNow(200_000, 200_000 - Gapless.ARM_MS))
        assertFalse(Gapless.armNow(0, 0))
    }

    // ---- speed: versions vs plain speed ----

    private fun speedTo(speed: Float, version: Float) {
        settings.update { it.copy(playbackSpeed = speed, versionSpeed = version) }
        on { player.applyAudioSettings() }
    }

    @Test
    fun plainSpeedFromASliderKeepsPitchEvenAtAVersionsSpeed() {
        setup { it.with(app.nocturne.data.Feature.KEEP_PITCH, true) }
        // 1.25x and 1.3x off a slider are plain speeds, not Speed Up / Nightcore
        for (sp in listOf(1.25f, 1.3f, 0.8f, 0.85f)) {
            speedTo(sp, 0f)
            assertEquals("k:true", engine.speedLog.last { it.startsWith("k:") }, "at $sp")
        }
        // picked as a version: the pitch moves with it
        speedTo(1.3f, 1.3f)
        assertEquals("k:false", engine.speedLog.last { it.startsWith("k:") })
        // settings from before (no mark yet) still guess by value
        speedTo(1.1f, 0f)
        assertEquals("k:true", engine.speedLog.last { it.startsWith("k:") })
        speedTo(0.8f, -1f)
        assertEquals("k:false", engine.speedLog.last { it.startsWith("k:") })
        assertTrue(TrackVersion.playsAsVersion(0.8f, 0f, -1f))
        assertFalse(TrackVersion.playsAsVersion(0.8f, 0f, 0f))
        // the mark only holds for the speed it was set at
        assertFalse(TrackVersion.playsAsVersion(1.25f, 0f, 1.3f))
        assertFalse(TrackVersion.playsAsVersion(1f, 0f, 1f))
    }

    @Test
    fun glideFromAVersionToAPlainSpeedGoesThroughOneX() {
        setup { it.with(app.nocturne.data.Feature.KEEP_PITCH, true) }
        speedTo(1.3f, 1.3f) // Nightcore, set while nothing plays: at once
        on { player.play(listOf(t("a"))) }
        loaded("a")
        engine.speedLog.clear()
        speedTo(1.25f, 0f)
        waitFor("glide done", 6000) { engine.speedLog.lastOrNull() == "s:1.25" }
        val flip = engine.speedLog.indexOf("k:true")
        assertTrue(flip > 0, "${engine.speedLog}")
        // keep pitch switches on only once the glide is back at 1x: no jump
        assertEquals("s:1.0", engine.speedLog[flip - 1])
        val before = engine.speedLog.take(flip).map { it.removePrefix("s:").toFloat() }
        assertTrue(before.zipWithNext().all { (x, y) -> y <= x }, "down to 1x first: $before")
        assertEquals(1, engine.speedLog.count { it.startsWith("k:") })
    }

    // ---- radio as it arrives ----

    private class SlowCatalog(override val source: Source, val songs: List<Track>, val searchMs: Long = 0, val rel: suspend (Track) -> List<Track> = { emptyList() }) : MusicProvider {
        val relatedCalls = java.util.concurrent.atomic.AtomicInteger()
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> {
            delay(searchMs)
            return songs.filter { query.lowercase().contains(it.title.lowercase()) }.map { MediaEntry.Song(it) }
        }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
        override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality) = ResolvedStream("https://fake/${track.id}")
        override suspend fun related(track: Track): List<Track> { relatedCalls.incrementAndGet(); return rel(track) }
    }

    private fun song(id: String, src: Source, title: String = id) = Track(id, src, title, listOf(app.nocturne.model.ArtistRef("Artist $id")), durationMs = 200_000)

    @Test
    fun nextAtTheEndPlaysTheSeedsRadioAtOnceAndOthersSlotInLater() {
        val seed = Track("a", Source.YOUTUBE_MUSIC, "Nightcall", listOf(app.nocturne.model.ArtistRef("Kavinsky")), durationMs = 258_000)
        val youtube = SlowCatalog(Source.YOUTUBE_MUSIC, emptyList()) { delay(300); (1..7).map { song("r$it", Source.YOUTUBE_MUSIC) } }
        val sc = SlowCatalog(Source.SOUNDCLOUD, listOf(seed.copy(id = "sc0", source = Source.SOUNDCLOUD)), searchMs = 1_500) { (1..5).map { song("c$it", Source.SOUNDCLOUD) } }
        setup(providers = mapOf(Source.YOUTUBE_MUSIC to youtube, Source.SOUNDCLOUD to sc)) {
            it.copy(autoplayRadio = true, enabledSources = setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD))
        }
        on { player.play(listOf(seed)) }
        loaded("a")
        // the radio for the last song is on its way; Next joins it instead of starting over
        val pressed = System.currentTimeMillis()
        on { player.next() }
        on { player.next() }
        loaded("r1")
        assertTrue(System.currentTimeMillis() - pressed < 1_200, "took ${System.currentTimeMillis() - pressed} ms")
        assertEquals(1, youtube.relatedCalls.get())
        // SoundCloud's picks come later, between the songs still to play
        waitFor("SoundCloud slotted in", 6000) { player.state.value.queue.any { it.source == Source.SOUNDCLOUD } }
        val q = player.state.value.queue
        assertEquals(listOf("a", "r1", "r2"), q.take(3).map { it.id })
        assertEquals((1..7).map { "r$it" }, q.filter { it.source == Source.YOUTUBE_MUSIC }.drop(1).map { it.id })
        assertEquals(3, q.count { it.source == Source.SOUNDCLOUD })
        assertEquals("r1", current)
        assertEquals(1, youtube.relatedCalls.get())
    }

    @Test
    fun withOnlySpotifyOnTheRadioHasNoYouTubeFiller() {
        val letters = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel", "India", "Juliet")
        val spSongs = letters.take(4).map { song("sp-$it", Source.SPOTIFY, it).copy(artists = listOf(app.nocturne.model.ArtistRef("Artist yt-$it"))) }
        val ytRadio = letters.map { song("yt-$it", Source.YOUTUBE_MUSIC, it) }
        val spotify = SlowCatalog(Source.SPOTIFY, spSongs) { ytRadio }
        val seed = song("seed", Source.SPOTIFY, "Zulu")
        setup(providers = mapOf(Source.SPOTIFY to spotify, Source.YOUTUBE_MUSIC to provider)) {
            it.copy(autoplayRadio = true, enabledSources = setOf(Source.SPOTIFY))
        }
        on { player.play(listOf(seed)) }
        loaded("seed")
        waitFor("radio queued", 4000) { player.state.value.queue.size >= 5 }
        Thread.sleep(500)
        val q = player.state.value.queue
        assertEquals(listOf("seed") + spSongs.map { it.id }, q.map { it.id })
        assertTrue(q.none { it.source == Source.YOUTUBE_MUSIC })
    }
}
