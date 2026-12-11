package app.nocturne.source

import app.nocturne.model.Source
import app.nocturne.model.Track
import io.ktor.http.HttpMethod
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Connect against a fake Web API: what gets sent, how often, and in which order.
class SpotifyConnectTest {
    private class FakeApi : ConnectApi {
        override val signedIn = true
        override val session = 1
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        @Volatile var playing: String? = null
        @Volatile var progress = 0L
        @Volatile var isPlaying = false
        @Volatile var lag = 0L
        @Volatile var slowWrites = 0L

        override suspend fun call(method: HttpMethod, path: String, body: String?): ConnectReply {
            calls += "${method.value} $path"
            return when {
                path == "me/player/devices" -> ConnectReply(200, """{"devices":[
                    {"id":"tv","type":"TV","is_active":true},{"id":"phone","type":"Smartphone","is_active":false}]}""")
                path.startsWith("me/player?") -> {
                    delay(lag)
                    val id = playing ?: return ConnectReply(204, "")
                    ConnectReply(200, """{"is_playing":$isPlaying,"progress_ms":$progress,"item":{"id":"$id","duration_ms":200000}}""")
                }
                path.startsWith("me/player/play") -> {
                    delay(slowWrites)
                    body?.let { playing = Regex("spotify:track:(\\w+)").find(it)?.groupValues?.get(1) }
                    isPlaying = true
                    ConnectReply(204, "")
                }
                else -> { delay(slowWrites); ConnectReply(204, "") }
            }
        }
    }

    private val s1 = Track("s1", Source.SPOTIFY, "One", durationMs = 200_000)
    private val s2 = Track("s2", Source.SPOTIFY, "Two", durationMs = 200_000)

    @Test
    fun deviceIsLookedUpOnceAndOnlyOnThisKindOfDevice() = runBlocking {
        val api = FakeApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone", "tablet"))
        c.start(listOf(s1, s2), 0, true)
        c.command("pause")
        c.command("play")
        c.command("seek", 5000)
        c.start(listOf(s2), 0, true)
        assertEquals(1, api.calls.count { it.endsWith("me/player/devices") })
        // never the TV that happens to be active elsewhere
        assertTrue(api.calls.filter { it.startsWith("PUT") }.all { it.contains("device_id=phone") }, api.calls.toString())
        // no transfer call before play
        assertTrue(api.calls.none { it == "PUT me/player" })
    }

    @Test
    fun quickSeeksCollapseIntoTheLastOneAndKeepTheirOrder() = runBlocking {
        val api = FakeApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        api.calls.clear()
        api.slowWrites = 150
        val jobs = listOf(
            async { c.command("pause") },
            async { delay(10); c.command("seek", 10_000) },
            async { delay(20); c.command("seek", 20_000) },
            async { delay(30); c.command("seek", 30_000) },
            async { delay(40); c.command("play") },
        )
        jobs.forEach { it.await() }
        val sent = api.calls.filter { it.startsWith("PUT") }
        assertEquals(listOf("PUT me/player/pause?device_id=phone", "PUT me/player/seek?position_ms=30000&device_id=phone", "PUT me/player/play?device_id=phone"), sent)
    }

    @Test
    fun pollCountsTheTimeTheAnswerTook() = runBlocking {
        val api = FakeApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        api.playing = "s1"; api.isPlaying = true; api.progress = 50_000; api.lag = 400
        val st = c.poll()!!
        // half of the ~400 ms round trip
        assertTrue(st.positionMs in 50_150..50_400, "got ${st.positionMs}")
        api.isPlaying = false
        assertEquals(50_000, c.poll()!!.positionMs)
    }

    @Test
    fun nextSongGoesIntoSpotifysQueue() = runBlocking {
        val api = FakeApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        assertTrue(c.enqueue(s2))
        assertTrue(api.calls.any { it == "POST me/player/queue?uri=spotify%3Atrack%3As2&device_id=phone" }, api.calls.toString())
    }
}
