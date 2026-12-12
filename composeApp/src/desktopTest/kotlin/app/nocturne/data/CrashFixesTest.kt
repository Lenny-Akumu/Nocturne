package app.nocturne.data

import app.nocturne.AppDirs
import app.nocturne.FileStore
import app.nocturne.replaceFile
import app.nocturne.ui.components.occurrenceKeys
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CrashFixesTest {
    private fun dir() = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-crash-" + System.nanoTime()).apply { mkdirs() }

    @Test fun twoWritersNeverRenameEachOthersTempFile() {
        // no shared lock here: like two copies of the app writing sync_stamps.json at once
        val d = dir()
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        repeat(8) { w ->
            pool.execute {
                start.await()
                repeat(60) { i -> runCatching { replaceFile(d, "sync_stamps.json", "{\"w\":$w,\"i\":$i}") }.onFailure { errors += it } }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertTrue(errors.isEmpty(), "failures: ${errors.take(3)}")
        assertTrue(java.io.File(d, "sync_stamps.json").readText().startsWith("{\"w\":"))
        assertTrue(d.listFiles().orEmpty().none { it.name.endsWith(".tmp") }, "temp files left behind")
    }

    @Test fun fileStoreWriteNeverThrows() {
        AppDirs.root = dir()
        // a directory squatting on the name: the move can't succeed, but saving must not crash or pop an error
        java.io.File(AppDirs.root, "busy.json").apply { mkdirs(); java.io.File(this, "x").writeText("x") }
        FileStore.write("busy.json", "{}")
        FileStore.write("ok.json", "{}")
        assertEquals("{}", FileStore.read("ok.json"))
    }

    @Test fun feedsAreUniqueByUrl() {
        val a = PodcastSub("https://anchor.fm/s/1019bfad0/podcast/rss", "Show")
        val dup = a.copy(title = "Show (again)")
        val b = PodcastSub("https://feeds.example/b", "B")
        assertEquals(listOf(a, b), listOf(a, dup, b).uniqueFeeds())
        assertEquals(emptyList(), listOf(a).toggled(dup.copy(feedUrl = " ${a.feedUrl} ")))
        assertEquals(emptyList(), listOf(a, dup).toggled(a))
        assertEquals(listOf(a, b), listOf(a, dup).toggled(b))
    }

    @Test fun repeatedKeysGetAnOccurrenceSuffix() {
        val keys = occurrenceKeys(listOf("x", "y", "x", "x")) { it }
        assertEquals(listOf("x#0", "y#0", "x#1", "x#2"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun stateMadeEarlyIsReadableInLaterSnapshots() {
        // why the desktop warms its UI singletons before any window: state made in the global snapshot
        // after a composition's snapshot was taken can't be read inside it
        val open = Snapshot.takeMutableSnapshot()
        val late = mutableStateOf(false)
        try {
            assertFailsWith<IllegalStateException> { open.enter { late.value } }
        } finally { open.dispose() }
        app.nocturne.warmUiState()
        val later = Snapshot.takeMutableSnapshot()
        try {
            later.enter { app.nocturne.MainWindow.seen; app.nocturne.MainWindow.active }
        } finally { later.dispose() }
    }
}
