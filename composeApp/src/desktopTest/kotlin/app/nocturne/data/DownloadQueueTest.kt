package app.nocturne.data

import app.nocturne.AppDirs
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Source
import app.nocturne.model.Track
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadQueueTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newFixedThreadPool(4)
        createContext("/song") { ex ->
            val body = ByteArray(200_000) { (it % 251).toByte() }
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}/song"

    @AfterTest fun done() { scope.cancel(); server.stop(0) }

    private fun fresh() {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-dl-" + System.nanoTime()).apply { mkdirs() }
    }

    private fun track(id: String) = Track(id, Source.YOUTUBE_MUSIC, id)

    @Test fun theSameSongTwiceIsFetchedOnce() = runBlocking {
        fresh()
        val resolves = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val d = Downloads(scope) { resolves.incrementAndGet(); gate.await(); ResolvedStream(url, "audio/mp4") }
        val a = track("a")
        assertEquals(1, d.enqueue(listOf(a, a.copy(), a)))
        // racing callers can't claim it again while it's queued
        val start = CountDownLatch(1)
        val added = AtomicInteger()
        val threads = (1..8).map { Thread { start.await(); added.addAndGet(d.enqueue(listOf(a))) }.apply { start() } }
        start.countDown(); threads.forEach { it.join() }
        assertEquals(0, added.get())
        gate.complete(Unit)
        withTimeout(10_000) { while (!d.isDownloaded(a)) delay(20) }
        delay(200)
        assertEquals(1, resolves.get())
        assertEquals(0, d.enqueue(listOf(a)))
    }

    @Test fun aHugeListIsQueuedQuicklyAndFetchedAFewAtATime() = runBlocking {
        fresh()
        val inFlight = AtomicInteger()
        val most = AtomicInteger()
        val never = CompletableDeferred<Unit>()
        val d = Downloads(scope) {
            most.accumulateAndGet(inFlight.incrementAndGet(), ::maxOf)
            try { never.await() } finally { inFlight.decrementAndGet() }
            error("unreachable")
        }
        val tracks = (0 until 5000).map { track("t$it") }
        val t0 = System.nanoTime()
        val added = d.enqueue(tracks)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(5000, added)
        assertEquals(5000, d.progress.value.size)
        assertTrue(ms < 250, "enqueue took $ms ms")
        delay(300)
        assertEquals(2, most.get())
    }

    @Test fun toastsCountOnlyNewSongs() = runBlocking {
        fresh()
        val gate = CompletableDeferred<Unit>()
        val d = Downloads(scope) { gate.await(); ResolvedStream(url, "audio/mp4") }
        assertEquals("Nothing to download", queueOffline(d, emptyList()))
        assertEquals("Nothing to download", queueOffline(d, listOf(Track("f", Source.LOCAL, "file"))))
        val a = track("a"); val b = track("b")
        assertEquals("Downloading 2 songs", queueOffline(d, listOf(a, b, a)))
        assertEquals("Already downloading", queueOffline(d, listOf(a, b)))
        gate.complete(Unit)
        withTimeout(10_000) { while (!d.isDownloaded(a) || !d.isDownloaded(b)) delay(20) }
        assertEquals("Already available offline", queueOffline(d, listOf(a, b)))
        assertEquals("Downloading 1 songs", queueOffline(d, listOf(a, b, track("c"))))
    }

    @Test fun downloadsListIsSavedOnFlush() = runBlocking {
        fresh()
        val d = Downloads(scope) { ResolvedStream(url, "audio/mp4") }
        val a = track("saved")
        d.enqueue(listOf(a))
        withTimeout(10_000) { while (!d.isDownloaded(a)) delay(20) }
        Persist.flushAll()
        val again = Downloads(scope) { error("no") }
        assertTrue(again.isDownloaded(a))
    }
}
