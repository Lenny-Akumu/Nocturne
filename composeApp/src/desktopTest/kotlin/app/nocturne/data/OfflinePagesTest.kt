package app.nocturne.data

import app.nocturne.AppDirs
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OfflinePagesTest {
    @Test fun keepsOrderAndOpensByScreenRef() {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-pages-" + System.nanoTime()).apply { mkdirs() }
        val asked = CollectionRef("VLabc", Source.YOUTUBE_MUSIC, CollectionType.PLAYLIST, "Chill")
        val tracks = listOf("c", "a", "b").map { Track(it, Source.YOUTUBE_MUSIC, it.uppercase()) }
        OfflinePages.save(CollectionPage(asked.copy(id = "abc", title = "Chill mix"), tracks), asked)
        val back = OfflinePages.load(asked)!!
        assertEquals(listOf("c", "a", "b"), back.tracks.map { it.id })
        assertEquals("Chill mix", back.ref.title)
        assertEquals(asked.key, OfflinePages.refs.value.first().key)
        val artist = asked.copy(id = "UC1", type = CollectionType.ARTIST)
        OfflinePages.save(CollectionPage(artist, tracks), artist)
        assertNull(OfflinePages.load(artist))
    }
}
