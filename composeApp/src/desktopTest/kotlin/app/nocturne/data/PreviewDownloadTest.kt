package app.nocturne.data

import app.nocturne.AppDirs
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// A 30 s preview must never be downloaded or exported as if it were the song.
class PreviewDownloadTest {
    private val track = Track("3135556", Source.DEEZER, "One More Time")

    private fun downloads(): Downloads {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-previews-" + System.nanoTime()).apply { mkdirs() }
        return Downloads(CoroutineScope(SupervisorJob() + Dispatchers.Default)) { ResolvedStream("https://example.invalid/preview.mp3", "audio/mpeg", preview = true) }
    }

    @Test
    fun downloadFailsWithAClearReason() = runBlocking {
        val d = downloads()
        d.enqueue(listOf(track))
        withTimeout(5_000) { while (track.key !in d.errors.value) delay(20) }
        assertFalse(d.isDownloaded(track))
        assertTrue("30-second preview" in d.errors.value.getValue(track.key))
    }

    @Test
    fun exportFailsWithAClearReason() = runBlocking {
        val d = downloads()
        val toasts = Collections.synchronizedList(mutableListOf<String>())
        d.export(track) { toasts += it }
        withTimeout(5_000) { while (toasts.none { "preview" in it }) delay(20) }
        assertTrue(toasts.none { it.startsWith("Saved") })
    }
}
