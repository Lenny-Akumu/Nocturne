package app.nocturne.source

import io.ktor.http.HttpMethod
import kotlinx.coroutines.delay

/**
 * Spotify's player as the Web API shows it: a run of songs from the last play request, plus its own queue,
 * which (like the real one) survives new play requests and plays before the rest of the run.
 */
class FakeSpotifyApi : ConnectApi {
    override val signedIn = true
    override val session = 1
    val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
    /** id to type; a command to an id not listed here gets 404 (the app restarted under a new id). */
    @Volatile var devices = listOf("phone" to "Smartphone")
    @Volatile var context: List<String> = emptyList()
    @Volatile var ctxAt = 0
    val userQueue = java.util.Collections.synchronizedList(mutableListOf<String>())
    @Volatile var playing: String? = null
    @Volatile var progress = 0L
    @Volatile var isPlaying = false
    @Volatile var slowWrites = 0L
    /** reads answer 429 with this Retry-After */
    @Volatile var limited: Long? = null
    /** takes play requests but never starts them (the app went away) */
    @Volatile var deaf = false
    @Volatile var pauseAnswer = 204

    val writes: List<String> get() = calls.filter { !it.startsWith("GET") }

    /** The song played out: Spotify's own queue first, then the run. */
    @Synchronized fun finish() {
        if (userQueue.isNotEmpty()) playing = userQueue.removeAt(0)
        else { ctxAt++; playing = context.getOrNull(ctxAt) }
        progress = 0
        isPlaying = playing != null
    }

    override suspend fun call(method: HttpMethod, path: String, body: String?): ConnectReply {
        calls += "${method.value} $path"
        val dev = Regex("device_id=(\\w+)").find(path)?.groupValues?.get(1)
        return when {
            path == "me/player/devices" -> ConnectReply(200, """{"devices":[${devices.joinToString(",") { (id, type) -> """{"id":"$id","type":"$type","is_active":false}""" }}]}""")
            path.startsWith("me/player?") -> {
                limited?.let { return ConnectReply(429, "", it) }
                val id = playing ?: return ConnectReply(204, "")
                ConnectReply(200, """{"is_playing":$isPlaying,"progress_ms":$progress,"item":{"id":"$id","duration_ms":200000}}""")
            }
            dev != null && devices.none { it.first == dev } -> ConnectReply(404, """{"error":{"status":404,"message":"Device not found"}}""")
            path.startsWith("me/player/play") -> {
                delay(slowWrites)
                if (!deaf) {
                    if (body != null) {
                        context = Regex("spotify:track:(\\w+)").findAll(body).map { it.groupValues[1] }.toList()
                        ctxAt = 0
                        playing = context.firstOrNull()
                        progress = Regex("\"position_ms\":(\\d+)").find(body)?.groupValues?.get(1)?.toLong() ?: 0
                    }
                    isPlaying = true
                }
                ConnectReply(204, "")
            }
            path.startsWith("me/player/pause") -> {
                delay(slowWrites)
                if (pauseAnswer != 204) return ConnectReply(pauseAnswer, """{"error":{"status":$pauseAnswer,"message":"Player command failed: Restriction violated"}}""")
                isPlaying = false
                ConnectReply(204, "")
            }
            path.startsWith("me/player/queue") -> {
                Regex("track%3A(\\w+)").find(path)?.let { userQueue += it.groupValues[1] }
                ConnectReply(204, "")
            }
            path.startsWith("me/player/next") -> { finish(); ConnectReply(204, "") }
            else -> { delay(slowWrites); ConnectReply(204, "") }
        }
    }
}
