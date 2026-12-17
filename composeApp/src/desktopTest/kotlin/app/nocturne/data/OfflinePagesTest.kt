package app.nocturne.data

import app.nocturne.AppDirs
import app.nocturne.FileStore
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflinePagesTest {
    private fun fresh() = runBlocking {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-pages-" + System.nanoTime()).apply { mkdirs() }
        OfflinePages.reload()
    }

    private fun ref(id: String) = CollectionRef(id, Source.YOUTUBE_MUSIC, CollectionType.PLAYLIST, "List $id")
    private fun tracks(vararg ids: String) = ids.map { Track(it, Source.YOUTUBE_MUSIC, it.uppercase()) }

    @Test fun keepsOrderAndOpensByScreenRef() = runBlocking {
        fresh()
        val asked = CollectionRef("VLabc", Source.YOUTUBE_MUSIC, CollectionType.PLAYLIST, "Chill")
        val tracks = tracks("c", "a", "b")
        OfflinePages.save(CollectionPage(asked.copy(id = "abc", title = "Chill mix"), tracks), asked)
        val back = OfflinePages.load(asked)!!
        assertEquals(listOf("c", "a", "b"), back.tracks.map { it.id })
        assertEquals("Chill mix", back.ref.title)
        assertEquals(asked.key, OfflinePages.entries.value.first().ref.key)
        val artist = asked.copy(id = "UC1", type = CollectionType.ARTIST)
        OfflinePages.save(CollectionPage(artist, tracks), artist)
        assertNull(OfflinePages.load(artist))
    }

    @Test fun downloadedListsAreNeverEvicted() = runBlocking {
        fresh()
        val kept = ref("kept")
        val withSongs = ref("songs")
        OfflinePages.save(CollectionPage(kept, tracks("k1")), kept, pin = true)
        OfflinePages.save(CollectionPage(withSongs, tracks("s1", "s2")), withSongs, downloaded = setOf(tracks("s2")[0].key))
        val first = ref("loose0")
        OfflinePages.save(CollectionPage(first, tracks("x")), first, downloaded = emptySet())
        // every later open goes to the front; 320 more lists push the loose ones out
        repeat(320) { i -> OfflinePages.save(CollectionPage(ref("n$i"), tracks("t$i")), ref("n$i"), downloaded = emptySet()) }
        val all = OfflinePages.entries.value
        assertTrue(all.any { it.ref.key == kept.key && it.pinned })
        assertTrue(all.any { it.ref.key == withSongs.key && it.pinned })
        assertNotNull(OfflinePages.load(kept))
        assertNotNull(OfflinePages.load(withSongs))
        assertNull(OfflinePages.load(first))
        assertEquals(300, all.count { !it.pinned })
        // the Downloads tab looks at pinned lists even when they're far down the index
        val shown = OfflinePages.candidates().map { it.ref.key }
        assertTrue(kept.key in shown && withSongs.key in shown)
        // re-opening a pinned list keeps the pin
        OfflinePages.save(CollectionPage(kept, tracks("k1", "k2")), kept, downloaded = emptySet())
        assertTrue(OfflinePages.entries.value.first().pinned)
    }

    @Test fun pinsSurviveARestartAndOldIndexesStillLoad() = runBlocking {
        fresh()
        val a = ref("a")
        val b = ref("b")
        OfflinePages.save(CollectionPage(a, tracks("1")), a, downloaded = emptySet())
        OfflinePages.save(CollectionPage(b, tracks("2")), b, downloaded = emptySet())
        OfflinePages.pin(listOf(a.key))
        OfflinePages.flush()
        OfflinePages.reload()
        assertEquals(listOf(b.key to false, a.key to true), OfflinePages.entries.value.map { it.ref.key to it.pinned })

        // the index used to be a plain list of refs
        FileStore.write("offline_pages.json", Json.encodeToString(ListSerializer(CollectionRef.serializer()), listOf(a, b)))
        OfflinePages.reload()
        assertEquals(listOf(a.key, b.key), OfflinePages.entries.value.map { it.ref.key })
        assertFalse(OfflinePages.entries.value.any { it.pinned })
    }

    @Test fun songKeysAreReadFromDiskOnce() = runBlocking {
        fresh()
        val a = ref("cached")
        OfflinePages.save(CollectionPage(a, tracks("1", "2")), a, downloaded = emptySet())
        OfflinePages.flush()
        OfflinePages.reload()
        assertEquals(2, OfflinePages.trackKeys(a)?.size)
        // the page file is gone, the cached keys answer
        FileStore.delete(OfflinePagesTestFiles.page(a))
        assertEquals(2, OfflinePages.trackKeys(a)?.size)
    }

    @Test fun listsThatArentSavedHaveNoKeys() = runBlocking {
        fresh()
        val a = ref("saved")
        OfflinePages.save(CollectionPage(a, tracks("1")), a, downloaded = emptySet())
        assertNull(OfflinePages.trackKeys(ref("never")))
        assertNull(OfflinePages.trackKeys(a.copy(type = CollectionType.ARTIST)))
        assertEquals(1, OfflinePages.trackKeys(a)?.size)
    }

    @Test fun concurrentSavesLeaveTheLatestIndexOnDisk() = runBlocking {
        fresh()
        (0 until 40).map { i ->
            async(Dispatchers.Default) { OfflinePages.save(CollectionPage(ref("c$i"), tracks("t$i")), ref("c$i"), downloaded = emptySet()) }
        }.awaitAll()
        OfflinePages.flush()
        val onDisk = Json.decodeFromString(ListSerializer(OfflineEntry.serializer()), FileStore.read("offline_pages.json")!!)
        assertEquals(OfflinePages.entries.value, onDisk)
        assertEquals(40, onDisk.size)
    }
}

private object OfflinePagesTestFiles {
    fun page(ref: CollectionRef) = "page_${app.nocturne.sha1Hex(ref.key)}.json"
}
