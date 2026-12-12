package app.nocturne.player

import app.nocturne.AppDirs
import app.nocturne.data.Library
import app.nocturne.data.SettingsStore
import app.nocturne.model.ArtistRef
import app.nocturne.model.AudioQuality
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.InnerTube
import app.nocturne.source.MusicProvider
import app.nocturne.source.SoundCloudMedia
import app.nocturne.source.SourceUnavailableException
import app.nocturne.source.StreamAgent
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

private class Shop(
    override val source: Source,
    val songs: List<Track> = emptyList(),
    val broken: Throwable? = null,
    val make: (Track, AudioQuality) -> ResolvedStream = { t, q -> ResolvedStream("https://${source.name}/${t.id}?q=$q") },
) : MusicProvider {
    val searches = CopyOnWriteArrayList<String>()
    /** "id:quality" per stream call. */
    val streams = CopyOnWriteArrayList<String>()
    override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> { searches += query; return songs.map { MediaEntry.Song(it) } }
    override suspend fun collection(ref: CollectionRef): CollectionPage = error("not here")
    override suspend fun stream(track: Track, quality: AudioQuality): ResolvedStream {
        streams += "${track.id}:$quality"
        broken?.let { throw it }
        return make(track, quality)
    }
}

class PlaybackRecoveryTest {
    private val main = Executors.newSingleThreadExecutor { Thread(it, "test-main") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val engine = FakeEngine()
    private lateinit var player: PlayerController

    @AfterTest fun tearDown() { scope.cancel(); main.close() }

    private fun song(id: String, src: Source, title: String = "Blinding Lights", artist: String = "The Weeknd") =
        Track(id, src, title, listOf(ArtistRef(artist)), durationMs = 200_000)

    private fun setup(providers: Map<Source, MusicProvider>) {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-recovery-" + System.nanoTime()).apply { mkdirs() }
        val settings = SettingsStore()
        settings.update { it.copy(autoplayRadio = false, crossfadeSec = 0, enabledSources = setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD), audioQuality = AudioQuality.NORMAL) }
        player = runBlocking(main) { PlayerController(engine, providers, settings, Library(settings), scope) }
    }

    private fun waitFor(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 4000
        while (System.currentTimeMillis() < end) { if (runBlocking(main) { cond() }) return; Thread.sleep(20) }
        fail("timed out: $what (error=${player.state.value.error}, loads=${engine.loads})")
    }

    private fun vlcFails() = engine.l.onError(IllegalStateException("VLC could not play this stream"))

    @Test fun engineErrorGetsAFreshLinkThenAnotherFormatThenAnotherService() {
        val yt = Shop(Source.YOUTUBE_MUSIC)
        val sc = Shop(Source.SOUNDCLOUD, listOf(song("sc9", Source.SOUNDCLOUD)))
        setup(mapOf(Source.YOUTUBE_MUSIC to yt, Source.SOUNDCLOUD to sc))
        runBlocking(main) { player.play(listOf(song("yt1", Source.YOUTUBE_MUSIC), song("next", Source.YOUTUBE_MUSIC, "Other"))) }
        waitFor("loaded") { engine.loads.size == 1 }
        engine.pos = 1_000
        vlcFails()
        waitFor("fresh link") { engine.loads.size == 2 }
        // not the cached link: the provider was asked again, same quality, and it resumes where it was
        assertEquals(2, yt.streams.count { it == "yt1:NORMAL" })
        assertEquals(1_000, engine.loads.last().startMs)
        vlcFails()
        waitFor("other format") { engine.loads.size == 3 }
        assertTrue("yt1:HIGH" in yt.streams, yt.streams.toString())
        vlcFails()
        waitFor("other service") { engine.loads.size == 4 }
        assertEquals(listOf("sc9:NORMAL"), sc.streams)
        assertEquals("yt1", engine.loads.last().id)
        assertEquals("Played from SoundCloud instead", player.state.value.error)
    }

    @Test fun anExpiredCachedLinkIsNotHandedToThePlayer() {
        // googlevideo says when its link dies; this one is almost gone
        val yt = Shop(Source.YOUTUBE_MUSIC) { t, _ -> ResolvedStream("https://rr1.googlevideo.com/videoplayback?id=${t.id}&expire=${System.currentTimeMillis() / 1000 + 30}") }
        setup(mapOf(Source.YOUTUBE_MUSIC to yt))
        runBlocking(main) { player.play(listOf(song("yt1", Source.YOUTUBE_MUSIC))) }
        waitFor("loaded") { engine.loads.size == 1 }
        runBlocking(main) { player.play(listOf(song("yt1", Source.YOUTUBE_MUSIC))) }
        waitFor("loaded again") { engine.loads.size == 2 }
        assertEquals(2, yt.streams.size)
    }

    @Test fun encryptedOnlySoundCloudTrackPlaysFromYouTubeMusic() {
        val sc = Shop(Source.SOUNDCLOUD, broken = SourceUnavailableException("No audio stream available (SoundCloud only has an encrypted stream)"))
        val yt = Shop(Source.YOUTUBE_MUSIC, listOf(song("yt1", Source.YOUTUBE_MUSIC)))
        setup(mapOf(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt))
        runBlocking(main) { player.play(listOf(song("sc1", Source.SOUNDCLOUD))) }
        waitFor("fallback loaded") { engine.loads.any { it.id == "sc1" } }
        assertEquals(listOf("yt1:NORMAL"), yt.streams)
        assertEquals("Played from YouTube Music instead", player.state.value.error)
    }

    @Test fun anUploadTitledArtistDashSongFindsTheRealSong() {
        // the uploader isn't the artist: "Justin Bieber - Ghost" by some fan account
        val upload = Track("sc1", Source.SOUNDCLOUD, "Justin Bieber - Ghost", listOf(ArtistRef("bieber vault")), durationMs = 153_000)
        val sc = Shop(Source.SOUNDCLOUD, broken = SourceUnavailableException("No audio stream available"))
        val yt = Shop(Source.YOUTUBE_MUSIC, listOf(Track("yt1", Source.YOUTUBE_MUSIC, "Ghost", listOf(ArtistRef("Justin Bieber")), durationMs = 153_000)))
        setup(mapOf(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt))
        runBlocking(main) { player.play(listOf(upload)) }
        waitFor("fallback loaded") { engine.loads.any { it.id == "sc1" } }
        assertEquals(listOf("yt1:NORMAL"), yt.streams)
    }

    @Test fun aSoundCloudPreviewIsReplacedByTheFullSong() {
        val sc = Shop(Source.SOUNDCLOUD) { t, _ -> ResolvedStream("https://cf-preview-media.sndcdn.com/preview/0/30/${t.id}.mp3", preview = true) }
        val yt = Shop(Source.YOUTUBE_MUSIC, listOf(song("yt1", Source.YOUTUBE_MUSIC)))
        setup(mapOf(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt))
        runBlocking(main) { player.play(listOf(song("sc1", Source.SOUNDCLOUD))) }
        waitFor("full song loaded") { engine.loads.any { it.id == "sc1" } }
        assertEquals(listOf("yt1:NORMAL"), yt.streams)
        assertEquals("Played from YouTube Music instead", player.state.value.error)
    }

    @Test fun recoverySteps() {
        val r = Recovery()
        assertEquals(Recover.FRESH, r.next(0))
        assertEquals(Recover.OTHER_FORMAT, r.next(500))
        assertEquals(Recover.OTHER_SOURCE, r.next(500))
        assertEquals(Recover.GIVE_UP, r.next(500))
        assertEquals(Recover.GIVE_UP, r.next(600))
        // half a minute of fine playback since the last try: start over
        assertEquals(Recover.FRESH, r.next(40_000))
        r.reset()
        assertEquals(Recover.FRESH, r.next(0))
        assertNotEquals(AudioQuality.NORMAL, Recovery.otherQuality(AudioQuality.NORMAL))
        assertNotEquals(AudioQuality.HIGH, Recovery.otherQuality(AudioQuality.HIGH))
    }

    @Test fun linksDieWhenTheySay() {
        val now = 1_800_000_000_000L
        val ttl = 3 * 60 * 60 * 1000L
        val yt = "https://rr3---sn-x.googlevideo.com/videoplayback?expire=${now / 1000 + 3600}&itag=251"
        assertEquals(now + 3_600_000, StreamExpiry.expiresAt(yt))
        assertEquals(now + 3_600_000 - StreamExpiry.MARGIN_MS, StreamExpiry.validUntil("YOUTUBE_MUSIC:a:NORMAL", yt, now, ttl))
        // CloudFront custom policy (SoundCloud's CDN), base64 with - _ ~
        val policy = java.util.Base64.getEncoder().encodeToString("""{"Statement":[{"Resource":"*","Condition":{"DateLessThan":{"AWS:EpochTime":${now / 1000 + 600}}}}]}""".toByteArray())
            .replace('+', '-').replace('=', '_').replace('/', '~')
        val sc = "https://cf-hls-media.sndcdn.com/playlist/x.m3u8?Policy=$policy&Signature=abc&Key-Pair-Id=K"
        assertEquals(now + 600_000, StreamExpiry.expiresAt(sc))
        // SoundCloud without a date: minutes, not the full TTL
        assertEquals(now + StreamExpiry.SOUNDCLOUD_MS, StreamExpiry.validUntil("SOUNDCLOUD:1:NORMAL", "https://cf-media.sndcdn.com/a.mp3", now, ttl))
        assertEquals(now + ttl, StreamExpiry.validUntil("YOUTUBE_MUSIC:a:NORMAL", "https://example.com/a.mp3", now, ttl))
        assertEquals(now + ttl, StreamExpiry.validUntil("LOCAL:a:NORMAL", "/music/a.mp3", now, ttl))
        assertNull(StreamExpiry.expiresAt("https://example.com/a.mp3?Policy=garbage"))
    }

    @Test fun soundCloudOffers() {
        fun tc(protocol: String, snipped: Boolean = false) = mapOf("url" to "u", "snipped" to snipped, "format" to mapOf("protocol" to protocol))
        fun track(vararg t: Map<String, Any>, duration: Long = 200_000, full: Long = 200_000) =
            mapOf("duration" to duration, "full_duration" to full, "media" to mapOf("transcodings" to t.toList()))
        val drm = SoundCloudMedia.of(track(tc("ctr-encrypted-hls"), tc("cbc-encrypted-hls")))
        assertTrue(drm.encryptedOnly)
        val open = SoundCloudMedia.of(track(tc("ctr-encrypted-hls"), tc("hls")))
        assertFalse(open.encryptedOnly)
        assertFalse(open.previewOnly)
        assertTrue(SoundCloudMedia.of(track(tc("hls", snipped = true), tc("progressive", snipped = true))).previewOnly)
        assertTrue(SoundCloudMedia.of(track(tc("hls"), duration = 30_000, full = 200_000)).previewOnly)
        assertFalse(SoundCloudMedia.of(track()).encryptedOnly)
    }

    @Test fun youTubeLinksAreFetchedAsTheClientThatGotThem() {
        val vision = "https://rr1---sn-x.googlevideo.com/videoplayback?expire=1&ei=x&ip=1&id=o-1&itag=251&source=youtube&c=VISIONOS&cver=0.1"
        assertNotEquals(InnerTube.USER_AGENT, StreamAgent.forUrl(vision))
        assertEquals(InnerTube.USER_AGENT, StreamAgent.forUrl("https://cf-media.sndcdn.com/a.mp3"))
        assertEquals(InnerTube.USER_AGENT, StreamAgent.forUrl("https://rr1---sn-x.googlevideo.com/videoplayback?itag=251&c=WEB_REMIX"))
    }

    @Test fun soundCloudTitleGuesses() {
        val upload = Track("1", Source.SOUNDCLOUD, "Justin Bieber - Ghost (demo)", listOf(ArtistRef("vault")))
        assertEquals(listOf("Justin Bieber - Ghost (demo)" to listOf("vault"), "Ghost (demo)" to listOf("Justin Bieber")), PlaybackFallback.guesses(upload))
        val yt = Track("2", Source.YOUTUBE_MUSIC, "A - B", listOf(ArtistRef("x")))
        assertEquals(1, PlaybackFallback.guesses(yt).size)
        assertTrue(PlaybackFallback.fullSong(Source.SOUNDCLOUD))
        assertFalse(PlaybackFallback.fullSong(Source.APPLE_MUSIC))
    }
}
