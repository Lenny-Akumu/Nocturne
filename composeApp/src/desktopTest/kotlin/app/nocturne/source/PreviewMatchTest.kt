package app.nocturne.source

import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import io.ktor.client.HttpClient
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// A failed lookup must not stick as "no match"; a real empty answer may.
class PreviewMatchTest {
    private val youtube = YouTubeMusicProvider(InnerTube(HttpClient(), { "en" to "US" }), createNewPipeBackend())

    private inner class Fake : PreviewCatalog(youtube) {
        override val source = Source.DEEZER
        var answer: () -> Track? = { null }
        var calls = 0
        override suspend fun previewUrl(track: Track) = "https://example.invalid/p.mp3"
        override suspend fun findMatch(track: Track, isrc: String?): Track? { calls++; return answer() }
        override suspend fun search(query: String, filter: SearchFilter) = emptyList<MediaEntry>()
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("unused")
    }

    private val track = Track("1", Source.DEEZER, "Song")

    @Test
    fun networkErrorIsNotCachedAsAMiss() = runBlocking {
        val c = Fake()
        c.answer = { throw java.io.IOException("offline") }
        assertNull(c.match(track))
        val found = Track("yt", Source.YOUTUBE_MUSIC, "Song")
        c.answer = { found }
        assertEquals(found, c.match(track))
        assertEquals(2, c.calls)
    }

    @Test
    fun realMissIsRemembered() = runBlocking {
        val c = Fake()
        assertNull(c.match(track))
        assertNull(c.match(track))
        assertEquals(1, c.calls)
    }
}
