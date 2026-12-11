package app.nocturne.source

import app.nocturne.model.Source
import app.nocturne.model.Track
import io.ktor.http.HttpMethod
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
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

    private val s3 = Track("s3", Source.SPOTIFY, "Three", durationMs = 200_000)
    private val s4 = Track("s4", Source.SPOTIFY, "Four", durationMs = 200_000)
    private val d1 = Track("d1", Source.SPOTIFY, "Album one", durationMs = 200_000)
    private val d2 = Track("d2", Source.SPOTIFY, "Album two", durationMs = 200_000)

    private fun noBareCommands(api: FakeSpotifyApi) =
        assertTrue(api.writes.all { "device_id=" in it }, "a command went out without device_id: ${api.writes}")

    @Test
    fun aStaleDeviceNeverStartsMusicElsewhere() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        // the phone's app is gone; only a TV elsewhere is around
        api.devices = listOf("tv" to "TV")
        val e = runCatching { c.command("play") }.exceptionOrNull()
        assertIs<SourceUnavailableException>(e)
        noBareCommands(api)
        assertTrue(api.writes.none { "device_id=tv" in it }, api.writes.toString())
        // and a fresh start the same way: it throws, so the copy here takes over
        api.devices = listOf("tv" to "TV")
        assertIs<SourceUnavailableException>(runCatching { SpotifyConnect(api, { true }, kinds = setOf("smartphone")).start(listOf(s2), 0, true) }.exceptionOrNull())
        noBareCommands(api)
    }

    @Test
    fun pauseAndVolumeFindTheAppAgainAfterA404() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        // the app restarted under a new id
        api.devices = listOf("phone2" to "Smartphone")
        api.calls.clear()
        c.command("pause")
        assertEquals(listOf("PUT me/player/pause?device_id=phone", "PUT me/player/pause?device_id=phone2"), api.writes)
        assertFalse(api.isPlaying)

        api.devices = listOf("phone3" to "Smartphone")
        api.calls.clear()
        c.command("vol", vol = 0.5f)
        assertEquals(listOf("PUT me/player/volume?volume_percent=50&device_id=phone2", "PUT me/player/volume?volume_percent=50&device_id=phone3"), api.writes)
        // no app at all: a volume change is just lost, Spotify isn't blocked for it
        api.devices = emptyList()
        c.command("vol", vol = 0.4f)
        assertTrue(c.handles(s1))
        noBareCommands(api)
    }

    @Test
    fun pausingSomethingAlreadyPausedIsFine() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        api.pauseAnswer = 403
        api.calls.clear()
        c.command("pause")
        assertEquals(1, api.writes.size)
        assertTrue(c.handles(s1))
    }

    @Test
    fun aQueuedSongForThisRunPlaysAsPlanned() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1, s2), 0, true)
        assertTrue(c.enqueue(s3))
        api.finish()
        assertEquals("s3", c.poll()?.trackId)
        assertTrue(api.calls.none { it.startsWith("POST me/player/next") })
    }

    // Scenario A: s3 was queued in Spotify, then Next started s3 itself; Spotify would play it a second time
    @Test
    fun aLeftoverOfTheSongJustPlayedIsSkipped() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1, s2), 0, true)
        assertTrue(c.enqueue(s3))
        c.start(listOf(s3, s4), 0, true)
        assertEquals("s3", c.poll()?.trackId)
        api.progress = 199_000
        assertEquals("s3", c.poll()?.trackId)
        api.finish()
        assertEquals("s3", api.playing) // Spotify's own queue
        assertNull(c.poll(), "the leftover must not be reported")
        assertEquals(1, api.calls.count { it.startsWith("POST me/player/next?device_id=phone") })
        assertEquals("s4", c.poll()?.trackId)
        // a seek back to the start of a song isn't mistaken for it
        api.progress = 150_000
        c.poll()
        c.command("seek", 0)
        api.progress = 0
        assertEquals("s4", c.poll()?.trackId)
        assertEquals(1, api.calls.count { it.startsWith("POST me/player/next") })
    }

    // Scenario B: s3 was queued, then another album was picked; after its first song Spotify plays s3
    @Test
    fun aLeftoverAfterAnotherAlbumIsSkipped() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1, s2), 0, true)
        assertTrue(c.enqueue(s3))
        c.start(listOf(d1, d2), 0, true)
        assertEquals("d1", c.poll()?.trackId)
        api.finish()
        assertEquals("s3", api.playing)
        assertNull(c.poll())
        assertEquals("d2", c.poll()?.trackId)
        assertEquals(1, api.calls.count { it.startsWith("POST me/player/next") })
        noBareCommands(api)
    }

    @Test
    fun aStartIsOrderedWithCommandsAndDropsOnesForTheSongBefore() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        api.calls.clear()
        api.slowWrites = 300
        val jobs = listOf(
            async { c.command("vol", vol = 0.3f) },
            // meant for s1, still waiting when s2 starts
            async { delay(20); c.command("seek", 90_000) },
            async { delay(40); c.start(listOf(s2), 0, true) },
            // meant for s2: goes out after its start
            async { delay(60); c.command("pause") },
        )
        jobs.forEach { it.await() }
        val sent = api.writes.map { it.substringBefore("?") }
        assertEquals(listOf("PUT me/player/volume", "PUT me/player/play", "PUT me/player/pause"), sent, api.writes.toString())
    }

    @Test
    fun aRateLimitBacksOffInsteadOfLookingGone() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"))
        c.start(listOf(s1), 0, true)
        api.limited = 3
        val e = runCatching { c.poll() }.exceptionOrNull()
        assertIs<app.nocturne.player.ExternalBusy>(e)
        assertTrue(e.retryInMs in 2_000..3_000, "${e.retryInMs}")
        // no new request before the wait is over
        val before = api.calls.size
        assertIs<app.nocturne.player.ExternalBusy>(runCatching { c.poll() }.exceptionOrNull())
        assertEquals(before, api.calls.size)
    }

    @Test
    fun aFailedStartLeavesTheUsersOwnSongAlone() = runBlocking {
        val api = FakeSpotifyApi()
        // a fast clock, so the start gives up quickly
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"), now = { System.currentTimeMillis() * 10 })
        api.deaf = true
        api.playing = "mine"
        api.isPlaying = true
        assertIs<SourceUnavailableException>(runCatching { c.start(listOf(s1), 0, true) }.exceptionOrNull())
        delay(5_500)
        assertTrue(api.calls.none { it.startsWith("PUT me/player/pause") }, api.calls.toString())
        assertTrue(api.isPlaying)
    }

    @Test
    fun aFailedStartPausesItsOwnSongIfItTurnsUpLate() = runBlocking {
        val api = FakeSpotifyApi()
        val c = SpotifyConnect(api, { true }, kinds = setOf("smartphone"), now = { System.currentTimeMillis() * 10 })
        api.deaf = true
        assertIs<SourceUnavailableException>(runCatching { c.start(listOf(s1), 0, true) }.exceptionOrNull())
        // it starts after all
        api.playing = "s1"
        api.isPlaying = true
        delay(2_500)
        assertTrue(api.calls.any { it.startsWith("PUT me/player/pause?device_id=phone") }, api.calls.toString())
    }
}
