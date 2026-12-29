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
        var log = CoLog(CoMarks(id), { clock += 7; clock }, { "new$clock" })
        fun edit(vararg s: String) = send(p.copy(tracks = s.map(::t)))
        fun send(n: LocalPlaylist): CoSnapshot? { p = n; return log.edit(p)?.also { p = p.copy(version = it.v) } }
        fun get(s: CoSnapshot): CoSnapshot? {
            val (r, out) = log.receive(p, s) ?: return null
            p = p.copy(name = r.n, tracks = r.t, version = r.v, cover = r.c)
            assertNull(log.edit(p), "what arrived isn't our edit")
            return r.takeIf { out }
        }
        fun restart() { log = CoLog(log.state, { clock += 7; clock }, { "new$clock" }) }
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
        b.get(a.log.current(a.p)!!)
        assertEquals(ids(a.p), ids(b.p))
    }

    @Test
    fun rejoiningMyOwnListBringsItBack() {
        val (a, b) = pair()
        val s = a.edit("x", "y", "z")!!; b.get(s)
        a.log.prune(emptySet())
        a.p = LocalPlaylist("9", "Shared playlist", shareCode = "CODE2222")
        assertNull(a.log.edit(a.p))
        a.get(s)
        assertEquals(listOf("x", "y", "z"), ids(a.p))
        b.get(a.edit("x", "y", "z", "new")!!)
        assertEquals(listOf("x", "y", "z", "new"), ids(b.p))
    }

    @Test
    fun aRestoredPhoneWithTheSameIdStillMerges() {
        val (a, _) = pair()
        a.edit("x", "y", "q")
        val c = Peer("a", a.p).also { it.log = CoLog(a.log.state, { clock += 7; clock }, { "c" }) }
        a.edit("x", "y", "q", "one")
        val two = c.edit("x", "y", "q", "two")!!
        a.get(two)
        assertEquals(setOf("x", "y", "q", "one", "two"), ids(a.p).toSet())
    }

    @Test
    fun anOldSecondCopyDoesNotWin() {
        val (a, b) = pair()
        val stale = a.p.copy(id = "0", tracks = listOf(t("x")))
        a.get(b.edit("x", "y", "f1", "f2")!!)
        assertEquals(a.p, a.log.pick(listOf(stale, a.p)))
        assertNull(a.log.edit(a.log.pick(listOf(stale, a.p))!!))
        // same version, one of them just changed
        val changed = a.p.copy(id = "3", tracks = a.p.tracks + t("new"))
        assertEquals(changed, a.log.pick(listOf(a.p, changed)))
    }

    @Test
    fun aCopyOlderThanItsMarkIsNotAnEdit() {
        val (a, b) = pair()
        val old = a.p
        val s = b.edit("x", "y", "f1")!!
        a.get(s)
        a.p = old
        assertNull(a.log.edit(a.p))
        a.get(s)
        assertEquals(listOf("x", "y", "f1"), ids(a.p))
    }

    @Test
    fun anEmptyLeftoverCopyDoesNotSpeakForTheList() {
        val (a, b) = pair()
        val s = b.send(b.p.copy(name = "Chill", tracks = listOf("x", "y", "z").map(::t)))!!
        a.get(s)
        a.p = LocalPlaylist("8", "Shared playlist", shareCode = "CODE2222")
        assertNull(a.log.edit(a.p))
        assertNull(a.log.current(a.p))
        assertNull(a.get(s))
        assertEquals(listOf("x", "y", "z"), ids(a.p))
    }

    @Test
    fun aSongAddedToALeftoverOldCopyJoinsTheList() {
        val (a, b) = pair()
        val old = a.p.copy(id = "7", tracks = listOf(t("x")))
        b.get(a.edit("x", "y", "z", "mine")!!)
        a.p = old
        assertNull(a.log.edit(a.p))
        val e = a.edit("x", "new")!!
        val m = b.get(e)!!
        a.get(m)
        assertEquals(setOf("x", "y", "z", "mine", "new"), ids(b.p).toSet())
        assertEquals(ids(b.p), ids(a.p))
    }

    @Test
    fun withNothingNotedTheFullerCopyWins() {
        val (a, _) = pair()
        a.log.prune(emptySet())
        val fuller = a.p.copy(id = "6", tracks = a.p.tracks + t("mine"))
        assertEquals(fuller, a.log.pick(listOf(a.p, fuller)))
        assertEquals(fuller, a.log.pick(listOf(fuller, a.p)))
        val empty = LocalPlaylist("1", "Shared playlist", shareCode = "CODE2222")
        val added = empty.copy(id = "2", tracks = listOf(t("new")))
        assertEquals(added, a.log.pick(listOf(empty, added)))
    }

    @Test
    fun anotherCopyJoinsOursNewerOrOlder() {
        for (off in listOf(5L, -5L)) {
            val (a, b) = pair()
            a.get(b.edit("x", "y", "friend")!!)
            val copy = LocalPlaylist("7", "Shared playlist", listOf(t("early")), shareCode = "CODE2222", version = a.p.version + off)
            assertEquals(a.p, a.log.ours(listOf(copy, a.p)))
            b.get(a.get(a.log.fromCopy(copy))!!)
            assertEquals(setOf("x", "y", "friend", "early"), ids(a.p).toSet())
            assertEquals(ids(a.p), ids(b.p))
            // the same copy again brings nothing
            assertNull(a.get(a.log.fromCopy(copy)))
        }
    }

    @Test
    fun aListTheAccountReplacedDoesNotSpeakForFriends() {
        val (a, b) = pair()
        a.get(b.edit("x", "y", "friend")!!)
        val s = a.send(a.p.copy(tracks = listOf(t("early")), version = a.p.version + 5))!!
        val m = b.get(s)!!
        a.get(m)
        assertEquals(setOf("x", "y", "friend", "early"), ids(b.p).toSet())
        assertEquals(ids(b.p), ids(a.p))
    }

    @Test
    fun aSongAddedBeforeTheListCameJoinsIt() {
        val (a, b) = pair()
        val c = Peer("c", LocalPlaylist("5", "Shared playlist", shareCode = "CODE2222"))
        assertNull(c.log.edit(c.p))
        val first = c.edit("new")!!
        val m = c.get(b.log.current(b.p)!!)!!
        a.get(first); a.get(m); b.get(m)
        for (p in listOf(a, b, c)) assertEquals(setOf("x", "y", "new"), ids(p.p).toSet())
    }

    /** Nobody's song disappears unless someone removed it, and all copies end up the same. */
    @Test
    fun anyOrderEndsTheSame() {
        for (n in 2..4) repeat(3000) { seed ->
            val rnd = kotlin.random.Random(seed * 10 + n)
            val peers = (0 until n).map { Peer("p$it", LocalPlaylist("$it", "Trip", listOf(t("x"), t("y")), shareCode = "CODE2222", version = 900)) }
            peers.forEach { assertNull(it.log.edit(it.p)) }
            var relay: CoSnapshot? = null
            val inbox = peers.map { ArrayDeque<CoSnapshot>() }
            val online = BooleanArray(n) { true }
            val removed = mutableSetOf<String>(); val added = mutableSetOf("x", "y")
            fun out(from: Int, s: CoSnapshot) { if (!online[from]) return; relay = s; for (i in 0 until n) if (online[i]) inbox[i] += s }
            fun connect(i: Int) { online[i] = true; relay?.let { inbox[i] += it; peers[i].get(it)?.let { m -> out(i, m) } }; peers[i].log.current(peers[i].p)?.let { if (!it.sameEdits(relay)) out(i, it) } }
            repeat(60) {
                val i = rnd.nextInt(n); val p = peers[i]
                when (rnd.nextInt(8)) {
                    0, 1 -> { val id = "s${added.size}"; added += id; p.edit(*(ids(p.p) + id).toTypedArray())?.let { out(i, it) } }
                    2 -> ids(p.p).randomOrNull(rnd)?.let { id -> removed += id; p.edit(*(ids(p.p) - id).toTypedArray())?.let { out(i, it) } }
                    3 -> if (online[i]) { online[i] = false; inbox[i].clear() } else connect(i)
                    4 -> p.restart()
                    else -> if (inbox[i].isNotEmpty()) p.get(inbox[i].removeAt(rnd.nextInt(inbox[i].size)))?.let { out(i, it) }
                }
            }
            var left = 2000
            fun settle() { while (inbox.any { it.isNotEmpty() } && left-- > 0) for (i in 0 until n) inbox[i].removeFirstOrNull()?.let { s -> peers[i].get(s)?.let { out(i, it) } } }
            repeat(2) { for (i in 0 until n) { online[i] = false; inbox[i].clear(); connect(i); settle() } }
            assertEquals(true, left > 0, "they keep answering each other, $n people, seed $seed")
            peers.drop(1).forEach { assertEquals(ids(peers[0].p), ids(it.p), "$n people, seed $seed") }
            assertEquals(emptySet(), added - removed - ids(peers[0].p).toSet(), "lost, $n people, seed $seed")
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
