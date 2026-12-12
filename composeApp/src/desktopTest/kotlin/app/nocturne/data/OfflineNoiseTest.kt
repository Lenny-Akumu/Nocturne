package app.nocturne.data

import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.source.MusicProvider
import app.nocturne.source.NotInPlaylistException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineNoiseTest {
    private val min = 60_000L

    // --- backoff ---

    @Test fun backoffDoublesUpToHalfAnHour() {
        val b = NetBackoff()
        assertEquals(2 * min, b.delayMs())
        val waits = (1..8).map { b.failed(); b.delayMs() }
        assertEquals(listOf(2, 4, 8, 16, 30, 30, 30, 30).map { it * min }, waits)
    }

    @Test fun backoffLogsOncePerStep() {
        val b = NetBackoff()
        val logs = (1..10).map { b.failed() }
        // 2, 4, 8, 16, 30 min: then quiet at the cap
        assertEquals(listOf(true, true, true, true, true, false, false, false, false, false), logs)
    }

    @Test fun backoffResetStartsOver() {
        val b = NetBackoff()
        repeat(4) { b.failed() }
        b.reset()
        assertFalse(b.active)
        assertEquals(45_000L, b.delayMs(normal = 45_000L))
        assertTrue(b.failed())
        assertEquals(2 * min, b.delayMs())
    }

    @Test fun unreachableIsOfflineAndTimeoutsOnly() {
        assertTrue(NetErrors.unreachable(UnknownHostException("Unable to resolve host \"x.supabase.co\"")))
        assertTrue(NetErrors.unreachable(java.net.SocketTimeoutException("timeout")))
        assertTrue(NetErrors.unreachable(RuntimeException("wrapped", java.net.ConnectException("refused"))))
        assertFalse(NetErrors.unreachable(Cloud.CloudError(500, null, "Error 500")))
        assertFalse(NetErrors.unreachable(CancellationException("StandaloneCoroutine was cancelled")))
    }

    // --- toast dedupe ---

    @Test fun sameToastInABurstShowsOnce() {
        val g = ToastGate()
        val shown = (0 until 13).count { i -> g.allow("Couldn't find this artist", now = 1_000L + i * 200) }
        assertEquals(1, shown)
    }

    @Test fun sameToastAgainLaterShows() {
        val g = ToastGate()
        assertTrue(g.allow("No lyrics found", 0))
        assertFalse(g.allow("No lyrics found", 2_999))
        assertTrue(g.allow("No lyrics found", 3_500))
    }

    @Test fun stillOnScreenCountsAsRepeat() {
        val g = ToastGate()
        assertTrue(g.allow("A", 0))
        assertFalse(g.allow("A", 10_000, onScreen = true))
    }

    @Test fun differentToastsAllShow() {
        val g = ToastGate()
        assertTrue(g.allow("A", 0))
        assertTrue(g.allow("B", 10))
        assertTrue(g.allow("A", 20))
    }

    // --- cancellation never reaches the user ---

    @Test fun cancellationHasNoUserMessage() {
        val c = CancellationException("StandaloneCoroutine was cancelled")
        assertNull(c.userMessage())
        assertNull(RuntimeException("boom", c).userMessage())
        assertNull(NetErrors.userMessage(c))
        assertNull(NetErrors.userMessage(IllegalStateException("x", c)))
        assertTrue(c.isCancellation())
        assertTrue(RuntimeException(c).isCancellation())
        assertFalse(RuntimeException("boom").isCancellation())
    }

    @Test fun cancelledJobTextIsNeverTheMessage() = runBlocking {
        val job = async { delay(10_000) }
        job.cancel()
        val e = assertNotNull(runCatching { job.await() }.exceptionOrNull())
        assertTrue("was cancelled" in e.message.orEmpty())
        assertNull(e.userMessage())
        assertFalse("cancelled" in NetErrors.message(e))
        assertTrue(NetErrors.looksCancelled("No se pudo quitar: StandaloneCoroutine was cancelled"))
        assertTrue(NetErrors.looksCancelled("Job was cancelled"))
        assertFalse(NetErrors.looksCancelled("Removed from playlist"))
    }

    @Test fun timeoutGetsFriendlyText() = runBlocking {
        val e = runCatching { withTimeout(1) { delay(1_000) } }.exceptionOrNull()
        assertTrue(e is TimeoutCancellationException)
        val m = assertNotNull(e.userMessage())
        assertFalse("Timed out waiting" in m)
    }

    @Test fun ordinaryErrorsKeepTheirText() {
        assertEquals("Not signed in", IllegalStateException("Not signed in").userMessage())
        assertNull(RuntimeException("  ").userMessage())
    }

    // --- remove from a playlist once ---

    private class Playlist(var songs: MutableList<String>, val gate: CompletableDeferred<Unit>? = null) : MusicProvider {
        override val source = Source.YOUTUBE_MUSIC
        val removals = CopyOnWriteArrayList<String>()
        override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> = emptyList()
        override suspend fun collection(ref: CollectionRef): CollectionPage = error("not here")
        override suspend fun stream(track: Track, quality: app.nocturne.model.AudioQuality): ResolvedStream = error("not here")
        override suspend fun removeFromPlaylist(playlistId: String, track: Track) {
            removals += track.id
            gate?.await()
            if (!songs.remove(track.id)) throw NotInPlaylistException()
        }
    }

    private val ref = CollectionRef("PL1", Source.YOUTUBE_MUSIC, CollectionType.PLAYLIST, "MÚSICAS")
    private fun song(id: String) = Track(id, Source.YOUTUBE_MUSIC, "Song $id")

    @Test fun secondRemoveWhileFirstRunsIsIgnored() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val p = Playlist(mutableListOf("a", "b"), gate)
        val notes = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val rp = RemotePlaylists(scope, { listOf(p) }, { p }, { notes += it })
        val first = rp.remove(ref, song("a"))
        val second = rp.remove(ref, song("a"))
        assertNotNull(first)
        assertNull(second)
        assertEquals(setOf(song("a").key), rp.hidden.value[ref.key])
        gate.complete(Unit)
        first.join()
        assertEquals(listOf("a"), p.removals.toList())
        assertEquals(listOf("b"), p.songs)
        assertTrue(notes.isEmpty(), "notes: $notes")
        assertEquals(1, rp.revisions.value[ref.key])
    }

    @Test fun notInPlaylistCountsAsRemoved() = runBlocking {
        val p = Playlist(mutableListOf("b"))
        val notes = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val rp = RemotePlaylists(scope, { listOf(p) }, { p }, { notes += it })
        rp.remove(ref, song("a"))!!.join()
        assertTrue(notes.isEmpty(), "notes: $notes")
        // stays hidden: it's gone over there
        assertEquals(setOf(song("a").key), rp.hidden.value[ref.key])
    }

    @Test fun realFailureShowsTheRowAgain() = runBlocking {
        val p = object : MusicProvider by Playlist(mutableListOf()) {
            override suspend fun removeFromPlaylist(playlistId: String, track: Track) = throw IllegalStateException("Not signed in")
        }
        val notes = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val rp = RemotePlaylists(scope, { listOf(p) }, { p }, { notes += it })
        rp.remove(ref, song("a"))!!.join()
        assertNull(rp.hidden.value[ref.key])
        assertEquals(1, notes.size)
        assertTrue("Not signed in" in notes.single())
        // and it can be tried again
        assertNotNull(rp.remove(ref, song("a")))
        Unit
    }
}
