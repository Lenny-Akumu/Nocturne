package app.nocturne.ui

import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.ui.components.OfflineCount
import app.nocturne.ui.components.offlineCount
import app.nocturne.ui.screens.matching
import app.nocturne.ui.screens.matchingRefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflineMarksTest {
    private fun tr(id: String, source: Source = Source.YOUTUBE_MUSIC, artist: String = "Artist", album: String? = null) =
        Track(id, source, "Song $id", listOf(ArtistRef(artist)), album)

    @Test fun countsOnlineSongsOnce() {
        val a = tr("a"); val b = tr("b"); val c = tr("c")
        val local = tr("f", Source.LOCAL)
        val c1 = offlineCount(listOf(a, b, a, c, local), setOf(a.key, local.key))
        assertEquals(OfflineCount(1, 3), c1)
        assertTrue(c1.any); assertFalse(c1.all); assertFalse(c1.mostly)
        val c2 = offlineCount(listOf(a, b, c), setOf(a.key, b.key))
        assertTrue(c2.mostly); assertFalse(c2.all)
        assertTrue(offlineCount(listOf(a, b, local), setOf(a.key, b.key)).all)
        // only songs from the device: nothing to download, never "all downloaded"
        val none = offlineCount(listOf(local), setOf(local.key))
        assertFalse(none.all); assertFalse(none.any)
    }

    @Test fun searchMatchesTitleArtistAndAlbum() {
        val songs = listOf(tr("1", artist = "Daft Punk", album = "Discovery"), tr("2", artist = "Muse"), tr("3", artist = "Björk", album = "Homogenic"))
        assertEquals(songs, songs.matching(""))
        assertEquals(listOf("1"), songs.matching("daft").map { it.id })
        assertEquals(listOf("3"), songs.matching("HOMO").map { it.id })
        assertEquals(listOf("2"), songs.matching("song 2").map { it.id })
        assertTrue(songs.matching("zzz").isEmpty())

        val refs = listOf(
            CollectionRef("p", Source.SPOTIFY, CollectionType.PLAYLIST, "Road trip", "Spotify"),
            CollectionRef("a", Source.YOUTUBE_MUSIC, CollectionType.ALBUM, "Discovery", "Daft Punk"),
            CollectionRef("x", Source.YOUTUBE_MUSIC, CollectionType.ARTIST, "Muse"),
        )
        assertEquals(refs, refs.matchingRefs(""))
        assertEquals(listOf("a"), refs.matchingRefs("punk").map { it.id })
        assertEquals(listOf("p"), refs.matchingRefs("road").map { it.id })
        assertEquals(listOf("x"), refs.matchingRefs("muse").map { it.id })
    }
}
