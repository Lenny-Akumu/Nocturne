package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class PodcastSub(val feedUrl: String, val title: String, val author: String = "", val artworkUrl: String? = null)

/** One entry per feed: Apple's search and charts can list the same feed twice. */
fun List<PodcastSub>.uniqueFeeds(): List<PodcastSub> = distinctBy { it.feedUrl.trim() }

/** Subscribe to [sub], or unsubscribe when it's already there; never leaves a feed in twice. */
fun List<PodcastSub>.toggled(sub: PodcastSub): List<PodcastSub> {
    val url = sub.feedUrl.trim()
    return if (any { it.feedUrl.trim() == url }) filterNot { it.feedUrl.trim() == url } else (this + sub).uniqueFeeds()
}

data class Episode(val guid: String, val title: String, val url: String, val published: String, val durationMs: Long, val art: String?, val summary: String, val transcript: String? = null)

/** Episodes play as plain audio URLs through the local source. */
val Track.isPodcast: Boolean get() = source == Source.LOCAL && (id.startsWith("http://") || id.startsWith("https://")) && !isRadio

object Podcasts {
    private val json = Json { ignoreUnknownKeys = true }
    private val feeds = Lru<String, List<Episode>>(15)

    suspend fun search(term: String): List<PodcastSub> = runCatching {
        val body = AppGraph.instance.http.get("https://itunes.apple.com/search") {
            parameter("media", "podcast"); parameter("term", term); parameter("limit", 30)
        }.bodyAsText()
        json.parseToJsonElement(body).jsonObject["results"]!!.jsonArray.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
            val feed = s("feedUrl") ?: return@mapNotNull null
            PodcastSub(feed, s("collectionName") ?: s("trackName") ?: feed, s("artistName").orEmpty(), s("artworkUrl600") ?: s("artworkUrl100"))
        }.uniqueFeeds()
    }.getOrDefault(emptyList())

    private val topCache = mutableMapOf<String, List<PodcastSub>>()

    /** The most popular shows in [country] right now (Apple Podcasts charts). */
    suspend fun top(country: String): List<PodcastSub> {
        val cc = country.lowercase().ifBlank { "us" }
        topCache[cc]?.let { return it }
        val list = runCatching {
            val http = AppGraph.instance.http
            val chart = json.parseToJsonElement(http.get("https://itunes.apple.com/$cc/rss/toppodcasts/limit=40/json").bodyAsText()).jsonObject
            val ids = chart["feed"]!!.jsonObject["entry"]!!.jsonArray.mapNotNull { e ->
                e.jsonObject["id"]?.jsonObject?.get("attributes")?.jsonObject?.get("im:id")?.jsonPrimitive?.contentOrNull
            }
            if (ids.isEmpty()) return@runCatching emptyList()
            val found = json.parseToJsonElement(http.get("https://itunes.apple.com/lookup") { parameter("id", ids.joinToString(",")); parameter("entity", "podcast") }.bodyAsText())
                .jsonObject["results"]!!.jsonArray.mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
                    val feed = s("feedUrl") ?: return@mapNotNull null
                    (s("collectionId") ?: s("trackId")) to PodcastSub(feed, s("collectionName") ?: feed, s("artistName").orEmpty(), s("artworkUrl600") ?: s("artworkUrl100"))
                }.toMap()
            ids.mapNotNull { found[it] }.uniqueFeeds() // keep chart order
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) topCache[cc] = list
        return list
    }

    suspend fun episodes(sub: PodcastSub, refresh: Boolean = false): List<Episode> {
        if (!refresh) feeds[sub.feedUrl]?.let { return it }
        val xml = runCatching { AppGraph.instance.http.get(sub.feedUrl).bodyAsText() }.getOrNull() ?: return feeds[sub.feedUrl].orEmpty()
        // big feeds have thousands of items: parse off the main thread, with the patterns compiled once
        val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { parse(xml, sub) }
        list.forEach { e -> e.transcript?.let { t -> transcripts[e.url] = t } }
        feeds[sub.feedUrl] = list
        return list
    }

    private val IMAGE = Regex("<itunes:image[^>]*href=\"([^\"]+)\"")
    private val ITEM = Regex("<item[\\s>].*?</item>", RegexOption.DOT_MATCHES_ALL)
    private val ENCLOSURE = Regex("<enclosure[^>]*url=\"([^\"]+)\"")
    private val MARKUP = Regex("<[^>]+>")
    private val SPACES = Regex("\\s+")
    private val TAGS = listOf("guid", "title", "pubDate", "itunes:duration", "itunes:summary", "description")
        .associateWith { Regex("<$it(?:\\s[^>]*)?>(.*?)</$it>", RegexOption.DOT_MATCHES_ALL) }

    private fun parse(xml: String, sub: PodcastSub): List<Episode> {
        val channelArt = IMAGE.find(xml.substringBefore("<item"))?.groupValues?.get(1) ?: sub.artworkUrl
        return ITEM.findAll(xml).mapNotNull { m ->
            val it = m.value
            val url = ENCLOSURE.find(it)?.groupValues?.get(1)?.let(::unescape) ?: return@mapNotNull null
            Episode(
                guid = tag(it, "guid") ?: url,
                title = tag(it, "title") ?: "Episode",
                url = url,
                published = tag(it, "pubDate")?.split(' ')?.drop(1)?.take(3)?.joinToString(" ").orEmpty(),
                durationMs = parseDuration(tag(it, "itunes:duration")),
                art = IMAGE.find(it)?.groupValues?.get(1) ?: channelArt,
                summary = (tag(it, "itunes:summary") ?: tag(it, "description")).orEmpty().replace(MARKUP, " ").replace(SPACES, " ").trim(),
                transcript = transcriptUrl(it),
            )
        }.distinctBy { it.guid }.toList()
    }

    /** Episode audio url -> transcript url (Podcasting 2.0 <podcast:transcript>). */
    val transcripts = mutableMapOf<String, String>()

    private fun transcriptUrl(item: String): String? {
        val tags = Regex("<podcast:transcript[^>]*>").findAll(item).map { it.value }.toList()
        fun attr(t: String, a: String) = Regex("$a=\"([^\"]+)\"").find(t)?.groupValues?.get(1)?.let(::unescape)
        val rank = listOf("vtt", "srt", "json", "html", "plain")
        return tags.sortedBy { t -> rank.indexOfFirst { attr(t, "type").orEmpty().contains(it) }.let { if (it < 0) 99 else it } }.firstNotNullOfOrNull { attr(it, "url") }
    }

    private fun tag(x: String, name: String): String? {
        val re = TAGS[name] ?: Regex("<$name(?:\\s[^>]*)?>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
        val raw = re.find(x)?.groupValues?.get(1) ?: return null
        val v = raw.trim().removePrefix("<![CDATA[").removeSuffix("]]>").trim()
        return unescape(v).takeIf { it.isNotEmpty() }
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")

    private fun parseDuration(s: String?): Long {
        if (s.isNullOrBlank()) return 0
        val parts = s.trim().split(':').mapNotNull { it.trim().toLongOrNull() }
        if (parts.isEmpty()) return 0
        return parts.fold(0L) { acc, p -> acc * 60 + p } * 1000
    }

    fun toTrack(sub: PodcastSub, e: Episode) = Track(
        id = e.url, source = Source.LOCAL, title = e.title, artists = listOf(ArtistRef(sub.title)),
        album = sub.title, durationMs = e.durationMs, artworkUrl = e.art ?: sub.artworkUrl,
    )

    /** Plays the episode and jumps back to where it was left. */
    fun play(sub: PodcastSub, list: List<Episode>, at: Int) {
        if (list.isEmpty()) return
        val index = at.coerceIn(0, list.lastIndex)
        val graph = AppGraph.instance
        val tracks = list.map { toTrack(sub, it) }
        graph.player.play(tracks, index, sub.title)
        val target = tracks[index]
        val pos = graph.settings.value.episodePositions[target.id] ?: return
        graph.scope.launch {
            withTimeoutOrNull(15_000) { graph.player.state.first { it.current?.key == target.key && it.durationMs > 0 } } ?: return@launch
            if (pos < graph.player.state.value.durationMs - 15_000) graph.player.seekTo(pos)
        }
    }

    fun progress(e: Episode): Float {
        val pos = AppGraph.instance.settings.value.episodePositions[e.url] ?: return 0f
        return if (e.durationMs > 0) (pos.toFloat() / e.durationMs).coerceIn(0f, 1f) else 0f
    }

    /** Remembers positions while an episode plays, and switches to the podcast speed. */
    fun start(graph: AppGraph) {
        graph.scope.launch {
            graph.player.state.distinctUntilChangedBy { it.current?.key }.collect { graph.player.applyAudioSettings() }
        }
        graph.scope.launch {
            while (true) {
                delay(10_000)
                val st = graph.player.state.value
                val cur = st.current ?: continue
                if (!cur.isPodcast || !st.isPlaying || st.positionMs <= 0) continue
                graph.settings.update { it.copy(episodePositions = (it.episodePositions + (cur.id to st.positionMs)).entries.toList().takeLast(500).associate { e -> e.key to e.value }) }
            }
        }
    }
}
