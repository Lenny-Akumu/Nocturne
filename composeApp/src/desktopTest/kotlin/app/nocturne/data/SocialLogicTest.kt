package app.nocturne.data

import app.nocturne.data.NowPlayingRule.Sent
import app.nocturne.data.NowPlayingRule.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SocialLogicTest {
    private fun msg(id: Long, from: String, read: Boolean = false) =
        ChatMessage(id, from, if (from == "me") "f" else "me", "text", "m$id", null, id * 1000, read)

    @Test
    fun replyJustBeforeMineIsStillFetched() {
        val tl = ChatTimeline()
        tl.addPolled((1L..9).map { msg(it, if (it % 2 == 0L) "me" else "f", read = true) })
        assertEquals(9, tl.polled)
        // the friend's 10 lands, then my 11 comes back from the send before the next poll
        tl.addSent(msg(11, "me"))
        assertEquals(9, tl.polled, "a send must not move the poll cursor")
        // the next poll asks for everything after 9 (my unread 11 is newer anyway)
        val after = tl.nextAfter("me")
        assertEquals(9, after)
        val server = (1L..11).map { id ->
            val from = when (id) { 10L -> "f"; 11L -> "me"; else -> if (id % 2 == 0L) "me" else "f" }
            msg(id, from, read = id != 11L)
        }
        val added = tl.addPolled(server.filter { it.id > after })
        assertEquals(listOf(10L), added.map { it.id })
        assertEquals("f", tl.messages.first { it.id == 10L }.from)
        assertEquals((1L..11).toList(), tl.messages.map { it.id })
    }

    @Test
    fun sameMessageTwiceIsKeptOnce() {
        val tl = ChatTimeline()
        tl.addPolled(listOf(msg(1, "f")))
        val mine = msg(2, "me")
        // the "send the song that's playing" button and the poll both bring it
        tl.addSent(mine)
        tl.addSent(mine)
        tl.addPolled(listOf(mine))
        assertEquals(listOf(1L, 2L), tl.messages.map { it.id })
        assertEquals(tl.messages.size, tl.messages.map { it.id }.toSet().size)
    }

    @Test
    fun seenMarksComeBackOnLaterPolls() {
        val tl = ChatTimeline()
        tl.addPolled(listOf(msg(1, "f", true), msg(2, "me", false)))
        // my 2 isn't seen yet: look again from just before it
        assertEquals(1, tl.nextAfter("me"))
        tl.addPolled(listOf(msg(2, "me", true)))
        assertTrue(tl.messages.last().read)
        assertEquals(2, tl.nextAfter("me"))
    }

    @Test
    fun pollsSlowDownWhenQuiet() {
        val tl = ChatTimeline()
        assertEquals(4_000L, tl.pollDelayMs())
        repeat(50) { tl.addPolled(emptyList()) }
        assertEquals(20_000L, tl.pollDelayMs())
        tl.addSent(msg(1, "me"))
        assertEquals(4_000L, tl.pollDelayMs())
    }

    @Test
    fun openChatStillGetsMarkedRead() {
        val server = mapOf("a" to 2, "b" to 1)
        // the badge hides the open chat...
        assertEquals(mapOf("b" to 1), Unread.display(server, open = "a"))
        // ...but the server still counts it, so it gets marked
        assertTrue(Unread.shouldMark(server, "a", freshIncoming = false))
        // nothing counted yet, but new ones just arrived on screen
        assertTrue(Unread.shouldMark(emptyMap(), "a", freshIncoming = true))
        assertFalse(Unread.shouldMark(emptyMap(), "a", freshIncoming = false))
    }

    @Test
    fun nowPlayingOnlyOnPlayOrTrackChange() {
        // launch: a restored song, paused, says nothing
        assertEquals(Step.Nothing, NowPlayingRule.next(true, "S:a", false, 0, null))
        // play starts
        assertEquals(Step.Publish(true), NowPlayingRule.next(true, "S:a", true, 0, null))
        val playing = Sent("S:a", true, 0)
        assertEquals(Step.Nothing, NowPlayingRule.next(true, "S:a", true, 0, playing))
        assertEquals(Step.Publish(true), NowPlayingRule.next(true, "S:b", true, 0, playing))
        assertEquals(Step.Publish(true), NowPlayingRule.next(true, "S:a", true, 1, playing))
        // the device that was playing pauses: it says so once
        assertEquals(Step.Publish(false), NowPlayingRule.next(true, "S:a", false, 0, playing))
        assertEquals(Step.Nothing, NowPlayingRule.next(true, "S:a", false, 0, Sent("S:a", false, 0)))
        // sharing off: the row goes, once
        assertEquals(Step.Delete, NowPlayingRule.next(false, "S:a", true, 0, playing))
        assertEquals(Step.Delete, NowPlayingRule.next(false, null, false, 0, null))
        assertEquals(Step.Nothing, NowPlayingRule.next(false, "S:a", true, 0, NowPlayingRule.OFF))
        // back on while paused: wait for play
        assertEquals(Step.Nothing, NowPlayingRule.next(true, "S:a", false, 0, NowPlayingRule.OFF))
    }

    @Test
    fun dnaFollowsSharing() {
        val on = Settings(shareListening = true, pauseHistory = false)
        assertTrue(DnaRule.sharing(on))
        assertFalse(DnaRule.sharing(on.copy(shareListening = false)))
        assertFalse(DnaRule.sharing(on.copy(pauseHistory = true)))

        assertEquals(DnaRule.Action.PUBLISH, DnaRule.action(true, null, "h1"))
        assertEquals(DnaRule.Action.NOTHING, DnaRule.action(true, "h1", "h1"))
        assertEquals(DnaRule.Action.PUBLISH, DnaRule.action(true, DnaRule.OFF, "h1"))
        assertEquals(DnaRule.Action.NOTHING, DnaRule.action(true, null, null))
        // turned off: the card is removed, once
        assertEquals(DnaRule.Action.DELETE, DnaRule.action(false, "h1", null))
        assertEquals(DnaRule.Action.DELETE, DnaRule.action(false, null, "h1"))
        assertEquals(DnaRule.Action.NOTHING, DnaRule.action(false, DnaRule.OFF, null))
    }

    @Test
    fun errorsAreFriendly() {
        fun e(status: Int, code: String?, m: String) = SocialErrors.message(Cloud.CloudError(status, code, m))
        assertEquals("You're doing that too often. Wait a bit and try again.", e(400, "P0001", "slow down"))
        assertEquals("You can send this person a new request tomorrow.", e(400, "P0001", "request cooldown"))
        assertEquals("You blocked this person. Unblock them first.", e(400, "P0001", "blocked"))
        assertEquals("You have too many open requests. Wait for some answers first.", e(400, "P0001", "too many open requests"))
        assertEquals("You can only do this with friends.", e(403, "42501", "new row violates row-level security policy for table \"messages\""))
        assertEquals("That's already done.", e(409, "23505", "duplicate key value violates unique constraint"))
        assertEquals("Nobody found. Check the code or name.", e(400, "22023", "not found"))
        assertEquals("Friends aren't available yet", e(404, "PGRST202", "Could not find the function"))
        assertEquals("Sign in again to use friends.", e(401, null, "JWT expired"))
        val raw = listOf(
            SocialErrors.message(RuntimeException("Failed to connect to abcdef.supabase.co/rest/v1/messages")),
            SocialErrors.message(IllegalStateException("Fail: https://abcdef.supabase.co/rest/v1")),
            e(400, "PGRST100", "https://abcdef.supabase.co said no"),
            SocialErrors.message(java.net.UnknownHostException("abcdef.supabase.co")),
        )
        raw.forEach { m ->
            assertFalse(m.contains("supabase", ignoreCase = true) || m.contains("://"), m)
            assertTrue(m.isNotBlank())
        }
        assertEquals("Not signed in", SocialErrors.message(IllegalStateException("Not signed in")))
    }

    @Test
    fun pollingBacksOff() {
        val r = SocialStatus.READY
        assertEquals(45_000L, SocialPoll.delayMs(r, 3, 0, watching = false, idleRounds = 0))
        assertEquals(3 * 60_000L, SocialPoll.delayMs(r, 3, 0, watching = false, idleRounds = 5))
        assertEquals(5 * 60_000L, SocialPoll.delayMs(r, 0, 0, watching = false, idleRounds = 0))
        assertEquals(45_000L, SocialPoll.delayMs(r, 0, 0, watching = true, idleRounds = 9))
    }
}
