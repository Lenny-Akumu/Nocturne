package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatLinksTest {
    private val ours = "https://lenny-akumu.github.io/Nocturne/l#t/y/dzt18JP9CVw"

    @Test fun findsSongs() {
        listOf(
            ours,
            "nocturne://open/t/d/3135556",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=x",
            "https://www.youtube.com/watch?list=RD1&v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ?t=3",
            "https://open.spotify.com/intl-de/track/4cOdK2wGLETKBW3PvgPWqT?si=1",
            "https://music.apple.com/us/album/x/1440857781?i=1440857782",
            "https://music.apple.com/us/song/x/1440857782",
            "https://www.deezer.com/en/track/3135556",
            "https://soundcloud.com/a-b/song?x=1",
        ).forEach { assertEquals(it, ChatLinks.find("глянь $it."), it) }
    }

    @Test fun leavesTheRest() {
        listOf(
            "просто текст",
            "https://lenny-akumu.github.io/Nocturne/l#p/y/PL123",
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M",
            "https://soundcloud.com/a-b/sets/mix",
            "https://soundcloud.com/a-b/likes",
            "https://soundcloud.com/a-b",
            "https://evil.com/?u=https://youtu.be/dQw4w9WgXcQ",
            "https://youtube.com.evil.com/watch?v=dQw4w9WgXcQ",
        ).forEach { assertNull(ChatLinks.find(it), it) }
    }

    @Test fun textAroundTheLink() {
        assertEquals(ours, ChatLinks.only(" $ours "))
        assertNull(ChatLinks.only("listen: $ours"))
        assertEquals("listen now", ChatLinks.without("listen $ours now", ours))
    }

    private fun msg(id: Long, from: String) = ChatMessage(id, from, "me", "text", "hi", null, 0, false)

    @Test fun newsOnlyOnce() {
        val first = SocialNews.next(null, "me", mapOf("a" to msg(5, "a")), mapOf("a" to 1), setOf("r1"), null)
        assertEquals(false, first.any)
        val second = SocialNews.next(first.seen, "me", mapOf("a" to msg(7, "a"), "b" to msg(6, "b")), mapOf("a" to 2, "b" to 1), setOf("r1", "r2"), null)
        assertEquals(listOf(7L, 6L), second.messages.map { it.id })
        assertEquals(listOf("r2"), second.requests)
        assertEquals(false, SocialNews.next(second.seen, "me", mapOf("a" to msg(7, "a"), "b" to msg(6, "b")), mapOf("a" to 2, "b" to 1), setOf("r1", "r2"), null).any)
        // another account on this device starts clean
        assertEquals(false, SocialNews.next(second.seen, "you", mapOf("a" to msg(9, "a")), mapOf("a" to 1), setOf("r9"), null).any)
    }

    @Test fun quietWhenReadOpenOrMine() {
        val seen = SocialSeen("me")
        fun any(m: ChatMessage, unread: Int, open: String?) = SocialNews.next(seen, "me", mapOf("a" to m), mapOf("a" to unread), emptySet(), open).any
        assertEquals(true, any(msg(1, "a"), 1, null))
        assertEquals(false, any(msg(1, "a"), 0, null))
        assertEquals(false, any(msg(1, "a"), 1, "a"))
        assertEquals(false, any(msg(1, "me"), 1, null))
    }
}
