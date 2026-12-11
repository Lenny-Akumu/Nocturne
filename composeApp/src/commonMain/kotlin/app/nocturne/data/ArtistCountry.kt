package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.BuildInfo
import app.nocturne.FileStore
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Where an artist is from (two-letter code). Tries, in order: Wikidata by the artist's id on the service,
 * MusicBrainz by name, Wikidata by name, then what the artist's own SoundCloud / YouTube profile says.
 * A wrong flag is worse than none, so name matches have to be exact and unambiguous.
 */
object ArtistCountry {
    private const val FILE = "artist_country3.json"
    private const val RETRY_MS = 14L * 24 * 3600_000
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = MapSerializer(String.serializer(), String.serializer())
    // code, or "?<millis>" for "nobody knew" (asked again after two weeks)
    private val known: MutableMap<String, String> by lazy {
        runCatching { json.decodeFromString(ser, FileStore.read(FILE) ?: "{}") }.getOrDefault(emptyMap()).toMutableMap()
    }
    private val gate = Mutex()
    private val ua get() = "Nocturne/${BuildInfo.VERSION} ( https://github.com/Lenny-Akumu/Nocturne )"

    private fun cached(key: String): String?? {
        val v = known[key] ?: return null
        if (!v.startsWith("?")) return v
        val at = v.drop(1).toLongOrNull() ?: 0L
        return if (app.nocturne.nowMillis() - at < RETRY_MS) "" else null
    }

    /** [titles]: some of the artist's song titles; their script only breaks ties between same-name artists. */
    suspend fun of(ref: CollectionRef, titles: List<String> = emptyList()): String? {
        val name = ref.title.removeSuffix(" - Topic").trim()
        if (name.isEmpty() || ref.source == Source.LOCAL) return null
        val key = "${ref.source.name}:${ref.id}"
        cached(key)?.let { return it.ifEmpty { null } }
        return gate.withLock {
            cached(key)?.let { return@withLock it.ifEmpty { null } }
            var failed = false
            suspend fun step(block: suspend () -> String?): String? = runCatching { block() }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed = true }.getOrNull()
            val hint = scriptHint(titles + name)
            val code = step { wikidataById(ref) }
                ?: step { musicBrainz(name, hint) }
                ?: step { wikidataByName(name, hint) }
                ?: step { profile(ref, name) }
            val valid = code?.uppercase()?.takeIf { it.length == 2 && it.all(Char::isLetter) && it != "XW" && it != "XE" }
            if (valid != null || !failed) {
                known[key] = valid ?: "?${app.nocturne.nowMillis()}"
                runCatching { FileStore.write(FILE, json.encodeToString(ser, known.toMap())) }
            }
            valid
        }
    }

    // ---------- Wikidata ----------

    private suspend fun sparql(query: String): List<String> {
        val r = AppGraph.instance.http.get("https://query.wikidata.org/sparql") {
            header("User-Agent", ua)
            header("Accept", "application/sparql-results+json")
            parameter("query", query)
        }
        if (!r.status.isSuccess()) error("wikidata ${r.status.value}")
        val rows = json.parseToJsonElement(r.bodyAsText()).obj("results")?.get("bindings") as? JsonArray ?: return emptyList()
        return rows.mapNotNull { (it as? JsonObject)?.obj("code")?.str("value") }
    }

    // country of origin for bands, citizenship for people
    private const val COUNTRY = """
        OPTIONAL { ?item wdt:P495 ?o . ?o wdt:P297 ?oc . }
        OPTIONAL { ?item wdt:P27 ?z . ?z wdt:P297 ?zc . }
        BIND(COALESCE(?oc, ?zc) AS ?code)
        FILTER(BOUND(?code))
    """

    private fun lit(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private suspend fun wikidataById(ref: CollectionRef): String? {
        val (prop, id) = when (ref.source) {
            Source.SPOTIFY -> "P1902" to ref.id
            Source.YOUTUBE_MUSIC -> "P2397" to ref.id.takeIf { it.startsWith("UC") }
            Source.SOUNDCLOUD -> "P3040" to ref.id.substringAfter("soundcloud.com/", "").substringBefore('/').substringBefore('?').takeIf { it.isNotBlank() }
            Source.LOCAL, Source.APPLE_MUSIC, Source.DEEZER -> return null
        }
        if (id == null) return null
        return sparql("SELECT DISTINCT ?code WHERE { ?item wdt:$prop ${lit(id)} . $COUNTRY } LIMIT 3").singleOrNull()
    }

    private suspend fun wikidataByName(name: String, hint: String?): String? {
        // only items that are music artists somewhere (MusicBrainz / Discogs / Spotify / Apple Music ids)
        val q = """
            SELECT DISTINCT ?item ?code WHERE {
              SERVICE wikibase:mwapi {
                bd:serviceParam wikibase:endpoint "www.wikidata.org"; wikibase:api "EntitySearch";
                  mwapi:search ${lit(name)}; mwapi:language "en" .
                ?item wikibase:apiOutputItem mwapi:item .
              }
              ?item (rdfs:label|skos:altLabel) ?l . FILTER(LCASE(STR(?l)) = LCASE(${lit(name)}))
              { ?item wdt:P434 [] } UNION { ?item wdt:P1953 [] } UNION { ?item wdt:P1902 [] } UNION { ?item wdt:P2850 [] }
              $COUNTRY
            } LIMIT 10
        """.trimIndent()
        return pick(sparqlPairs(q), hint)
    }

    private suspend fun sparqlPairs(query: String): List<Pair<String, String>> {
        val r = AppGraph.instance.http.get("https://query.wikidata.org/sparql") {
            header("User-Agent", ua)
            header("Accept", "application/sparql-results+json")
            parameter("query", query)
        }
        if (!r.status.isSuccess()) error("wikidata ${r.status.value}")
        val rows = json.parseToJsonElement(r.bodyAsText()).obj("results")?.get("bindings") as? JsonArray ?: return emptyList()
        return rows.mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            val item = o.obj("item")?.str("value") ?: return@mapNotNull null
            val code = o.obj("code")?.str("value") ?: return@mapNotNull null
            item to code
        }
    }

    // one artist (several codes for one item: keep the hinted or the first), or several that agree
    internal fun pick(rows: List<Pair<String, String>>, hint: String?): String? {
        if (rows.isEmpty()) return null
        val perItem = rows.groupBy({ it.first }, { it.second }).mapValues { (_, c) -> c.firstOrNull { it == hint } ?: c.first() }
        val codes = perItem.values.toSet()
        return when {
            codes.size == 1 -> codes.first()
            hint != null && hint in codes -> hint
            else -> null
        }
    }

    // ---------- MusicBrainz ----------

    private suspend fun mb(path: String, vararg params: Pair<String, Any>): JsonElement {
        val r = AppGraph.instance.http.get("https://musicbrainz.org/ws/2/$path") {
            header("User-Agent", ua)
            header("Accept", "application/json")
            params.forEach { (k, v) -> parameter(k, v) }
            parameter("fmt", "json")
        }
        if (!r.status.isSuccess()) error("musicbrainz ${r.status.value}")
        return json.parseToJsonElement(r.bodyAsText())
    }

    private suspend fun musicBrainz(name: String, hint: String?): String? {
        val list = mb("artist/", "query" to "artist:${lit(name.replace("\"", ""))} OR alias:${lit(name.replace("\"", ""))}", "limit" to 10)
            .obj()?.get("artists") as? JsonArray ?: return null
        val want = norm(name)
        val same = list.mapNotNull { it as? JsonObject }.filter { a ->
            (a["score"]?.jsonPrimitive?.intOrNull ?: 0) >= 80 &&
                (norm(a.str("name")) == want || norm(a.str("sort-name")) == want ||
                    (a["aliases"] as? JsonArray).orEmpty().any { norm((it as? JsonObject)?.str("name")) == want })
        }
        if (same.isEmpty()) return null
        val rows = ArrayList<Pair<String, String>>()
        for (a in same.take(3)) {
            val id = a.str("id") ?: continue
            val code = a.str("country") ?: areaCode(a.obj("area")) ?: areaCode(a.obj("begin-area"))
            if (code != null) rows += id to code.uppercase()
        }
        // a lone exact match with no country at all: nothing to say
        return pick(rows, hint)
    }

    // a country area by name, else walk a city / region up to its country
    private suspend fun areaCode(area: JsonObject?): String? {
        area ?: return null
        (area["iso-3166-1-codes"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?.let { return it }
        if (area.str("type") == "Country") area.str("name")?.let { codes[it.lowercase()] }?.let { return it }
        var id = area.str("id") ?: return null
        repeat(4) {
            kotlinx.coroutines.delay(1000)
            val a = mb("area/$id", "inc" to "area-rels").obj() ?: return null
            (a["iso-3166-1-codes"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?.let { return it }
            val up = (a["relations"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                .firstOrNull { it.str("type") == "part of" && it.str("direction") == "backward" }?.obj("area") ?: return null
            (up["iso-3166-1-codes"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?.let { return it }
            id = up.str("id") ?: return null
        }
        return null
    }

    // ---------- the artist's own profile ----------

    private suspend fun profile(ref: CollectionRef, name: String): String? {
        val g = AppGraph.instance
        return when (ref.source) {
            Source.SOUNDCLOUD -> ref.id.takeIf { it.startsWith("http") }?.let { g.soundcloud.userCountry(it) }
            Source.YOUTUBE_MUSIC -> ref.id.takeIf { it.startsWith("UC") }?.let { youtube(it) }
            else -> {
                // the same artist on YouTube Music, only when the name matches exactly
                val ch = g.youtube.search(name, SearchFilter.ARTISTS).asSequence()
                    .mapNotNull { (it as? MediaEntry.Collection)?.ref }
                    .firstOrNull { norm(it.title.removeSuffix(" - Topic")) == norm(name) && it.id.startsWith("UC") }
                ch?.let { youtube(it.id) }
            }
        }
    }

    private suspend fun youtube(channel: String): String? =
        AppGraph.instance.youtube.innerTube.channelCountry(channel)?.let { codes[it.trim().lowercase()] }

    // ---------- helpers ----------

    internal fun norm(s: String?): String =
        s.orEmpty().lowercase().removePrefix("the ").filter { it.isLetterOrDigit() }

    /** A country the song titles' script points at; only used to choose between same-name artists. */
    internal fun scriptHint(texts: List<String>): String? {
        val all = texts.joinToString(" ")
        fun has(r: Regex) = r.containsMatchIn(all)
        return when {
            has(Regex("[іїєґІЇЄҐ]")) -> "UA"
            has(Regex("[ўЎ]")) -> "BY"
            has(Regex("[\\uAC00-\\uD7AF]")) -> "KR"
            has(Regex("[\\u3040-\\u30FF]")) -> "JP"
            has(Regex("[\\u0E00-\\u0E7F]")) -> "TH"
            has(Regex("[\\u10A0-\\u10FF]")) -> "GE"
            has(Regex("[\\u0530-\\u058F]")) -> "AM"
            has(Regex("[\\u0590-\\u05FF]")) -> "IL"
            has(Regex("[\\u0370-\\u03FF]")) -> "GR"
            has(Regex("[ąęłńśźżĄĘŁŃŚŹŻ]")) -> "PL"
            has(Regex("[řůěŘŮĚ]")) -> "CZ"
            has(Regex("[ğşıİĞŞ]")) -> "TR"
            else -> null
        }
    }

    private fun JsonElement.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
    private fun JsonObject.str(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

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
