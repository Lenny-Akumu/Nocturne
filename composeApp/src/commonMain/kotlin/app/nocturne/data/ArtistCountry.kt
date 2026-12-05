package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.BuildInfo
import app.nocturne.FileStore
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Where an artist is from (two-letter code), looked up on MusicBrainz and remembered; "" = unknown. */
object ArtistCountry {
    private const val FILE = "artist_country.json"
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = MapSerializer(String.serializer(), String.serializer())
    private val known: MutableMap<String, String> by lazy {
        runCatching { json.decodeFromString(ser, FileStore.read(FILE) ?: "{}") }.getOrDefault(emptyMap()).toMutableMap()
    }
    // MusicBrainz allows about one request a second
    private val gate = Mutex()

    suspend fun of(name: String): String? {
        val key = name.lowercase().trim()
        if (key.isEmpty()) return null
        known[key]?.let { return it.ifEmpty { null } }
        return gate.withLock {
            known[key]?.let { return@withLock it.ifEmpty { null } }
            val code = runCatching { lookup(name) }.getOrElse { return@withLock null }
            known[key] = code.orEmpty()
            runCatching { FileStore.write(FILE, json.encodeToString(ser, known.toMap())) }
            kotlinx.coroutines.delay(1000)
            code
        }
    }

    private suspend fun lookup(name: String): String? {
        val r = AppGraph.instance.http.get("https://musicbrainz.org/ws/2/artist/") {
            header("User-Agent", "Nocturne/${BuildInfo.VERSION} ( https://github.com/Lenny-Akumu/Nocturne )")
            header("Accept", "application/json")
            parameter("query", "artist:\"${name.replace("\"", "")}\"")
            parameter("limit", 5)
            parameter("fmt", "json")
        }
        if (!r.status.isSuccess()) error("musicbrainz ${r.status.value}")
        val list = (json.parseToJsonElement(r.bodyAsText()) as? JsonObject)?.get("artists") as? JsonArray ?: return null
        // only a confident, same-name match: a wrong flag is worse than none
        return list.asSequence().mapNotNull { it as? JsonObject }
            .filter { (it["score"]?.jsonPrimitive?.intOrNull ?: 0) >= 95 }
            .filter { it["name"]?.jsonPrimitive?.contentOrNull.equals(name.trim(), ignoreCase = true) }
            .firstNotNullOfOrNull { a -> a["country"]?.jsonPrimitive?.contentOrNull?.uppercase()?.takeIf { it.length == 2 && it != "XW" && it != "XE" } }
    }
}
