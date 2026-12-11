package app.nocturne.source

import app.nocturne.PlatformKind
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.platformKind
import app.nocturne.player.ExternalBusy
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

class ConnectReply(val code: Int, val body: String, val retryAfterSec: Long? = null) {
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
    override val startWaitMs get() = START_WAIT_MS
    private val json = Json { ignoreUnknownKeys = true }
    // Premium missing or old sign-in without playback rights: stop asking until the next sign-in
    @kotlin.concurrent.Volatile private var blockedFor: Int? = null
    // looked up once and kept; a 404 looks it up again
    @kotlin.concurrent.Volatile private var device: String? = null
    // loaded paused (restored queue): nothing is sent to Spotify until play
    @kotlin.concurrent.Volatile private var pending: Pair<List<Track>, Long>? = null
    // no Spotify app around: play here without asking Spotify again for a while
    @kotlin.concurrent.Volatile private var noAppUntil = 0L
    // Spotify said 429: no player reads before this
    @kotlin.concurrent.Volatile private var backoffUntil = 0L
    // one command at a time, in order; a newer one of the same kind replaces one still waiting
    private val lock = Mutex()
    private val gate = Mutex()
    private val gens = IntArray(3)
    // bumped by every start: what was still waiting for an older song is dropped
    @kotlin.concurrent.Volatile private var load = 0

    // Spotify keeps its own queue across new play requests, so what we put there is remembered here
    // (across starts) and skipped when it turns up after Nocturne has moved on.
    private class Queued(val id: String, val load: Int, val at: Long)
    private val queued = ArrayList<Queued>()
    private val qLock = Mutex()
    // what the latest start sent, its first song until it shows up, and the last song seen
    @kotlin.concurrent.Volatile private var run: List<String> = emptyList()
    @kotlin.concurrent.Volatile private var head: String? = null
    @kotlin.concurrent.Volatile private var lastId: String? = null
    @kotlin.concurrent.Volatile private var lastPos = 0L
    @kotlin.concurrent.Volatile private var seekAt = 0L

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
        val mine = gate.withLock { ++load }
        lock.withLock {
            if (load != mine) throw kotlinx.coroutines.CancellationException("a newer song was started")
            if (!play) {
                if (device == null) device = pickDevice() ?: noApp()
                pending = tracks to ms
                return
            }
            send(tracks, ms)
        }
        awaitStart(tracks, mine)
    }

    // under [lock]
    private suspend fun send(tracks: List<Track>, ms: Long) {
        pending = null
        // the songs after it go along, so Spotify moves on by itself without a gap
        val body = JsonObject(mapOf(
            "uris" to JsonArray(tracks.map { JsonPrimitive("spotify:track:${it.id}") }),
            "position_ms" to JsonPrimitive(ms.coerceAtLeast(0)),
        )).toString()
        var id = device ?: (pickDevice() ?: noApp()).also { device = it }
        var r = api.call(HttpMethod.Put, "me/player/play?device_id=$id", body)
        if (r.code == 404) {
            id = pickDevice() ?: noApp()
            device = id
            r = api.call(HttpMethod.Put, "me/player/play?device_id=$id", body)
        }
        check(r)
        run = tracks.map { it.id }
        head = tracks.first().id
        lastId = null
    }

    // Spotify says yes to a device that went away; only believe it once the song is really on
    private suspend fun awaitStart(tracks: List<Track>, mine: Int) {
        val deadline = now() + START_WAIT_MS
        try {
            while (now() < deadline) {
                delay(250)
                if (load != mine) throw kotlinx.coroutines.CancellationException("a newer song was started")
                val st = runCatching { poll() }.getOrNull()
                if (st?.trackId == tracks.first().id) return
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            quiet(tracks.first().id, mine, atOnce = false); throw e
        }
        // given up: it plays here now, so Spotify must not start on top of it
        quiet(tracks.first().id, mine, atOnce = true)
        noApp()
    }

    override suspend fun command(op: String, ms: Long, vol: Float) {
        val group = when (op) { "play", "pause" -> 0; "seek" -> 1; "vol" -> 2; else -> return }
        val mine = gate.withLock { ++gens[group] }
        // a command meant for the song before a new start is dropped
        val forLoad = load
        var started: List<Track>? = null
        lock.withLock {
            if (gate.withLock { gens[group] } != mine || load != forLoad) return
            val p = pending
            if (p != null) {
                when (op) {
                    "play" -> { send(p.first, p.second); started = p.first }
                    "seek" -> pending = p.first to ms
                }
            } else {
                val path = when (op) {
                    "play" -> "me/player/play"
                    "pause" -> "me/player/pause"
                    "seek" -> "me/player/seek?position_ms=${ms.coerceAtLeast(0)}"
                    else -> "me/player/volume?volume_percent=${(vol * 100).toInt().coerceIn(0, 100)}"
                }
                if (op == "seek") seekAt = now()
                // never without device_id: that would steer whatever device is active elsewhere
                fun at(d: String) = path + (if ('?' in path) "&" else "?") + "device_id=$d"
                val id = device ?: (pickDevice() ?: if (op == "vol") return else noApp()).also { device = it }
                var r = api.call(HttpMethod.Put, at(id), null)
                // the app restarted under a new id: look it up once more
                if (r.code == 404) {
                    val d = pickDevice() ?: if (op == "vol") return else noApp()
                    device = d
                    r = api.call(HttpMethod.Put, at(d), null)
                }
                // pausing something already paused is fine
                if (op == "pause" && r.code == 403) return
                // a lost volume change isn't worth blocking Spotify for
                if (op == "vol" && r.code == 404) return
                check(r)
            }
        }
        started?.let { awaitStart(it, forLoad) }
    }

    override suspend fun enqueue(track: Track): Boolean {
        if (pending != null) return false
        val forLoad = load
        return lock.withLock {
            val id = device
            if (id == null || load != forLoad) return@withLock false
            // noted first: a request cut off by a timeout may still have landed
            val entry = Queued(track.id, forLoad, now())
            qLock.withLock {
                queued.removeAll { now() - it.at > QUEUE_KEEP_MS }
                if (queued.size >= 20) queued.removeAt(0)
                queued += entry
            }
            val uri = "spotify:track:${track.id}".encodeURLParameter()
            val ok = runCatching { api.call(HttpMethod.Post, "me/player/queue?uri=$uri&device_id=$id", null).ok }.getOrDefault(false)
            if (!ok) qLock.withLock { queued.remove(entry) }
            ok
        }
    }

    // it may still start late: make sure it doesn't play over the copy here
    // only while it's still the song given up on: a quick skip to another Spotify song must keep playing,
    // and something the user put on in the Spotify app meanwhile is left alone
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    private fun quiet(trackId: String, forLoad: Int, atOnce: Boolean) {
        val id = device ?: return
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.NonCancellable) {
            suspend fun ours() = pending == null && load == forLoad && read()?.let { it.trackId == trackId && it.playing } == true
            runCatching {
                if (atOnce && ours()) api.call(HttpMethod.Put, "me/player/pause?device_id=$id", null)
                for (wait in longArrayOf(1500, 3500)) {
                    delay(wait)
                    if (ours()) api.call(HttpMethod.Put, "me/player/pause?device_id=$id", null)
                }
            }
        }
    }

    override suspend fun poll(): ExternalState? {
        pending?.let { (tracks, at) -> return ExternalState(tracks.first().id, at, tracks.first().durationMs, false, live = false) }
        val st = read() ?: return null
        return if (skipLeftover(st)) null else st
    }

    // me/player as it is; throws ExternalBusy while Spotify wants us to wait
    private suspend fun read(): ExternalState? {
        val wait = backoffUntil - now()
        if (wait > 0) throw ExternalBusy(wait)
        val sent = now()
        val r = api.call(HttpMethod.Get, "me/player?market=from_token", null)
        if (r.code == 429) {
            val ms = (r.retryAfterSec ?: 5).coerceIn(1, 300) * 1000
            backoffUntil = now() + ms
            throw ExternalBusy(ms)
        }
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

    // A song we queued for an older start just came on: Spotify plays its own queue before the new run,
    // so it would play twice or out of place. Skip past it; true while it's being skipped.
    private suspend fun skipLeftover(st: ExternalState): Boolean {
        val id = st.trackId ?: return false
        val prevId = lastId
        val prevPos = lastPos
        lastId = id
        lastPos = st.positionMs
        if (id == head) { head = null; return false }
        if (head != null) return false
        // came on just now: another song before it, or the same one again from the top (not a seek back)
        val cameOn = prevId != null && (prevId != id || (prevPos - st.positionMs > 10_000 && st.positionMs < 10_000 && now() - seekAt > 5000))
        if (!cameOn) return false
        val entry = qLock.withLock {
            val i = queued.indexOfFirst { it.id == id }
            if (i < 0) return false
            // Spotify plays its queue in order: the ones before it are gone
            repeat(i) { queued.removeAt(0) }
            queued.first()
        }
        suspend fun dropIt() = qLock.withLock { queued.remove(entry) }
        // queued for this run: it's the song Nocturne wants next
        if (entry.load == load) { dropIt(); return false }
        // the run itself has it next: nothing to skip
        val i = run.indexOf(prevId)
        if (prevId != id && i >= 0 && run.getOrNull(i + 1) == id) { dropIt(); return false }
        val d = device ?: return false
        val r = runCatching { api.call(HttpMethod.Post, "me/player/next?device_id=$d", null) }.getOrNull()
        if (r?.ok == true) {
            dropIt()
            // the next report is whatever follows it
            lastId = null
        } else lastId = prevId
        return true
    }

    // the device that is already playing, else the Spotify app on this kind of device; null when there's none
    private suspend fun pickDevice(): String? {
        val r = api.call(HttpMethod.Get, "me/player/devices", null)
        check(r)
        val list = runCatching { json.parseToJsonElement(r.body).path("devices").arr.orEmpty() }.getOrDefault(emptyList())
            .filter { it.path("is_restricted").bool != true && it.path("id").str != null }
        // only the app on this kind of device: never send the sound off to a phone or speaker elsewhere
        val here = list.filter { it.path("type").str?.lowercase() in kinds }
        val d = here.firstOrNull { it.path("is_active").bool == true } ?: here.firstOrNull()
        return d.path("id").str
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
        // Spotify keeps its queue as long as the app runs; after this long we stop expecting ours in it
        private const val QUEUE_KEEP_MS = 3 * 60 * 60 * 1000L
    }
}
