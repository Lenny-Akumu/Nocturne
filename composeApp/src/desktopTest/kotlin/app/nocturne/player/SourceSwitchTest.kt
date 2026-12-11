package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.data.Library
import app.nocturne.data.SettingsStore
import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.MusicProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import app.nocturne.source.InnerTube
import app.nocturne.source.PreviewCatalog
import app.nocturne.source.YouTubeMusicProvider
import app.nocturne.source.createNewPipeBackend
import io.ktor.client.HttpClient
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceSwitchTest {
    private val main = Executors.newSingleThreadExecutor { Thread(it, "test-main") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)

    @AfterTest
    fun tearDown() { scope.cancel(); main.close() }

    private class Catalog(override val source: Source, val songs: List<Track>, val slow: Map<String, Long> = emptyMap()) : MusicProvider {
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> =
            songs.filter { query.lowercase().contains(it.title.lowercase()) }.map { MediaEntry.Song(it) }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
        override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality): ResolvedStream {
            slow[track.id]?.let { delay(it) }
            return ResolvedStream("https://fake/${track.id}")
        }
    }

    // like Apple Music: no full copy on YouTube Music for this one, so only the preview
    private class PreviewOnly(val songs: List<Track>) : PreviewCatalog(YouTubeMusicProvider(InnerTube(HttpClient(), { "en" to "US" }), createNewPipeBackend())) {
        override val source = Source.APPLE_MUSIC
        override suspend fun previewUrl(track: Track) = "https://example.invalid/p.m4a"
        override suspend fun findMatch(track: Track, isrc: String?): Track? = null
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> =
            songs.filter { query.lowercase().contains(it.title.lowercase()) }.map { MediaEntry.Song(it) }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
    }

    private lateinit var library: Library
    private val engine = FakeEngine()

    private fun setup(providers: Map<Source, MusicProvider>): PlayerController {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-switch-" + System.nanoTime()).apply { mkdirs() }
        val settings = SettingsStore().apply { update { it.copy(autoplayRadio = false, crossfadeSec = 0) } }
        library = Library(settings)
        return runBlocking(main) { PlayerController(engine, providers, settings, library, scope) }
    }

    private fun waitLoaded(player: PlayerController, id: String) {
        val end = System.currentTimeMillis() + 4000
        while (!(runBlocking(main) { player.isLoaded } && player.state.value.current?.id == id) && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(id, player.state.value.current?.id)
        assertTrue(runBlocking(main) { player.isLoaded }, "$id not loaded")
    }

    private val nightcallYt = song("b", Source.YOUTUBE_MUSIC, "Nightcall", 257_000)
    private val nightcallSp = song("sp1", Source.SPOTIFY, "Nightcall", 258_000)

    private fun song(id: String, src: Source, title: String, ms: Long = 200_000) = Track(id, src, title, listOf(ArtistRef("Kavinsky")), durationMs = ms)

    @Test
    fun switchKeepsSpotIndexAndPlayState() {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-switch-" + System.nanoTime()).apply { mkdirs() }
        val settings = SettingsStore().apply { update { it.copy(autoplayRadio = false, crossfadeSec = 0) } }
        val library = Library(settings)
        val engine = FakeEngine()
        val sp = song("sp1", Source.SPOTIFY, "Nightcall", 258_000)
        val providers = mapOf<Source, MusicProvider>(
            Source.YOUTUBE_MUSIC to Catalog(Source.YOUTUBE_MUSIC, listOf(song("a", Source.YOUTUBE_MUSIC, "Intro"), song("b", Source.YOUTUBE_MUSIC, "Nightcall", 257_000))),
            Source.SPOTIFY to Catalog(Source.SPOTIFY, listOf(sp)),
        )
        val player = runBlocking(main) { PlayerController(engine, providers, settings, library, scope) }
        val q = listOf(song("a", Source.YOUTUBE_MUSIC, "Intro"), song("b", Source.YOUTUBE_MUSIC, "Nightcall", 257_000), song("c", Source.YOUTUBE_MUSIC, "Odd Look"))
        runBlocking(main) { player.play(q, 1) }
        val end = System.currentTimeMillis() + 3000
        while (!runBlocking(main) { player.isLoaded } && System.currentTimeMillis() < end) Thread.sleep(20)
        engine.pos = 61_000
        val historyBefore = library.state.value.history.size

        assertEquals(PlayerController.Switch.DONE, runBlocking(main) { player.switchSource(Source.SPOTIFY) })
        val end2 = System.currentTimeMillis() + 3000
        while (!runBlocking(main) { player.isLoaded } && System.currentTimeMillis() < end2) Thread.sleep(20)
        val s = player.state.value
        assertEquals(listOf("a", "sp1", "c"), s.queue.map { it.id })
        assertEquals(1, s.index)
        assertEquals(engine.loads.last(), FakeEngine.Load("sp1", 61_000, true))
        assertEquals(historyBefore, library.state.value.history.size)

        // nothing sure on SoundCloud-less setups and no match: stays put
        assertEquals(PlayerController.Switch.NOT_FOUND, runBlocking(main) { player.switchSource(Source.SOUNDCLOUD) })
        assertEquals("sp1", player.state.value.current?.id)
    }

    @Test
    fun switchWhileTheSongIsStillLoadingStillCountsThePlay() {
        val player = setup(mapOf(
            Source.YOUTUBE_MUSIC to Catalog(Source.YOUTUBE_MUSIC, listOf(nightcallYt), slow = mapOf("b" to 3_000)),
            Source.SPOTIFY to Catalog(Source.SPOTIFY, listOf(nightcallSp)),
        ))
        runBlocking(main) { player.play(listOf(nightcallYt)) }
        Thread.sleep(200)
        assertTrue(runBlocking(main) { player.isLoading })
        assertEquals(PlayerController.Switch.DONE, runBlocking(main) { player.switchSource(Source.SPOTIFY) })
        waitLoaded(player, "sp1")
        // the first copy never got going, so this one is the play
        assertEquals(listOf("sp1"), library.state.value.history.map { it.track.id })
        assertEquals(1, library.state.value.playCounts[nightcallSp.key])
    }

    @Test
    fun repeatOneAfterASwitchCountsEachLoop() {
        val player = setup(mapOf(
            Source.YOUTUBE_MUSIC to Catalog(Source.YOUTUBE_MUSIC, listOf(nightcallYt)),
            Source.SPOTIFY to Catalog(Source.SPOTIFY, listOf(nightcallSp)),
        ))
        runBlocking(main) { player.play(listOf(nightcallYt)) }
        waitLoaded(player, "b")
        assertEquals(1, library.state.value.playCounts[nightcallYt.key])
        assertEquals(PlayerController.Switch.DONE, runBlocking(main) { player.switchSource(Source.SPOTIFY) })
        waitLoaded(player, "sp1")
        // the switch itself isn't a new play
        assertEquals(null, library.state.value.playCounts[nightcallSp.key])
        runBlocking(main) { player.setRepeat(RepeatMode.ONE) }
        val loads = engine.loads.size
        engine.finish()
        val end = System.currentTimeMillis() + 3000
        while (engine.loads.size == loads && System.currentTimeMillis() < end) Thread.sleep(20)
        waitLoaded(player, "sp1")
        assertEquals(1, library.state.value.playCounts[nightcallSp.key])
        assertEquals(1, library.state.value.playCounts[nightcallYt.key])
    }

    @Test
    fun previewOnlyCopyIsRefused() {
        val apple = song("am1", Source.APPLE_MUSIC, "Nightcall", 258_000)
        val player = setup(mapOf(
            Source.YOUTUBE_MUSIC to Catalog(Source.YOUTUBE_MUSIC, listOf(nightcallYt)),
            Source.APPLE_MUSIC to PreviewOnly(listOf(apple)),
        ))
        runBlocking(main) { player.play(listOf(nightcallYt)) }
        waitLoaded(player, "b")
        engine.pos = 61_000
        val loads = engine.loads.size
        assertEquals(PlayerController.Switch.PREVIEW_ONLY, runBlocking(main) { player.switchSource(Source.APPLE_MUSIC) })
        Thread.sleep(200)
        // still the full song, from where it was
        assertEquals("b", player.state.value.current?.id)
        assertEquals(loads, engine.loads.size)
    }
}
