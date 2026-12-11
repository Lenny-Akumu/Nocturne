package app.nocturne.data

import com.sun.net.httpserver.HttpServer
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

// Only requests that are safe to repeat get repeated, and no network fails at once.
class NetRetryTest {
    private val hits = ConcurrentHashMap<String, AtomicInteger>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newFixedThreadPool(4)
        createContext("/") { ex ->
            hits.getOrPut(ex.requestURI.path) { AtomicInteger() }.incrementAndGet()
            ex.requestBody.readAllBytes()
            when {
                ex.requestURI.path.startsWith("/fail") -> { ex.sendResponseHeaders(500, -1); ex.close() }
                // hang up without an answer: the client sees the connection drop
                ex.requestURI.path.startsWith("/drop") -> throw RuntimeException("drop")
                else -> { val b = "ok".toByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
            }
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val http = appHttpClient()

    @AfterTest fun done() { http.close(); server.stop(0) }

    private fun count(path: String) = hits[path]?.get() ?: 0

    @Test fun aFailedPostIsSentOnce() = runBlocking {
        http.post("$base/fail/post") { setBody("add song") }
        assertEquals(1, count("/fail/post"))
        runCatching { http.post("$base/drop/post") { setBody("send message") } }
        assertEquals(1, count("/drop/post"))
    }

    @Test fun aFailedGetIsRetried() = runBlocking {
        http.get("$base/fail/get")
        assertEquals(3, count("/fail/get"))
        runCatching { http.get("$base/drop/get") }
        assertEquals(3, count("/drop/get"))
    }

    @Test fun anIdempotentPostIsRetried() = runBlocking {
        http.post("$base/fail/browse") { attributes.put(Idempotent, true); setBody("{}") }
        assertEquals(3, count("/fail/browse"))
    }

    @Test fun innerTubeOnlyRetriesReads() {
        val reads = app.nocturne.source.InnerTube.READS
        assertTrue("browse" in reads && "next" in reads && "player" in reads && "search" in reads)
        for (edit in listOf("browse/edit_playlist", "playlist/create", "like/like", "like/removelike", "comment/create_comment")) {
            assertTrue(edit !in reads, edit)
        }
    }

    @Test fun noNetworkFailsFast() = runBlocking {
        val t0 = System.nanoTime()
        try {
            http.get("http://nocturne-retry-test.invalid/x")
            fail("resolved a .invalid host")
        } catch (e: Exception) {
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue(NetErrors.noNetwork(e), "$e")
            assertTrue(ms < 1_500, "took $ms ms")
            assertTrue(NetState.offline.value)
            assertTrue(NetErrors.message(e).startsWith("Can't find the server"))
        }
        http.get("$base/ok")
        assertTrue(!NetState.offline.value)
    }
}
