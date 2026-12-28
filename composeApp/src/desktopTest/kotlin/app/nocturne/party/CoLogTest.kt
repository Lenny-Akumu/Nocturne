package app.nocturne.party

import app.nocturne.data.LocalPlaylist
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CoLogTest {
    private var clock = 1000L
    private fun t(id: String) = Track(id, Source.YOUTUBE_MUSIC, id)
    private fun ids(p: LocalPlaylist) = p.tracks.map { it.id }

    private inner class Peer(id: String, var p: LocalPlaylist) {
        var log = CoLog(CoMarks(id)) { clock += 7; clock }
        fun edit(vararg s: String) = send(p.copy(tracks = s.map(::t)))
        fun send(n: LocalPlaylist): CoSnapshot? { p = n; return log.edit(p)?.also { p = p.copy(version = it.v) } }
        fun get(s: CoSnapshot): CoSnapshot? {
            val (r, out) = log.receive(p, s) ?: return null
            p = p.copy(name = r.n, tracks = r.t, version = r.v, cover = r.c)
            assertNull(log.edit(p), "what arrived isn't our edit")
            return r.takeIf { out }
        }
        fun restart() { log = CoLog(log.state) { clock += 7; clock } }
    }

    private fun pair(): Pair<Peer, Peer> {
        val a = Peer("a", LocalPlaylist("1", "Trip", listOf(t("x"), t("y")), shareCode = "CODE2222", version = 900))
        a.log.start("CODE2222")
        val b = Peer("b", LocalPlaylist("2", "Shared playlist", shareCode = "CODE2222"))
        assertNull(b.log.edit(b.p))
        assertNull(b.get(assertNotNull(a.log.edit(a.p)).also { a.p = a.p.copy(version = it.v) }))
        assertEquals(listOf("x", "y"), ids(b.p))
        return a to b
    }

    @Test
    fun reopeningTheAppIsNotAnEdit() {
        val (a, b) = pair()
        val s = b.edit("x", "y", "z")!!
        a.restart()
        assertNull(a.log.edit(a.p))
        assertNull(a.get(s))
        assertEquals(listOf("x", "y", "z"), ids(a.p))
    }

    @Test
    fun copyWithoutMarksIsNotAnEdit() {
        val a = Peer("a", LocalPlaylist("1", "Trip", listOf(t("x")), shareCode = "CODE2222", version = 900))
        assertNull(a.log.edit(a.p))
    }

    @Test
    fun editsMadeApartBothSurvive() {
        val (a, b) = pair()
        val fromA = a.edit("x", "y", "fromA")!!
        val fromB = b.edit("x", "fromB")!! // y removed
        val a2 = assertNotNull(a.get(fromB))
        val b2 = assertNotNull(b.get(fromA))
        assertEquals(ids(a.p), ids(b.p))
        assertEquals(setOf("x", "fromA", "fromB"), ids(a.p).toSet())
        assertNull(a.get(b2)); assertNull(b.get(a2))
        assertEquals(a.p.version, b.p.version)
        // and the next edit is an ordinary one again
        assertNull(b.get(a.edit("x")!!))
        assertEquals(listOf("x"), ids(b.p))
    }

    @Test
    fun offlineEditsSurviveARestart() {
        val (a, b) = pair()
        a.edit("x", "y", "q"); a.edit("x", "y", "q", "w")
        a.restart()
        val s = b.edit("x", "y", "e")!!
        a.get(s)
        assertEquals(setOf("x", "y", "q", "w", "e"), ids(a.p).toSet())
        b.get(a.log.own(a.p)!!)
        assertEquals(ids(a.p), ids(b.p))
    }

    @Test
    fun anyOrderEndsTheSame() {
        repeat(300) { seed ->
            val rnd = kotlin.random.Random(seed)
            val (a, b) = pair()
            val toA = ArrayDeque<CoSnapshot>(); val toB = ArrayDeque<CoSnapshot>()
            var n = 0
            fun step(p: Peer, inbox: ArrayDeque<CoSnapshot>, out: ArrayDeque<CoSnapshot>, edits: Boolean) {
                if (edits && rnd.nextInt(3) == 0) {
                    val cur = ids(p.p)
                    val next = if (rnd.nextBoolean() || cur.isEmpty()) cur + "n${n++}" else cur - cur.random(rnd)
                    p.edit(*next.toTypedArray())?.let(out::addLast)
                } else inbox.removeFirstOrNull()?.let { s -> p.get(s)?.let(out::addLast) }
                if (rnd.nextInt(10) == 0) p.restart()
            }
            repeat(40) { if (rnd.nextBoolean()) step(a, toA, toB, true) else step(b, toB, toA, true) }
            var left = 200
            while ((toA.isNotEmpty() || toB.isNotEmpty()) && left-- > 0) { step(a, toA, toB, false); step(b, toB, toA, false) }
            assertEquals(ids(a.p), ids(b.p), "seed $seed")
            assertEquals(true, left > 0, "they keep answering each other, seed $seed")
        }
    }

    @Test
    fun oldEchoesAreIgnored() {
        val (a, b) = pair()
        val old = a.edit("x", "y", "gone")!!
        a.edit("x", "y")
        assertNull(a.get(old))
        assertEquals(listOf("x", "y"), ids(a.p))
        val s1 = b.edit("x", "k")!!; b.edit("x")
        b.get(s1)
        assertEquals(listOf("x"), ids(b.p))
    }

    @Test
    fun olderAppsStillWork() {
        val (a, _) = pair()
        a.edit("x", "mine")
        assertNull(a.get(CoSnapshot(a.p.version - 1, "Trip", listOf(t("late")))))
        assertEquals(listOf("x", "mine"), ids(a.p))
        assertNull(a.get(CoSnapshot(a.p.version + 50, "Trip", listOf(t("new")))))
        assertEquals(listOf("new"), ids(a.p))
    }
}
