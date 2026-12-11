package app.nocturne.player

import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.MusicProvider
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun oneSideRunningOutFillsFromTheOther() {
        val onlyOthers = RadioMix.mix(Source.SPOTIFY, mapOf(Source.YOUTUBE_MUSIC to list(Source.YOUTUBE_MUSIC, 5, "y")))
        assertEquals(5, onlyOthers.size)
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

    private class Fake(override val source: Source, val catalog: List<Track>, val rel: (Track) -> List<Track> = { emptyList() }) : MusicProvider {
        var searches = 0
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> {
            searches++
            val q = query.lowercase()
            return catalog.filter { q.contains(it.title.lowercase()) }.map { MediaEntry.Song(it) }
        }
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("no")
        override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality) = ResolvedStream("x")
        override suspend fun related(track: Track): List<Track> = rel(track)
    }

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
        assertEquals(2, sc.searches)
    }

    @Test
    fun spotifyRadioBorrowedFromYouTubeIsMappedBack() = runBlocking {
        val ytRadio = (1..6).map { tr(Source.YOUTUBE_MUSIC, "song$it") }
        val spCatalog = (1..4).map { tr(Source.SPOTIFY, "song$it") }
        val spotify = Fake(Source.SPOTIFY, spCatalog) { ytRadio } // like SpotifyProvider: YouTube's radio
        val youtube = Fake(Source.YOUTUBE_MUSIC, emptyList())
        val providers = mapOf<Source, MusicProvider>(Source.SPOTIFY to spotify, Source.YOUTUBE_MUSIC to youtube)
        val m = TrackMatcher { providers[it] }
        val gather = RadioGather(providers, { setOf(Source.SPOTIFY, Source.YOUTUBE_MUSIC) }, m)
        val seed = tr(Source.SPOTIFY, "seed")
        val buckets = gather.gather(seed)
        assertEquals(spCatalog.map { it.key }, buckets[Source.SPOTIFY]?.map { it.key })
        assertEquals(listOf("song5", "song6"), buckets[Source.YOUTUBE_MUSIC]?.map { it.title })
        val out = RadioMix.mix(Source.SPOTIFY, buckets)
        assertEquals(6, out.size)
        assertEquals(4, out.count { it.source == Source.SPOTIFY })
    }
}
