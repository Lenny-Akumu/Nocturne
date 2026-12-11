package app.nocturne.player

import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ShuffleTest {
    private fun t(id: String, artist: String, album: String? = null) =
        Track(id = id, source = Source.YOUTUBE_MUSIC, title = id, artists = listOf(ArtistRef(artist)), album = album)

    // 5 by A, 4 by B, 3 by C, 2 by D, 1 by E
    private val mix = buildList {
        repeat(5) { add(t("a$it", "A", "a${it % 2}")) }
        repeat(4) { add(t("b$it", "B")) }
        repeat(3) { add(t("c$it", "C")) }
        repeat(2) { add(t("d$it", "D")) }
        add(t("e0", "E"))
    }

    private fun noNeighbours(list: List<Track>) =
        list.zipWithNext().none { (x, y) -> Shuffle.artistOf(x) == Shuffle.artistOf(y) }

    private fun sameTracks(a: List<Track>, b: List<Track>) = assertEquals(a.map { it.key }.sorted(), b.map { it.key }.sorted())

    @Test
    fun keepsEveryTrackOnceWithoutSameArtistNeighbours() {
        repeat(200) { seed ->
            val out = Shuffle.spread(mix.shuffled(Random(seed)), Random(seed))
            sameTracks(mix, out)
            assertTrue(noNeighbours(out), "seed $seed: ${out.map { it.id }}")
        }
    }

    @Test
    fun tightCaseStillAlternates() {
        // 4 by A and 3 others: only A x A x A x A works
        val list = List(4) { t("a$it", "A") } + listOf(t("b", "B"), t("c", "C"), t("d", "D"))
        repeat(100) { seed ->
            val out = Shuffle.spread(list, Random(seed))
            sameTracks(list, out)
            assertTrue(noNeighbours(out), "seed $seed: ${out.map { it.id }}")
        }
    }

    @Test
    fun firstStaysFirst() {
        repeat(100) { seed ->
            val start = seed % mix.size
            val out = Shuffle.startingWith(mix, start, Random(seed))
            assertEquals(mix[start], out.first())
            sameTracks(mix, out)
            assertTrue(noNeighbours(out), "seed $seed: ${out.map { it.id }}")
        }
    }

    @Test
    fun songAfterGivenTrackIsByAnotherArtist() {
        repeat(50) { seed ->
            val out = Shuffle.spread(mix, Random(seed), after = t("x", "A"))
            assertNotEquals("a", Shuffle.artistOf(out.first()))
        }
    }

    @Test
    fun impossibleCaseKeepsAllTracks() {
        val list = List(6) { t("a$it", "A") } + t("b", "B")
        val out = Shuffle.spread(list, Random(1))
        sameTracks(list, out)
    }

    @Test
    fun stillRandom() {
        val orders = (0 until 20).map { Shuffle.spread(mix, Random(it)).map { t -> t.id } }.toSet()
        assertTrue(orders.size > 15)
        assertEquals(Shuffle.spread(mix, Random(7)), Shuffle.spread(mix, Random(7)))
    }

    @Test
    fun recentSongsGoLast() {
        val recent = setOf(mix[0].key, mix[5].key)
        repeat(50) { seed ->
            val out = Shuffle.spread(mix, Random(seed), recent = recent)
            assertTrue(out.takeLast(4).map { it.key }.containsAll(recent), "seed $seed: ${out.map { it.id }}")
        }
    }

    @Test
    fun picksLeanOnLikesAndSkipBlocked() {
        val queue = listOf(t("q1", "A"), t("q2", "B"))
        val liked = listOf(t("l1", "A"), t("l2", "Z"), t("q1", "A"))
        val found = listOf(
            listOf(t("r1", "X"), t("r2", "Y"), t("r3", "Z"), t("q2", "B")),
            listOf(t("r2", "Y"), t("bad", "W"), t("r4", "V")),
        )
        val picks = Shuffle.rankPicks(found, liked, queue, queue.map { it.key }.toSet(), emptySet(), { it.id == "bad" }, Random(1))
        val ids = picks.map { it.id }
        assertTrue("bad" !in ids && "q1" !in ids && "q2" !in ids)
        assertEquals(ids.distinct(), ids)
        // r2 came from both seeds, r3 is by a liked artist
        assertEquals(listOf("r2", "r3"), ids.filter { it.startsWith("r") }.take(2))
        // a liked song by an artist in the queue is mixed in
        assertTrue("l1" in ids)
    }

    @Test
    fun mixInAvoidsClashes() {
        val rest = listOf(t("1", "A"), t("2", "B"), t("3", "C"), t("4", "D"), t("5", "E"), t("6", "F"))
        val picks = listOf(t("p1", "C"), t("p2", "D"), t("p3", "G"), t("p4", "H"))
        val (out, used) = Shuffle.mixIn(rest, picks, before = null)
        assertTrue(noNeighbours(out), out.map { it.id }.toString())
        assertEquals(rest.size + used.size, out.size)
        assertEquals("p3", out[3].id)
    }

    @Test fun bigQueuesStayFast() {
        val big = (0 until 20_000).map { t("s$it", "artist$it") }
        val start = System.nanoTime()
        val out = Shuffle.spread(big, Random(3))
        val ms = (System.nanoTime() - start) / 1_000_000
        sameTracks(big, out)
        assertTrue(ms < 400, "20k tracks took $ms ms")
    }

    @Test fun singlesDontAllGoFirst() {
        val songs = (0 until 10).map { t("single$it", "A") } + (0 until 10).map { t("x$it", "A", "X") }
        var single = 0.0
        var album = 0.0
        repeat(300) { seed ->
            Shuffle.spread(songs, Random(seed)).forEachIndexed { i, tr -> if (tr.id.startsWith("single")) single += i else album += i }
        }
        val avgSingle = single / 3000
        val avgAlbum = album / 3000
        assertTrue(kotlin.math.abs(avgSingle - avgAlbum) < 2.0, "singles $avgSingle vs album $avgAlbum")
    }
}
