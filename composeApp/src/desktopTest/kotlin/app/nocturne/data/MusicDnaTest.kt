package app.nocturne.data

import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicDnaTest {
    private fun tr(id: String, artist: String, title: String = id, album: String? = null, source: Source = Source.YOUTUBE_MUSIC) =
        Track(id, source, title, listOf(ArtistRef(artist)), album = album)

    private fun plays(vararg pairs: Pair<Track, Int>, hour: Int = 14): List<PlayEvent> =
        pairs.flatMap { (t, n) -> List(n) { PlayEvent(t.key, hour * 3_600_000L + it, t.artistNames, 180_000) } }

    @Test
    fun topArtistsByPlaysAndLikes() {
        val a = tr("a", "Kavinsky"); val b = tr("b", "M83"); val c = tr("c", "HOME")
        val dna = Dna.compute(plays(a to 5, b to 3, c to 1), liked = listOf(c, c, c), top = listOf(a, b, c), recent = emptyList(), tzOffsetMin = 0)
        // likes count twice: HOME = 1 + 3*2 = 7 beats Kavinsky's 5
        assertEquals(listOf("HOME", "Kavinsky", "M83"), dna.artists.map { it.name })
        assertEquals(1f, dna.artists.sumOf { it.share.toDouble() }.toFloat(), 0.01f)
        assertEquals(9, dna.plays)
    }

    @Test
    fun genresEnergyAndDecades() {
        val tracks = listOf(
            tr("1", "A", "Night Drive (Phonk)"), tr("2", "B", "Drift phonk mix"), tr("3", "C", "phonk forever"),
            tr("4", "D", "lofi rain"), tr("5", "E", "lofi study"),
        )
        val dna = Dna.compute(emptyList(), emptyList(), tracks, emptyList(), 0)
        assertEquals(listOf("lofi", "phonk"), dna.genres)
        // 2 phonk (.9), 1 drift phonk (.92), 2 lofi (.15)
        assertEquals(((.9 * 2 + .92 + .15 * 2) / 5).toFloat(), dna.energy!!, 0.01f)
        assertTrue(dna.decades.isEmpty())

        val old = (1..5).map { tr("o$it", "X", "Song $it", album = "Hits 198$it") } + tr("r", "X", "Song", album = "Remastered 2011")
        val d2 = Dna.compute(emptyList(), emptyList(), old, emptyList(), 0)
        assertEquals(mapOf("1980s" to 1f), d2.decades)
        assertNull(d2.energy)
    }

    @Test
    fun nightShareUsesLocalClock() {
        val a = tr("a", "A")
        val late = plays(a to 4, hour = 23)
        assertEquals(1f, Dna.compute(late, emptyList(), emptyList(), emptyList(), 0).night)
        // 23:00 UTC is 13:00 at -10 h
        assertEquals(0f, Dna.compute(late, emptyList(), emptyList(), emptyList(), -600).night)
    }

    @Test
    fun nicheLeansOnSourcesAndGenres() {
        val sc = tr("s", "Underground", source = Source.SOUNDCLOUD)
        val yt = tr("y", "Star")
        val niche = Dna.niche(plays(sc to 10), mapOf("witch house" to 3), 0.8f)
        val main = Dna.niche(plays(yt to 10), mapOf("pop" to 3), 0.1f)
        assertTrue(niche > 0.7f, "niche $niche")
        assertTrue(main < 0.3f, "main $main")
    }

    @Test
    fun sameTasteIsAFullMatch() {
        val t = listOf(tr("a", "A"), tr("b", "B"))
        val dna = Dna.compute(plays(t[0] to 3, t[1] to 2), t, t, emptyList(), 0)
        val m = Dna.compare(dna, dna)
        assertEquals(100, m.percent)
        assertEquals(listOf("A", "B"), m.sharedArtists)
        assertTrue(m.forMe.isEmpty() && m.forThem.isEmpty())
    }

    @Test
    fun differentTasteIsLowAndRecommendsBothWays() {
        val mine = MusicDna(artists = listOf(DnaArtist("A", .6f), DnaArtist("B", .4f)), tracks = listOf(tr("a1", "A"), tr("b1", "B")), niche = .2f, energy = .2f)
        val theirs = MusicDna(artists = listOf(DnaArtist("C", .7f), DnaArtist("B", .3f)), tracks = listOf(tr("c1", "C"), tr("b2", "B"), tr("b1", "B")), niche = .9f, energy = .9f)
        val m = Dna.compare(mine, theirs)
        assertTrue(m.percent in 10..60, "percent ${m.percent}")
        assertEquals(listOf("B"), m.sharedArtists)
        assertEquals(listOf("a1"), m.forThem.map { it.id })
        // their B song first: I already like B
        assertEquals(listOf("b2", "c1"), m.forMe.map { it.id })

        val none = Dna.compare(mine, MusicDna())
        assertEquals(0, none.percent)
    }

    @Test
    fun cosineBasics() {
        assertEquals(1.0, Dna.cosine(mapOf("a" to 1.0), mapOf("a" to 5.0)), 1e-9)
        assertEquals(0.0, Dna.cosine(mapOf("a" to 1.0), mapOf("b" to 1.0)), 1e-9)
        assertEquals(0.0, Dna.cosine(emptyMap(), mapOf("b" to 1.0)), 1e-9)
    }

    @Test
    fun localFilesStayPrivate() {
        val file = Track("/home/me/Music/song.mp3", Source.LOCAL, "Song", artworkUrl = "file:///home/me/cover.jpg", url = "file:///x")
        val shared = file.forFriends()
        assertEquals("", shared.id)
        assertNull(shared.url)
        assertNull(shared.artworkUrl)
        assertTrue(!shared.playableForFriend)
        val web = tr("abc", "A").forFriends()
        assertTrue(web.playableForFriend)
    }

    @Test
    fun localSongsDontCountAsTheSameSong() {
        // both have only device songs: after forFriends they're all "LOCAL:" and must not match each other
        val mineLocal = (1..5).map { tr("/a/$it.mp3", "X$it", source = Source.LOCAL).forFriends() }
        val theirLocal = (1..5).map { tr("/b/$it.mp3", "Y$it", source = Source.LOCAL).forFriends() }
        val mine = MusicDna(artists = listOf(DnaArtist("A", 1f)), tracks = mineLocal, niche = .5f)
        val theirs = MusicDna(artists = listOf(DnaArtist("B", 1f)), tracks = theirLocal, niche = .5f)
        val withLocal = Dna.compare(mine, theirs).percent
        val without = Dna.compare(mine.copy(tracks = emptyList()), theirs.copy(tracks = emptyList())).percent
        assertEquals(without, withLocal)
        // a real shared song still counts
        val shared = tr("same", "Z")
        val both = Dna.compare(mine.copy(tracks = mineLocal + shared), theirs.copy(tracks = theirLocal + shared)).percent
        assertTrue(both > withLocal, "$both vs $withLocal")
    }

    @Test
    fun onlyHttpsLinksGoToFriends() {
        val t = Track("abc", Source.YOUTUBE_MUSIC, "S", artworkUrl = "http://img/x.jpg", url = "https://ok/stream")
        assertNull(t.forFriends().artworkUrl)
        assertEquals("https://ok/stream", t.forFriends().url)
        val sneaky = Track("file:///etc/passwd", Source.LOCAL, "S", artworkUrl = "content://x")
        val got = sneaky.fromFriend()
        assertEquals("", got.id)
        assertNull(got.artworkUrl)
        assertTrue(!sneaky.playableForFriend)
        assertTrue(Track("https://host/a.mp3", Source.LOCAL, "S").fromFriend().playableForFriend)
        val dna = MusicDna(tracks = listOf(t)).fromFriend()
        assertNull(dna.tracks.single().artworkUrl)
    }
}
