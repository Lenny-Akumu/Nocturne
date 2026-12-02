package app.nocturne.data

import app.nocturne.source.artworkForSize
import app.nocturne.source.upscaleArtwork
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtworkSizeTest {
    @Test
    fun thumbnailsAskForSmallCovers() {
        val g = upscaleArtwork("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj")
        assertEquals("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", artworkForSize(g, 110))
        assertEquals(g, artworkForSize(g, 1200))
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg", artworkForSize("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg", 150))
        assertEquals("https://i1.sndcdn.com/artworks-x-t300x300.jpg", artworkForSize("https://i1.sndcdn.com/artworks-x-t500x500.jpg", 200))
        assertEquals("https://i.scdn.co/image/ab67", artworkForSize("https://i.scdn.co/image/ab67", 100))
    }
}
