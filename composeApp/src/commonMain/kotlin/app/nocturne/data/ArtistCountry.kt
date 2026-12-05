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
    private const val FILE = "artist_country2.json"
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = MapSerializer(String.serializer(), String.serializer())
    private val known: MutableMap<String, String> by lazy {
        runCatching { json.decodeFromString(ser, FileStore.read(FILE) ?: "{}") }.getOrDefault(emptyMap()).toMutableMap()
    }
    // MusicBrainz allows about one request a second
    private val gate = Mutex()

    /** [channel]: the artist's YouTube channel, asked when MusicBrainz doesn't know them. */
    suspend fun of(name: String, channel: String? = null): String? {
        val key = name.lowercase().trim()
        if (key.isEmpty()) return null
        known[key]?.let { return it.ifEmpty { null } }
        return gate.withLock {
            known[key]?.let { return@withLock it.ifEmpty { null } }
            val mb = runCatching { lookup(name) }
            val code = mb.getOrNull() ?: channel?.let { id -> runCatching { youtube(id) }.getOrNull() }
            if (code == null && mb.isFailure) return@withLock null
            known[key] = code.orEmpty()
            runCatching { FileStore.write(FILE, json.encodeToString(ser, known.toMap())) }
            kotlinx.coroutines.delay(1000)
            code
        }
    }

    private suspend fun youtube(channel: String): String? =
        AppGraph.instance.youtube.innerTube.channelCountry(channel)?.let { codes[it.trim().lowercase()] }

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

    private val codes = mapOf(
        "ukraine" to "UA",
        "united states" to "US",
        "united kingdom" to "GB",
        "canada" to "CA",
        "australia" to "AU",
        "new zealand" to "NZ",
        "ireland" to "IE",
        "germany" to "DE",
        "france" to "FR",
        "italy" to "IT",
        "spain" to "ES",
        "portugal" to "PT",
        "netherlands" to "NL",
        "belgium" to "BE",
        "luxembourg" to "LU",
        "switzerland" to "CH",
        "austria" to "AT",
        "poland" to "PL",
        "czechia" to "CZ",
        "czech republic" to "CZ",
        "slovakia" to "SK",
        "hungary" to "HU",
        "romania" to "RO",
        "moldova" to "MD",
        "bulgaria" to "BG",
        "greece" to "GR",
        "cyprus" to "CY",
        "turkey" to "TR",
        "türkiye" to "TR",
        "georgia" to "GE",
        "armenia" to "AM",
        "azerbaijan" to "AZ",
        "kazakhstan" to "KZ",
        "uzbekistan" to "UZ",
        "kyrgyzstan" to "KG",
        "tajikistan" to "TJ",
        "turkmenistan" to "TM",
        "belarus" to "BY",
        "russia" to "RU",
        "lithuania" to "LT",
        "latvia" to "LV",
        "estonia" to "EE",
        "finland" to "FI",
        "sweden" to "SE",
        "norway" to "NO",
        "denmark" to "DK",
        "iceland" to "IS",
        "serbia" to "RS",
        "croatia" to "HR",
        "slovenia" to "SI",
        "bosnia and herzegovina" to "BA",
        "montenegro" to "ME",
        "north macedonia" to "MK",
        "albania" to "AL",
        "kosovo" to "XK",
        "malta" to "MT",
        "israel" to "IL",
        "palestine" to "PS",
        "lebanon" to "LB",
        "jordan" to "JO",
        "syria" to "SY",
        "iraq" to "IQ",
        "iran" to "IR",
        "saudi arabia" to "SA",
        "united arab emirates" to "AE",
        "qatar" to "QA",
        "kuwait" to "KW",
        "egypt" to "EG",
        "morocco" to "MA",
        "algeria" to "DZ",
        "tunisia" to "TN",
        "nigeria" to "NG",
        "ghana" to "GH",
        "kenya" to "KE",
        "south africa" to "ZA",
        "ethiopia" to "ET",
        "tanzania" to "TZ",
        "senegal" to "SN",
        "ivory coast" to "CI",
        "côte d’ivoire" to "CI",
        "cameroon" to "CM",
        "angola" to "AO",
        "india" to "IN",
        "pakistan" to "PK",
        "bangladesh" to "BD",
        "sri lanka" to "LK",
        "nepal" to "NP",
        "china" to "CN",
        "hong kong" to "HK",
        "taiwan" to "TW",
        "japan" to "JP",
        "south korea" to "KR",
        "north korea" to "KP",
        "mongolia" to "MN",
        "vietnam" to "VN",
        "thailand" to "TH",
        "malaysia" to "MY",
        "singapore" to "SG",
        "indonesia" to "ID",
        "philippines" to "PH",
        "cambodia" to "KH",
        "mexico" to "MX",
        "guatemala" to "GT",
        "cuba" to "CU",
        "dominican republic" to "DO",
        "puerto rico" to "PR",
        "jamaica" to "JM",
        "haiti" to "HT",
        "trinidad and tobago" to "TT",
        "panama" to "PA",
        "costa rica" to "CR",
        "honduras" to "HN",
        "el salvador" to "SV",
        "nicaragua" to "NI",
        "colombia" to "CO",
        "venezuela" to "VE",
        "ecuador" to "EC",
        "peru" to "PE",
        "bolivia" to "BO",
        "chile" to "CL",
        "argentina" to "AR",
        "uruguay" to "UY",
        "paraguay" to "PY",
        "brazil" to "BR",
    )
}
