package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.data.Library
import app.nocturne.data.NetErrors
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

// same simple names as NewPipe's, which common code matches by name
private class SoundCloudGoPlusContentException : Exception("This track is a SoundCloud Go+ track")
private class SignInConfirmNotBotException : Exception("LOGIN_REQUIRED: Sign in to confirm you’re not a bot")
private class AgeRestrictedContentException : Exception("This age-restricted video cannot be watched anonymously")

private class Catalog(override val source: Source, val songs: List<Track> = emptyList(), val broken: Throwable? = null) : MusicProvider {
    val searches = CopyOnWriteArrayList<String>()
    val streams = CopyOnWriteArrayList<String>()
    override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> { searches += query; return songs.map { MediaEntry.Song(it) } }
    override suspend fun collection(ref: CollectionRef): CollectionPage = error("not here")
    override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality): ResolvedStream {
        streams += track.id
        broken?.let { throw it }
        return ResolvedStream("https://${source.name}/${track.id}")
    }
}

class PlaybackFallbackTest {
    private val main = Executors.newSingleThreadExecutor { Thread(it, "test-main") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val engine = FakeEngine()
    private lateinit var player: PlayerController

    @AfterTest fun tearDown() { scope.cancel(); main.close() }

    private fun song(id: String, src: Source, title: String = "Blinding Lights", artist: String = "The Weeknd") =
        Track(id, src, title, listOf(ArtistRef(artist)), durationMs = 200_000)

    private fun setup(providers: Map<Source, MusicProvider>, enabled: Set<Source> = setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD, Source.APPLE_MUSIC)) {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-fallback-" + System.nanoTime()).apply { mkdirs() }
        val settings = SettingsStore()
        settings.update { it.copy(autoplayRadio = false, crossfadeSec = 0, enabledSources = enabled) }
        player = runBlocking(main) { PlayerController(engine, providers, settings, Library(settings), scope) }
    }

    private fun waitFor(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 4000
        while (System.currentTimeMillis() < end) { if (runBlocking(main) { cond() }) return; Thread.sleep(20) }
        fail("timed out: $what (error=${player.state.value.error}, loads=${engine.loads})")
    }

    @Test fun goPlusTrackPlaysFromYouTubeMusicWithANotice() {
        val sc = Catalog(Source.SOUNDCLOUD, broken = SoundCloudGoPlusContentException())
        val yt = Catalog(Source.YOUTUBE_MUSIC, listOf(song("yt1", Source.YOUTUBE_MUSIC)))
        val apple = Catalog(Source.APPLE_MUSIC, listOf(song("am1", Source.APPLE_MUSIC)))
        setup(mapOf(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt, Source.APPLE_MUSIC to apple))
        runBlocking(main) { player.play(listOf(song("sc1", Source.SOUNDCLOUD))) }
        waitFor("fallback loaded") { engine.loads.any { it.id == "sc1" } }
        assertEquals(listOf("yt1"), yt.streams)
        assertEquals("Played from YouTube Music instead", player.state.value.error)
        // preview catalogs are never asked
        assertTrue(apple.searches.isEmpty() && apple.streams.isEmpty())
    }

    @Test fun botCheckNeverRetriesYouTubeAndExplainsIt() {
        val yt = Catalog(Source.YOUTUBE_MUSIC, listOf(song("yt2", Source.YOUTUBE_MUSIC)), broken = SignInConfirmNotBotException())
        val sc = Catalog(Source.SOUNDCLOUD, listOf(song("sc2", Source.SOUNDCLOUD)))
        setup(mapOf(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt))
        runBlocking(main) { player.play(listOf(song("yt1", Source.YOUTUBE_MUSIC))) }
        waitFor("fallback loaded") { engine.loads.any { it.id == "yt1" } }
        assertTrue(yt.searches.isEmpty(), "no other YouTube try after a bot check")
        assertEquals(listOf("sc2"), sc.streams)
        val notice = player.state.value.error.orEmpty()
        assertTrue(notice.startsWith("YouTube is temporarily limiting this network"), notice)
        assertTrue(notice.endsWith("Played from SoundCloud instead"), notice)
    }

    @Test fun onlyAConfidentMatchStandsIn() {
        val sc = Catalog(Source.SOUNDCLOUD, broken = SoundCloudGoPlusContentException())
        // same title, someone else's song: not good enough
        val yt = Catalog(Source.YOUTUBE_MUSIC, listOf(song("cover", Source.YOUTUBE_MUSIC, artist = "Random Covers Band")))
        setup(mapOf(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt))
        runBlocking(main) { player.play(listOf(song("sc1", Source.SOUNDCLOUD))) }
        waitFor("gave up") { player.state.value.error?.startsWith("Can't play") == true }
        assertTrue(yt.streams.isEmpty())
        assertFalse(engine.loads.any { it.id == "sc1" })
    }

    @Test fun whereToLook() {
        val all = setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD, Source.APPLE_MUSIC, Source.DEEZER, Source.SPOTIFY)
        val plain = IllegalStateException("removed")
        assertEquals(listOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD), PlaybackFallback.sources(Source.SOUNDCLOUD, SoundCloudGoPlusContentException(), all))
        assertEquals(listOf(Source.SOUNDCLOUD), PlaybackFallback.sources(Source.YOUTUBE_MUSIC, SignInConfirmNotBotException(), all))
        assertEquals(listOf(Source.SOUNDCLOUD), PlaybackFallback.sources(Source.YOUTUBE_MUSIC, AgeRestrictedContentException(), all))
        assertEquals(listOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD), PlaybackFallback.sources(Source.SPOTIFY, plain, all))
        assertEquals(listOf(Source.YOUTUBE_MUSIC), PlaybackFallback.sources(Source.SOUNDCLOUD, plain, setOf(Source.YOUTUBE_MUSIC)))
        // radio, podcasts and files have nothing to stand in for them
        assertTrue(PlaybackFallback.sources(Source.LOCAL, plain, all).isEmpty())
        // Spotify songs come from YouTube Music anyway: only SoundCloud standing in is news
        assertFalse(PlaybackFallback.standsIn(Source.SPOTIFY, Source.YOUTUBE_MUSIC))
        assertTrue(PlaybackFallback.standsIn(Source.SPOTIFY, Source.SOUNDCLOUD))
        assertTrue(PlaybackFallback.standsIn(Source.SOUNDCLOUD, Source.YOUTUBE_MUSIC))
        assertFalse(PlaybackFallback.standsIn(Source.YOUTUBE_MUSIC, Source.YOUTUBE_MUSIC))
    }

    @Test fun botCheckReadsClearly() {
        val e = RuntimeException("extraction failed", IllegalStateException("LOGIN_REQUIRED Sign in to confirm you're not a bot"))
        assertTrue(NetErrors.botCheck(e))
        assertTrue(NetErrors.message(e).startsWith("YouTube is temporarily limiting this network"))
        assertFalse(NetErrors.botCheck(IllegalStateException("Video unavailable")))
    }

    @Test fun bufferedPercentStaysInRange() {
        val unset = Long.MIN_VALUE + 1 // Media3's C.TIME_UNSET
        assertEquals(0, bufferedPercent(-6_655_581_960_620, 200_000))
        assertEquals(0, bufferedPercent(5_000, unset))
        assertEquals(0, bufferedPercent(5_000, 0))
        assertEquals(100, bufferedPercent(Long.MAX_VALUE, 1))
        assertEquals(50, bufferedPercent(100_000, 200_000))
    }
}
