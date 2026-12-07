package app.nocturne.source

import app.nocturne.PlatformKind
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.platformKind
import app.nocturne.player.ExternalPlayer
import app.nocturne.player.ExternalState
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Spotify Connect: the official Spotify app on this device plays the real recording, Nocturne steers it
 * through the Web API. Spotify allows this with Premium only; anything else falls back to the YouTube Music copy.
 */
class SpotifyConnect(private val spotify: SpotifyProvider, private val enabled: () -> Boolean) : ExternalPlayer {
    override val name = "Spotify"
    private val json = Json { ignoreUnknownKeys = true }
    // Premium missing or old sign-in without playback rights: stop asking until the next sign-in
    @kotlin.concurrent.Volatile private var blockedFor: Int? = null
    private var device: String? = null
    // loaded paused (restored queue): nothing is sent to Spotify until play
    private var pending: Pair<List<Track>, Long>? = null
    // no Spotify app around: play here without asking Spotify again for a while
    @kotlin.concurrent.Volatile private var noAppUntil = 0L

    override fun handles(track: Track) = track.source == Source.SPOTIFY && enabled() && spotify.isSignedIn && blockedFor != spotify.session &&
        app.nocturne.nowMillis() >= noAppUntil

    private fun noApp(): Nothing {
        device = null
        pending = null
        noAppUntil = app.nocturne.nowMillis() + 120_000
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
        val body = JsonObject(mapOf(
            "uris" to JsonArray(tracks.map { JsonPrimitive("spotify:track:${it.id}") }),
            "position_ms" to JsonPrimitive(ms.coerceAtLeast(0)),
        )).toString()
        val id = device ?: pickDevice().also { device = it }
        var r = spotify.player(HttpMethod.Put, "me/player/play?device_id=$id", body)
        if (r.status.value == 404) {
            device = pickDevice()
            r = spotify.player(HttpMethod.Put, "me/player/play?device_id=$device", body)
        }
        check(r)
        // Spotify says yes to a device that went away; only believe it once the song is really on
        try {
            repeat(15) {
                kotlinx.coroutines.delay(400)
                val st = runCatching { poll() }.getOrNull()
                if (st?.trackId == tracks.first().id) return
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            quiet(tracks.first().id); throw e
        }
        quiet(tracks.first().id)
        noApp()
    }

    override suspend fun command(op: String, ms: Long, vol: Float) {
        pending?.let { (tracks, at) ->
            when (op) {
                "play" -> start(tracks, at, true)
                "seek" -> pending = tracks to ms
            }
            return
        }
        val dev = device?.let { "device_id=$it" }
        val path = when (op) {
            "play" -> "me/player/play"
            "pause" -> "me/player/pause"
            "seek" -> "me/player/seek?position_ms=${ms.coerceAtLeast(0)}"
            "vol" -> "me/player/volume?volume_percent=${(vol * 100).toInt().coerceIn(0, 100)}"
            else -> return
        }
        val full = if (dev == null) path else path + (if ('?' in path) "&" else "?") + dev
        val r = spotify.player(HttpMethod.Put, full, null)
        // pausing something already paused is fine
        if (op == "pause" && r.status.value in setOf(403, 404)) return
        check(r)
    }

    // it may still start late: make sure it doesn't play over the copy here
    // only while it's still the song given up on: a quick skip to another Spotify song must keep playing
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    private fun quiet(trackId: String) {
        val id = device ?: return
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.NonCancellable) {
            runCatching {
                kotlinx.coroutines.delay(1500)
                if (pending == null && poll()?.trackId == trackId) spotify.player(HttpMethod.Put, "me/player/pause?device_id=$id", null)
            }
        }
    }

    override suspend fun poll(): ExternalState? {
        pending?.let { (tracks, at) -> return ExternalState(tracks.first().id, at, tracks.first().durationMs, false) }
        val r = spotify.player(HttpMethod.Get, "me/player?market=from_token", null)
        if (r.status.value == 204 || !r.status.isSuccess()) return null
        val o = runCatching { json.parseToJsonElement(r.bodyAsText()) }.getOrNull() ?: return null
        return ExternalState(
            // a relinked song reports another id; the one asked for is in linked_from
            trackId = o.path("item", "linked_from", "id").str ?: o.path("item", "id").str,
            positionMs = o.path("progress_ms").num ?: 0,
            durationMs = o.path("item", "duration_ms").num ?: 0,
            playing = o.path("is_playing").bool ?: false,
        )
    }

    // the device that is already playing, else the Spotify app on this kind of device
    private suspend fun pickDevice(): String {
        val r = spotify.player(HttpMethod.Get, "me/player/devices", null)
        check(r)
        val list = runCatching { json.parseToJsonElement(r.bodyAsText()).path("devices").arr.orEmpty() }.getOrDefault(emptyList())
            .filter { it.path("is_restricted").bool != true && it.path("id").str != null }
        // only the app on this kind of device: never send the sound off to a phone or speaker elsewhere
        val kinds = if (platformKind == PlatformKind.DESKTOP) setOf("computer") else setOf("smartphone", "tablet")
        val here = list.filter { it.path("type").str?.lowercase() in kinds }
        val d = here.firstOrNull { it.path("is_active").bool == true } ?: here.firstOrNull()
        return d.path("id").str ?: noApp()
    }

    private suspend fun check(r: HttpResponse) {
        if (r.status.isSuccess()) return
        val text = runCatching { r.bodyAsText() }.getOrDefault("")
        val err = runCatching { json.parseToJsonElement(text).path("error") }.getOrNull()
        val reason = err.path("reason").str.orEmpty()
        val msg = err.path("message").str ?: text.take(160)
        val code = r.status.value
        when {
            reason == "PREMIUM_REQUIRED" || msg.contains("premium", true) -> {
                blockedFor = spotify.session
                throw SourceUnavailableException(t("The original Spotify audio needs Spotify Premium. Playing the same recording from YouTube Music."))
            }
            code == 401 || msg.contains("scope", true) || msg.contains("permissions missing", true) -> {
                blockedFor = spotify.session
                throw SourceUnavailableException(t("Sign in to Spotify again (Settings → Accounts) to play the original Spotify audio."))
            }
            code == 404 || reason == "NO_ACTIVE_DEVICE" -> noApp()
            else -> throw SourceUnavailableException("Spotify: $msg")
        }
    }
}
