package app.nocturne.source

import app.nocturne.PlatformKind
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.platformKind
import app.nocturne.player.ExternalPlayer
import app.nocturne.player.ExternalState
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The few Web API calls Connect makes (me/player…); a fake stands in for it in tests. */
interface ConnectApi {
    val signedIn: Boolean
    /** Changes with every sign-in, so a fresh sign-in gets a fresh try. */
    val session: Int
    suspend fun call(method: HttpMethod, path: String, body: String? = null): ConnectReply
}

class ConnectReply(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
}

/**
 * Spotify Connect: the official Spotify app on this device plays the real recording, Nocturne steers it
 * through the Web API. Spotify allows this with Premium only; anything else falls back to the YouTube Music copy.
 */
class SpotifyConnect(
    private val api: ConnectApi,
    private val enabled: () -> Boolean,
    private val kinds: Set<String> = if (platformKind == PlatformKind.DESKTOP) setOf("computer") else setOf("smartphone", "tablet"),
    private val now: () -> Long = ::nowMillis,
) : ExternalPlayer {
    constructor(spotify: SpotifyProvider, enabled: () -> Boolean) : this(spotify.connectApi, enabled)

    override val name = "Spotify"
    private val json = Json { ignoreUnknownKeys = true }
    // Premium missing or old sign-in without playback rights: stop asking until the next sign-in
    @kotlin.concurrent.Volatile private var blockedFor: Int? = null
    // looked up once and kept; a 404 looks it up again
    @kotlin.concurrent.Volatile private var device: String? = null
    // loaded paused (restored queue): nothing is sent to Spotify until play
    @kotlin.concurrent.Volatile private var pending: Pair<List<Track>, Long>? = null
    // no Spotify app around: play here without asking Spotify again for a while
    @kotlin.concurrent.Volatile private var noAppUntil = 0L
    // one command at a time, in order; a newer one of the same kind replaces one still waiting
    private val lock = Mutex()
    private val gate = Mutex()
    private val gens = IntArray(3)

    override fun handles(track: Track) = track.source == Source.SPOTIFY && enabled() && api.signedIn && blockedFor != api.session &&
        now() >= noAppUntil

    private fun noApp(): Nothing {
        device = null
        pending = null
        noAppUntil = now() + 120_000
        throw SourceUnavailableException(t("Open the Spotify app on this device for the original Spotify audio. Playing the same recording from YouTube Music for now."))
    }

    override suspend fun start(tracks: List<Track>, ms: Long, play: Boolean) {
        if (tracks.isEmpty()) return
        if (!play) {
            if (device == null) device = pickDevice()
            pending = tracks to ms
            return
        }
        pending = null
        // the songs after it go along, so Spotify moves on by itself without a gap
        val body = JsonObject(mapOf(
            "uris" to JsonArray(tracks.map { JsonPrimitive("spotify:track:${it.id}") }),
            "position_ms" to JsonPrimitive(ms.coerceAtLeast(0)),
        )).toString()
        val id = device ?: pickDevice().also { device = it }
        var r = api.call(HttpMethod.Put, "me/player/play?device_id=$id", body)
        if (r.code == 404) {
            device = pickDevice()
            r = api.call(HttpMethod.Put, "me/player/play?device_id=$device", body)
        }
        check(r)
        // Spotify says yes to a device that went away; only believe it once the song is really on
        val deadline = now() + START_WAIT_MS
        try {
            while (now() < deadline) {
                delay(250)
                val st = runCatching { poll() }.getOrNull()
                if (st?.trackId == tracks.first().id) return
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            quiet(tracks.first().id, atOnce = false); throw e
        }
        // given up: it plays here now, so Spotify must not start on top of it
        quiet(tracks.first().id, atOnce = true)
        noApp()
    }

    override suspend fun command(op: String, ms: Long, vol: Float) {
        val group = when (op) { "play", "pause" -> 0; "seek" -> 1; "vol" -> 2; else -> return }
        val mine = gate.withLock { ++gens[group] }
        lock.withLock {
            if (gate.withLock { gens[group] } != mine) return
            pending?.let { (tracks, at) ->
                when (op) {
                    "play" -> start(tracks, at, true)
                    "seek" -> pending = tracks to ms
                }
                return
            }
            val path = when (op) {
                "play" -> "me/player/play"
                "pause" -> "me/player/pause"
                "seek" -> "me/player/seek?position_ms=${ms.coerceAtLeast(0)}"
                else -> "me/player/volume?volume_percent=${(vol * 100).toInt().coerceIn(0, 100)}"
            }
            fun withDevice(d: String?) = if (d == null) path else path + (if ('?' in path) "&" else "?") + "device_id=$d"
            var r = api.call(HttpMethod.Put, withDevice(device), null)
            // pausing something already paused is fine
            if (op == "pause" && r.code in setOf(403, 404)) return
            // the app restarted under a new id: look it up once more
            if (r.code == 404 && op != "vol") {
                device = runCatching { pickDevice() }.getOrNull() ?: device
                r = api.call(HttpMethod.Put, withDevice(device), null)
            }
            check(r)
        }
    }

    override suspend fun enqueue(track: Track): Boolean {
        val id = device ?: return false
        if (pending != null) return false
        return lock.withLock {
            val uri = "spotify:track:${track.id}".encodeURLParameter()
            runCatching { api.call(HttpMethod.Post, "me/player/queue?uri=$uri&device_id=$id", null).ok }.getOrDefault(false)
        }
    }

    // it may still start late: make sure it doesn't play over the copy here
    // only while it's still the song given up on: a quick skip to another Spotify song must keep playing
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    private fun quiet(trackId: String, atOnce: Boolean) {
        val id = device ?: return
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.NonCancellable) {
            runCatching {
                if (atOnce) api.call(HttpMethod.Put, "me/player/pause?device_id=$id", null)
                for (wait in longArrayOf(1500, 3500)) {
                    delay(wait)
                    if (pending == null && poll()?.let { it.trackId == trackId && it.playing } == true) api.call(HttpMethod.Put, "me/player/pause?device_id=$id", null)
                }
            }
        }
    }

    override suspend fun poll(): ExternalState? {
        pending?.let { (tracks, at) -> return ExternalState(tracks.first().id, at, tracks.first().durationMs, false) }
        val sent = now()
        val r = api.call(HttpMethod.Get, "me/player?market=from_token", null)
        val rtt = (now() - sent).coerceIn(0, 5000)
        if (r.code == 204 || !r.ok) return null
        val o = runCatching { json.parseToJsonElement(r.body) }.getOrNull() ?: return null
        val playing = o.path("is_playing").bool ?: false
        val duration = o.path("item", "duration_ms").num ?: 0
        // the position was read about half the round trip ago
        val pos = (o.path("progress_ms").num ?: 0) + if (playing) rtt / 2 else 0
        return ExternalState(
            // a relinked song reports another id; the one asked for is in linked_from
            trackId = o.path("item", "linked_from", "id").str ?: o.path("item", "id").str,
            positionMs = if (duration > 0) pos.coerceAtMost(duration) else pos,
            durationMs = duration,
            playing = playing,
        )
    }

    // the device that is already playing, else the Spotify app on this kind of device
    private suspend fun pickDevice(): String {
        val r = api.call(HttpMethod.Get, "me/player/devices", null)
        check(r)
        val list = runCatching { json.parseToJsonElement(r.body).path("devices").arr.orEmpty() }.getOrDefault(emptyList())
            .filter { it.path("is_restricted").bool != true && it.path("id").str != null }
        // only the app on this kind of device: never send the sound off to a phone or speaker elsewhere
        val here = list.filter { it.path("type").str?.lowercase() in kinds }
        val d = here.firstOrNull { it.path("is_active").bool == true } ?: here.firstOrNull()
        return d.path("id").str ?: noApp()
    }

    private fun check(r: ConnectReply) {
        if (r.ok) return
        val err = runCatching { json.parseToJsonElement(r.body).path("error") }.getOrNull()
        val reason = err.path("reason").str.orEmpty()
        val msg = err.path("message").str ?: r.body.take(160)
        val code = r.code
        when {
            reason == "PREMIUM_REQUIRED" || msg.contains("premium", true) -> {
                blockedFor = api.session
                throw SourceUnavailableException(t("The original Spotify audio needs Spotify Premium. Playing the same recording from YouTube Music."))
            }
            code == 401 || msg.contains("scope", true) || msg.contains("permissions missing", true) -> {
                blockedFor = api.session
                throw SourceUnavailableException(t("Sign in to Spotify again (Settings → Accounts) to play the original Spotify audio."))
            }
            code == 404 || reason == "NO_ACTIVE_DEVICE" -> noApp()
            else -> throw SourceUnavailableException("Spotify: $msg")
        }
    }

    companion object {
        const val START_WAIT_MS = 6000L
    }
}
