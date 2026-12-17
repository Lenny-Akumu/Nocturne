package app.nocturne.player

import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.InnerTube
import app.nocturne.source.MusicProvider
import app.nocturne.source.PreviewCatalog
import app.nocturne.source.YouTubeMusicProvider
import app.nocturne.source.createNewPipeBackend
import io.ktor.client.HttpClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RadioMixTest {
    private fun tr(src: Source, title: String, artist: String = "Artist $title", ms: Long = 200_000) =
        Track("${src.name.take(2)}-$title", src, title, listOf(ArtistRef(artist)), durationMs = ms)

    private fun list(src: Source, n: Int, prefix: String) = (1..n).map { tr(src, "$prefix$it") }

    @Test
    fun aboutSeventyPercentFromTheSeedService() {
        val out = RadioMix.mix(
            Source.SPOTIFY,
            mapOf(
                Source.SPOTIFY to list(Source.SPOTIFY, 30, "s"),
                Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 30, "y"),
                Source.SOUNDCLOUD to list(Source.SOUNDCLOUD, 30, "c"),
            ),
            limit = 20,
        )
        assertEquals(20, out.size)
        assertEquals(14, out.count { it.source == Source.SPOTIFY })
        assertEquals(Source.SPOTIFY, out.first().source)
        // the rest alternates between the other services
        val others = out.filter { it.source != Source.SPOTIFY }.map { it.source }
        assertEquals(3, others.count { it == Source.YOUTUBE_MUSIC })
        assertEquals(3, others.count { it == Source.SOUNDCLOUD })
        // spread out: never two picks from other services back to back
        out.zipWithNext().forEach { (a, b) -> assertTrue(a.source == Source.SPOTIFY || b.source == Source.SPOTIFY, "two others in a row: $out") }
        // order within each service is kept
        assertEquals(list(Source.SPOTIFY, 14, "s").map { it.key }, out.filter { it.source == Source.SPOTIFY }.map { it.key })
    }

    @Test
    fun sameSongOnTwoServicesCountsOnce() {
        val spotify = listOf(tr(Source.SPOTIFY, "Nightcall", "Kavinsky"), tr(Source.SPOTIFY, "Strobe", "deadmau5"))
        val youtube = listOf(
            Track("y1", Source.YOUTUBE_MUSIC, "Nightcall (feat. Lovefoxxx)", listOf(ArtistRef("Kavinsky - Topic"))),
            tr(Source.YOUTUBE_MUSIC, "Teardrop", "Massive Attack"),
            Track("y3", Source.YOUTUBE_MUSIC, "STROBE", listOf(ArtistRef("Deadmau5"))),
        )
        val out = RadioMix.mix(Source.SPOTIFY, mapOf(Source.SPOTIFY to spotify, Source.YOUTUBE_MUSIC to youtube))
        assertEquals(listOf("Nightcall", "Teardrop", "Strobe"), out.map { it.title })
        assertEquals(listOf(Source.SPOTIFY, Source.YOUTUBE_MUSIC, Source.SPOTIFY), out.map { it.source })
    }

    @Test
    fun songsAlreadyQueuedAreSkipped() {
        val queued = tr(Source.YOUTUBE_MUSIC, "Midnight City", "M83")
        val out = RadioMix.mix(
            Source.YOUTUBE_MUSIC,
            mapOf(Source.YOUTUBE_MUSIC to listOf(queued, tr(Source.YOUTUBE_MUSIC, "a")), Source.SPOTIFY to listOf(tr(Source.SPOTIFY, "Midnight City", "M83"))),
            exclude = setOf(RadioMix.songKey(queued)),
        )
        assertEquals(listOf("a"), out.map { it.title })
    }

    @Test
    fun othersNeverOutnumberTheirShare() {
        // nothing of the seed's: none unless asked to fill
        assertTrue(RadioMix.mix(Source.SPOTIFY, mapOf(Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 5, "y"))).isEmpty())
        assertEquals(5, RadioMix.mix(Source.SPOTIFY, mapOf(Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 5, "y")), fill = true).size)
        // 4 Spotify songs take 2 others along, not the 6 left over
        val out = RadioMix.mix(Source.SPOTIFY, mapOf(Source.SPOTIFY to list(Source.SPOTIFY, 4, "s"), Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 6, "y")))
        assertEquals(4, out.count { it.source == Source.SPOTIFY })
        assertEquals(2, out.count { it.source == Source.YOUTUBE_MUSIC })
        assertEquals(3, RadioMix.othersFor(7))
    }

    @Test
    fun spreadSlotsOthersBetweenTheSeedsSongsWithoutMovingThem() {
        val upcoming = list(Source.SPOTIFY, 7, "s")
        val (out, placed) = RadioMix.spread(Source.SPOTIFY, upcoming, mapOf(Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 10, "y"), Source.SOUNDCLOUD to list(Source.SOUNDCLOUD, 10, "c")))
        assertEquals(3, placed.size)
        assertEquals(10, out.size)
        assertEquals(upcoming.first().key, out.first().key)
        assertEquals(upcoming.map { it.key }, out.filter { it.source == Source.SPOTIFY }.map { it.key })
        assertEquals(setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD), placed.map { it.source }.toSet())
        out.zipWithNext().forEach { (a, b) -> assertTrue(a.source == Source.SPOTIFY || b.source == Source.SPOTIFY, "two others in a row: $out") }
        // already at its share: nothing more goes in
        val (again, none) = RadioMix.spread(Source.SPOTIFY, out, mapOf(Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 20, "z")))
        assertEquals(out, again)
        assertTrue(none.isEmpty())
    }

    @Test
    fun oneSideRunningOutFillsFromTheOther() {
        val onlySeed = RadioMix.mix(Source.SPOTIFY, mapOf(Source.SPOTIFY to list(Source.SPOTIFY, 5, "s"), Source.SOUNDCLOUD to emptyList()))
        assertEquals(list(Source.SPOTIFY, 5, "s").map { it.key }, onlySeed.map { it.key })
        assertTrue(RadioMix.mix(Source.SPOTIFY, emptyMap()).isEmpty())
    }

    @Test
    fun remixIsNotTheOriginal() {
        val a = tr(Source.SPOTIFY, "Blinding Lights", "The Weeknd")
        val b = tr(Source.YOUTUBE_MUSIC, "Blinding Lights (Remix)", "The Weeknd")
        assertTrue(RadioMix.songKey(a) != RadioMix.songKey(b))
    }

    // ---- matching and gathering, with fake services ----

    private class Fake(
        override val source: Source,
        val catalog: List<Track>,
        val searchDelay: (String) -> Long = { 0 },
        val relatedDelay: Long = 0,
        val rel: (Track) -> List<Track> = { emptyList() },
    ) : MusicProvider {
        val searches = java.util.concurrent.atomic.AtomicInteger()
        val relatedCalls = java.util.concurrent.atomic.AtomicInteger()
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> {
            searches.incrementAndGet()
            delay(searchDelay(query))
            val q = query.lowercase()
            return catalog.filter { q.contains(it.title.lowercase()) }.map { MediaEntry.Song(it) }
        }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
        override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality) = ResolvedStream("x")
        override suspend fun related(track: Track): List<Track> { relatedCalls.incrementAndGet(); delay(relatedDelay); return rel(track) }
    }

    // like Apple Music / Deezer: a catalog that only streams previews
    private class FakePreview(override val source: Source, youtube: YouTubeMusicProvider) : PreviewCatalog(youtube) {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        override suspend fun previewUrl(track: Track) = "https://example.invalid/p.mp3"
        override suspend fun findMatch(track: Track, isrc: String?): Track? { calls.incrementAndGet(); return null }
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> { calls.incrementAndGet(); return listOf(MediaEntry.Song(Track("p", source, query))) }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
        override suspend fun related(track: Track): List<Track> { calls.incrementAndGet(); return listOf(Track("p2", source, "Preview song")) }
    }

    private fun gather(providers: Map<Source, MusicProvider>, enabled: Set<Source>, mapMs: Long = RadioGather.MAP_MS, otherMs: Long = RadioGather.OTHER_MS) =
        RadioGather(providers, { enabled }, TrackMatcher { providers[it] }, otherMs = otherMs, mapMs = mapMs)

    private fun own(parts: List<RadioPart>) = parts.flatMap { it.own }
    private fun others(parts: List<RadioPart>) = parts.flatMap { it.others.values.flatten() }

    @Test
    fun matcherNeedsTitleArtistAndLength() = runBlocking {
        val cat = listOf(
            tr(Source.SOUNDCLOUD, "Teardrop", "Someone Else"),
            tr(Source.SOUNDCLOUD, "Teardrop", "Massive Attack", ms = 330_000).copy(id = "sc2"),
        )
        val sc = Fake(Source.SOUNDCLOUD, cat)
        val m = TrackMatcher { if (it == Source.SOUNDCLOUD) sc else null }
        val seed = tr(Source.SPOTIFY, "Teardrop", "Massive Attack", ms = 331_000)
        assertEquals(cat[1].key, m.find(Source.SOUNDCLOUD, seed)?.key)
        // far off in length: no match
        assertNull(m.find(Source.SOUNDCLOUD, tr(Source.SPOTIFY, "Teardrop", "Massive Attack", ms = 120_000).copy(id = "other")))
        // cached
        m.find(Source.SOUNDCLOUD, seed)
        assertEquals(2, sc.searches.get())
    }

    @Test
    fun cancelledLookupIsNotAMiss() = runBlocking {
        val hit = tr(Source.SOUNDCLOUD, "Teardrop", "Massive Attack")
        var slow = true
        val sc = Fake(Source.SOUNDCLOUD, listOf(hit), searchDelay = { if (slow) 5_000 else 0 })
        val m = TrackMatcher { sc }
        val seed = tr(Source.SPOTIFY, "Teardrop", "Massive Attack")
        var threw = false
        var answered = false
        val job = launch {
            try { m.find(Source.SOUNDCLOUD, seed); answered = true } catch (e: kotlinx.coroutines.CancellationException) { threw = true; throw e }
        }
        delay(100)
        job.cancel()
        job.join()
        // the cancel goes through instead of coming back as "no match"
        assertTrue(threw)
        assertFalse(answered)
        // not remembered as "none": the next try finds it
        slow = false
        assertEquals(hit.key, m.find(Source.SOUNDCLOUD, seed)?.key)
    }

    @Test
    fun spotifyRadioBorrowedFromYouTubeIsMappedBack() = runBlocking {
        val ytRadio = (1..6).map { tr(Source.YOUTUBE_MUSIC, "song$it") }
        val spCatalog = (1..4).map { tr(Source.SPOTIFY, "song$it") }
        val spotify = Fake(Source.SPOTIFY, spCatalog) { ytRadio } // like SpotifyProvider: YouTube's radio
        val youtube = Fake(Source.YOUTUBE_MUSIC, emptyList())
        val providers = mapOf<Source, MusicProvider>(Source.SPOTIFY to spotify, Source.YOUTUBE_MUSIC to youtube)
        val parts = gather(providers, setOf(Source.SPOTIFY, Source.YOUTUBE_MUSIC)).gatherAll(tr(Source.SPOTIFY, "seed"))
        assertEquals(spCatalog.map { it.key }, own(parts).map { it.key })
        assertEquals(listOf("song5", "song6"), others(parts).map { it.title })
        // YouTube's own radio was already there: no second search + radio for it
        assertEquals(0, youtube.relatedCalls.get())
        assertEquals(0, youtube.searches.get())
        assertTrue(parts.all { it.fallback.isEmpty() })
        val out = RadioMix.mix(Source.SPOTIFY, mapOf(Source.SPOTIFY to own(parts), Source.YOUTUBE_MUSIC to others(parts)))
        assertEquals(4, out.count { it.source == Source.SPOTIFY })
        assertEquals(2, out.count { it.source == Source.YOUTUBE_MUSIC })
    }

    @Test
    fun tracksAreFiledByTheirRealSourceAndPreviewCatalogsLeftOut() = runBlocking {
        val yt = YouTubeMusicProvider(InnerTube(HttpClient(), { "en" to "US" }), createNewPipeBackend())
        val apple = FakePreview(Source.APPLE_MUSIC, yt)
        val deezer = FakePreview(Source.DEEZER, yt)
        // SoundCloud's "radio" hands back a YouTube song too
        val scSeed = tr(Source.SOUNDCLOUD, "seed")
        val sc = Fake(Source.SOUNDCLOUD, listOf(scSeed)) { listOf(tr(Source.SOUNDCLOUD, "c1"), tr(Source.YOUTUBE_MUSIC, "y-from-sc")) }
        val youtube = Fake(Source.YOUTUBE_MUSIC, emptyList()) { (1..8).map { tr(Source.YOUTUBE_MUSIC, "y$it") } }
        val providers = mapOf<Source, MusicProvider>(Source.YOUTUBE_MUSIC to youtube, Source.SOUNDCLOUD to sc, Source.APPLE_MUSIC to apple, Source.DEEZER to deezer)
        val parts = gather(providers, providers.keys).gatherAll(tr(Source.YOUTUBE_MUSIC, "seed"))
        assertEquals((1..8).map { "y$it" }, own(parts).filter { it.title.startsWith("y") && it.title != "y-from-sc" }.map { it.title })
        parts.forEach { p -> p.others.forEach { (s, l) -> assertTrue(l.all { it.source == s }, "filed under $s: $l") } }
        assertEquals(setOf(Source.SOUNDCLOUD), parts.flatMap { it.others.keys }.toSet())
        // the YouTube song in SoundCloud's answer counts as the seed's own
        assertTrue(own(parts).any { it.title == "y-from-sc" })
        // no calls at all to the preview-only catalogs, and none of their songs
        assertEquals(0, apple.calls.get())
        assertEquals(0, deezer.calls.get())
        assertTrue((own(parts) + others(parts)).none { it.source == Source.APPLE_MUSIC || it.source == Source.DEEZER })
    }

    @Test
    fun withOnlySpotifyEnabledTheLeftoverYouTubeSongsStayOut() = runBlocking {
        val ytRadio = (1..9).map { tr(Source.YOUTUBE_MUSIC, "song$it") }
        val spCatalog = (1..4).map { tr(Source.SPOTIFY, "song$it") }
        val spotify = Fake(Source.SPOTIFY, spCatalog) { ytRadio }
        val youtube = Fake(Source.YOUTUBE_MUSIC, emptyList())
        val providers = mapOf<Source, MusicProvider>(Source.SPOTIFY to spotify, Source.YOUTUBE_MUSIC to youtube)
        val parts = gather(providers, setOf(Source.SPOTIFY)).gatherAll(tr(Source.SPOTIFY, "seed"))
        assertEquals(4, own(parts).size)
        assertTrue(others(parts).isEmpty())
        assertTrue(parts.all { it.fallback.isEmpty() })
        assertEquals(0, youtube.relatedCalls.get())
    }

    @Test
    fun seedServiceWithNothingFallsBackRatherThanStayingEmpty() = runBlocking {
        // only Spotify on, its radio borrowed from YouTube and nothing maps back: YouTube's songs, better than silence
        val ytRadio = (1..5).map { tr(Source.YOUTUBE_MUSIC, "song$it") }
        val spotify = Fake(Source.SPOTIFY, emptyList()) { ytRadio }
        val providers = mapOf<Source, MusicProvider>(Source.SPOTIFY to spotify, Source.YOUTUBE_MUSIC to Fake(Source.YOUTUBE_MUSIC, emptyList()))
        val parts = gather(providers, setOf(Source.SPOTIFY)).gatherAll(tr(Source.SPOTIFY, "seed"))
        assertTrue(own(parts).isEmpty())
        assertEquals(ytRadio.map { it.key }, parts.last().fallback.map { it.key })

        // no radio at all on the seed's service: an enabled service's comes first
        val seed = tr(Source.SOUNDCLOUD, "Teardrop", "Massive Attack")
        val sc = Fake(Source.SOUNDCLOUD, emptyList())
        val yt = Fake(Source.YOUTUBE_MUSIC, listOf(tr(Source.YOUTUBE_MUSIC, "Teardrop", "Massive Attack"))) { (1..3).map { tr(Source.YOUTUBE_MUSIC, "y$it") } }
        val p2 = mapOf<Source, MusicProvider>(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt)
        val parts2 = gather(p2, setOf(Source.SOUNDCLOUD, Source.YOUTUBE_MUSIC)).gatherAll(seed)
        assertEquals(listOf("y1", "y2", "y3"), parts2.last().fallback.map { it.title })
    }

    @Test
    fun switchedOffServiceSeedsButNeverFillsTheQueue() = runBlocking {
        val seed = tr(Source.SOUNDCLOUD, "Teardrop", "Massive Attack")
        val sc = Fake(Source.SOUNDCLOUD, emptyList()) { (1..6).map { tr(Source.SOUNDCLOUD, "s$it") } + tr(Source.YOUTUBE_MUSIC, "b1") }
        val yt = Fake(Source.YOUTUBE_MUSIC, listOf(tr(Source.YOUTUBE_MUSIC, "Teardrop", "Massive Attack"))) { (1..3).map { tr(Source.YOUTUBE_MUSIC, "y$it") } }
        val providers = mapOf<Source, MusicProvider>(Source.SOUNDCLOUD to sc, Source.YOUTUBE_MUSIC to yt)
        val parts = RadioGather(providers, { setOf(Source.YOUTUBE_MUSIC) }, TrackMatcher { providers[it] }, off = { setOf(Source.SOUNDCLOUD) }).gatherAll(seed)
        val all = parts.flatMap { it.own + it.others.values.flatten() + it.fallback }
        assertTrue(all.isNotEmpty())
        assertTrue(all.none { it.source == Source.SOUNDCLOUD })
    }

    @Test
    fun ownSongsArriveBeforeSlowServicesAnswer() = runBlocking {
        val seed = tr(Source.YOUTUBE_MUSIC, "Teardrop", "Massive Attack")
        val youtube = Fake(Source.YOUTUBE_MUSIC, emptyList(), relatedDelay = 100) { (1..10).map { tr(Source.YOUTUBE_MUSIC, "y$it") } }
        val sc = Fake(Source.SOUNDCLOUD, listOf(tr(Source.SOUNDCLOUD, "Teardrop", "Massive Attack")), searchDelay = { 1_500 }) { (1..5).map { tr(Source.SOUNDCLOUD, "c$it") } }
        val providers = mapOf<Source, MusicProvider>(Source.YOUTUBE_MUSIC to youtube, Source.SOUNDCLOUD to sc)
        val start = System.currentTimeMillis()
        val seen = mutableListOf<Pair<Long, RadioPart>>()
        gather(providers, providers.keys).gather(seed) { seen += (System.currentTimeMillis() - start) to it }
        assertTrue(seen.first().first < 800, "first part after ${seen.first().first} ms")
        assertEquals(10, seen.first().second.own.size)
        val late = seen.first { it.second.others.isNotEmpty() }
        assertTrue(late.first >= 1_400, "others at ${late.first} ms")
        assertEquals(5, late.second.others.getValue(Source.SOUNDCLOUD).size)
    }

    @Test
    fun oneBudgetPerOtherServiceForSearchAndRadioTogether() = runBlocking {
        val seed = tr(Source.YOUTUBE_MUSIC, "Teardrop", "Massive Attack")
        val youtube = Fake(Source.YOUTUBE_MUSIC, emptyList()) { (1..10).map { tr(Source.YOUTUBE_MUSIC, "y$it") } }
        // the search and the radio take 700 ms each: each alone fits in 1 s, both don't
        val sc = Fake(Source.SOUNDCLOUD, listOf(tr(Source.SOUNDCLOUD, "Teardrop", "Massive Attack")), searchDelay = { 700 }, relatedDelay = 700) { listOf(tr(Source.SOUNDCLOUD, "c1")) }
        val providers = mapOf<Source, MusicProvider>(Source.YOUTUBE_MUSIC to youtube, Source.SOUNDCLOUD to sc)
        val start = System.currentTimeMillis()
        val parts = gather(providers, providers.keys, otherMs = 1_000).gatherAll(seed)
        assertTrue(System.currentTimeMillis() - start < 1_300)
        assertTrue(others(parts).isEmpty())
    }

    @Test
    fun mappingKeepsWhatFinishedWhenTimeRunsOut() = runBlocking {
        val ytRadio = (1..6).map { tr(Source.YOUTUBE_MUSIC, "song$it") }
        val spCatalog = (1..6).map { tr(Source.SPOTIFY, "song$it") }
        // songs 1, 2 and 4 answer quickly; 3, 5 and 6 hang
        val spotify = Fake(Source.SPOTIFY, spCatalog, searchDelay = { q -> if (listOf("song1 ", "song2 ", "song4 ").any { q.startsWith(it) }) 0 else 10_000 }) { ytRadio }
        val providers = mapOf<Source, MusicProvider>(Source.SPOTIFY to spotify)
        val start = System.currentTimeMillis()
        val parts = gather(providers, setOf(Source.SPOTIFY), mapMs = 400).gatherAll(tr(Source.SPOTIFY, "seed"))
        assertTrue(System.currentTimeMillis() - start < 2_000)
        assertEquals(listOf("song1", "song2", "song4"), own(parts).map { it.title })
        // the first one went out alone, right away
        assertEquals(1, parts.first().own.size)
    }
}
