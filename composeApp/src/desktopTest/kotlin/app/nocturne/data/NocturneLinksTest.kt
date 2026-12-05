package app.nocturne.data

import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NocturneLinksTest {
    @Test fun trackRoundTrip() {
        val link = NocturneLinks.of(Track("dQw4w9WgXcQ", Source.YOUTUBE_MUSIC, "x"))!!
        assertEquals("https://lenny-akumu.github.io/Nocturne/l#t/y/dQw4w9WgXcQ", link)
        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ", NocturneLinks.target(link))
        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ", NocturneLinks.target("nocturne://open/t/y/dQw4w9WgXcQ"))
    }

    @Test fun collections() {
        val album = NocturneLinks.of(CollectionRef("MPREb_abc", Source.YOUTUBE_MUSIC, CollectionType.ALBUM, "A"))!!
        assertEquals("https://music.youtube.com/browse/MPREb_abc", NocturneLinks.target(album))
        val pl = NocturneLinks.of(CollectionRef("VLPL123", Source.YOUTUBE_MUSIC, CollectionType.PLAYLIST, "P"))!!
        assertEquals("https://music.youtube.com/playlist?list=PL123", NocturneLinks.target(pl))
        val sp = NocturneLinks.of(CollectionRef("37i9dQZF1DXcBWIGoYBM5M", Source.SPOTIFY, CollectionType.PLAYLIST, "P"))!!
        assertEquals("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", NocturneLinks.target(sp))
        assertNull(NocturneLinks.of(CollectionRef("x", Source.LOCAL, CollectionType.PLAYLIST, "P")))
        assertNull(NocturneLinks.of(CollectionRef("UC1", Source.YOUTUBE_MUSIC, CollectionType.ARTIST, "A")))
    }

    @Test fun soundcloudUrlSurvives() {
        val link = NocturneLinks.of(Track("123", Source.SOUNDCLOUD, "x", url = "https://soundcloud.com/a-b/song?x=1"))!!
        assertTrue('?' !in link.substringAfter('#'))
        assertEquals("https://soundcloud.com/a-b/song?x=1", NocturneLinks.target(link))
    }

    @Test fun junk() {
        assertNull(NocturneLinks.target("https://lenny-akumu.github.io/Nocturne/l#t/q/zzz"))
        assertNull(NocturneLinks.target("https://example.com/l#t/y/abc"))
        assertNull(NocturneLinks.target("nocturne://open/t/c/https%3A%2F%2Fevil.com%2Fx"))
    }
}
