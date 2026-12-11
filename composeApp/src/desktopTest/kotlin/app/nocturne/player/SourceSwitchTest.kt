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
import kotlinx.coroutines.runBlocking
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

    private class Catalog(override val source: Source, val songs: List<Track>) : MusicProvider {
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> =
            songs.filter { query.lowercase().contains(it.title.lowercase()) }.map { MediaEntry.Song(it) }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
        override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality) = ResolvedStream("https://fake/${track.id}")
    }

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

        assertTrue(runBlocking(main) { player.switchSource(Source.SPOTIFY) })
        val end2 = System.currentTimeMillis() + 3000
        while (!runBlocking(main) { player.isLoaded } && System.currentTimeMillis() < end2) Thread.sleep(20)
        val s = player.state.value
        assertEquals(listOf("a", "sp1", "c"), s.queue.map { it.id })
        assertEquals(1, s.index)
        assertEquals(engine.loads.last(), FakeEngine.Load("sp1", 61_000, true))
        assertEquals(historyBefore, library.state.value.history.size)

        // nothing sure on SoundCloud-less setups and no match: stays put
        assertFalse(runBlocking(main) { player.switchSource(Source.SOUNDCLOUD) })
        assertEquals("sp1", player.state.value.current?.id)
    }
}
