package app.nocturne.source

import app.nocturne.model.onlyWordChars
import app.nocturne.model.Source
import app.nocturne.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

@kotlinx.serialization.Serializable
internal data class OwnLine(val t: Long, val s: String)

private const val OWN_FILE = "lyrics_own.json"
private const val HEARD_FILE = "lyrics_heard.json"

data class Lyrics(val synced: List<LyricLine>?, val plain: String?, val source: String? = null) {
    val isEmpty get() = synced.isNullOrEmpty() && plain.isNullOrBlank()
}

class LyricsProvider(private val http: HttpClient, private val innerTube: InnerTube? = null) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = app.nocturne.data.Lru<String, Lyrics>(60)

    fun clearCache() = cache.clear()

    private val overrides: MutableMap<String, List<OwnLine>> by lazy {
        runCatching { json.decodeFromString<Map<String, List<OwnLine>>>(app.nocturne.FileStore.read(OWN_FILE) ?: "{}") }
            .getOrDefault(emptyMap()).toMutableMap()
    }

    fun hasOwnTiming(track: Track) = track.key in overrides

    /** Timings the user stamped by hand win over every source. */
    fun saveOwnTiming(track: Track, lines: List<LyricLine>?) {
        if (lines.isNullOrEmpty()) overrides.remove(track.key) else overrides[track.key] = lines.map { OwnLine(it.timeMs, it.text) }
        runCatching { app.nocturne.FileStore.write(OWN_FILE, json.encodeToString(overrides.toMap())) }
        cache.remove(track.key)
    }

    private val heard: MutableMap<String, List<OwnLine>> by lazy {
        runCatching { json.decodeFromString<Map<String, List<OwnLine>>>(app.nocturne.FileStore.read(HEARD_FILE) ?: "{}") }
            .getOrDefault(emptyMap()).toMutableMap()
    }

    fun heardLines(track: Track): List<LyricLine> = heard[track.key].orEmpty().map { LyricLine(it.t, it.s) }

    /** Words recognized while the song played; merged with earlier listens, kept for next time. */
    fun saveHeard(track: Track, lines: List<LyricLine>) {
        val merged = (heardLines(track) + lines).sortedBy { it.timeMs }
            .fold(mutableListOf<LyricLine>()) { acc, l -> if (acc.none { kotlin.math.abs(it.timeMs - l.timeMs) < 1500 }) acc += l; acc }
        heard[track.key] = merged.map { OwnLine(it.timeMs, it.text) }
        while (heard.size > 300) heard.remove(heard.keys.first())
        runCatching { app.nocturne.FileStore.write(HEARD_FILE, json.encodeToString(heard.toMap())) }
        cache.remove(track.key)
    }

    /** Enough of the song was heard to show it as its lyrics. */
    fun heardEnough(track: Track): Boolean {
        val l = heard[track.key] ?: return false
        if (l.size < 4) return false
        return track.durationMs <= 0 || l.last().t > track.durationMs * 0.6
    }

    suspend fun lyrics(track: Track): Lyrics {
        overrides[track.key]?.let { own -> return Lyrics(own.map { LyricLine(it.t, it.s) }, null, "Your timing") }
        cache[track.key]?.let { return it }
        app.nocturne.data.Podcasts.transcripts[track.id]?.let { url ->
            val l = runCatching { transcript(http.get(url).bodyAsText()) }.getOrNull()
            if (l != null && !l.isEmpty) { cache[track.key] = l; return l }
        }
        val (title, artist) = cleanup(track)
        val durationSec = track.durationMs / 1000
        var plainFallback: Lyrics? = null

        fun accept(l: Lyrics?): Lyrics? {
            if (l == null || l.isEmpty) return null
            if (!l.synced.isNullOrEmpty()) return l
            if (plainFallback == null) plainFallback = l
            return null
        }

        val synced = accept(runCatching { lrclibGet(title, artist, track.album, durationSec) ?: track.album?.let { lrclibGet(title, artist, null, durationSec) } }.getOrNull())
            ?: accept(runCatching { lrclibSearch(title, artist, durationSec) }.getOrNull())
            ?: accept(runCatching { netease(title, artist, track.durationMs) }.getOrNull())
            // sped up / slowed uploads: the same song with another length, timings stretched to fit.
            // Only for real speed edits: a video with an intro would come out shifted.
            ?: (if (speedEdit.containsMatchIn(track.title)) accept(runCatching { lrclibStretched(title, artist, track.durationMs) }.getOrNull()) else null)
            ?: (if (speedEdit.containsMatchIn(track.title)) accept(runCatching { netease(title, artist, track.durationMs, stretch = true) }.getOrNull()) else null)
            ?: if (heardEnough(track)) Lyrics(heardLines(track), null, "Recognized") else null
        val result = synced ?: plainFallback
            ?: runCatching { youtube(track) }.getOrNull()?.takeIf { !it.isEmpty }
            ?: runCatching { genius(title, artist) }.getOrNull()?.takeIf { !it.isEmpty }
            ?: Lyrics(null, null)
        cache[track.key] = result
        return result
    }

    private fun cleanup(track: Track): Pair<String, String> {
        var artist = track.artists.firstOrNull()?.name.orEmpty().removeSuffix(" - Topic").trim()
        var title = track.title
        if (title.contains(" - ") && (artist.isBlank() || title.startsWith(artist, ignoreCase = true))) {
            val parts = title.split(" - ", limit = 2)
            if (artist.isBlank()) artist = parts[0].trim()
            title = parts[1]
        }
        title = title
            .replace(Regex("\\s*[(\\[][^)\\]]*(official|video|audio|lyric|visuali[sz]er|remaster|live|explicit|clean|hd|4k|mv|prod\\.?)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*[(\\[](feat\\.?|ft\\.?|with)\\s[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(feat\\.?|ft\\.?)\\s.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\|.*$"), "")
            .replace("\"", "")
            .trim()
        return title.ifBlank { track.title } to artist
    }

    private suspend fun fetch(url: String, referer: String? = null): String? {
        val r = http.get(url) {
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36 Nocturne")
            referer?.let { header("Referer", it) }
        }
        if (!r.status.isSuccess()) return null
        return r.bodyAsText()
    }

    private suspend fun fetchJson(url: String, referer: String? = null): JsonElement? = fetch(url, referer)?.let { json.parseToJsonElement(it) }

    private fun parseLrclib(e: JsonElement): Lyrics =
        Lyrics(e.path("syncedLyrics").str?.let { parseLrc(it) }?.takeIf { it.isNotEmpty() }, e.path("plainLyrics").str, "LRCLIB")

    private suspend fun lrclibGet(title: String, artist: String, album: String?, durationSec: Long): Lyrics? {
        val q = buildString {
            append("track_name=${title.encodeURLParameter()}&artist_name=${artist.encodeURLParameter()}")
            album?.let { append("&album_name=${it.encodeURLParameter()}") }
            if (durationSec > 0) append("&duration=$durationSec")
        }
        return fetchJson("https://lrclib.net/api/get?$q")?.let { parseLrclib(it) }
    }

    private suspend fun lrclibSearch(title: String, artist: String, durationSec: Long): Lyrics? {
        // last try: the title alone, but then the length has to match almost exactly
        val queries = listOf(
            "track_name=${title.encodeURLParameter()}&artist_name=${artist.encodeURLParameter()}" to 6L,
            "q=${"$title $artist".encodeURLParameter()}" to 6L,
            "track_name=${title.encodeURLParameter()}" to 2L,
        )
        for ((q, slack) in queries) {
            if (slack < 6 && durationSec <= 0) continue
            val items = fetchJson("https://lrclib.net/api/search?$q")?.arr.orEmpty()
            val fitting = items.filter { durationSec <= 0 || abs((it.path("duration").num ?: durationSec) - durationSec) <= slack }
            val best = fitting.firstOrNull { it.path("syncedLyrics").str != null } ?: fitting.firstOrNull()
            if (best != null) return parseLrclib(best)
        }
        return null
    }

    private val speedEdit = Regex("sped|speed ?up|slowed|nightcore|daycore|\\bx ?[01][.,]\\d|\\b[01][.,]\\d+ ?x\\b", RegexOption.IGNORE_CASE)

    private fun sameSong(name: String, by: String, title: String, artist: String): Boolean {
        val n = norm(name); val t = norm(title); val a = norm(artist); val b = norm(by)
        return n.isNotEmpty() && (n == t || n.startsWith(t) || t.startsWith(n)) && a.isNotEmpty() && b.isNotEmpty() && (b.contains(a) || a.contains(b))
    }

    private fun fitTo(lines: List<LyricLine>, foundMs: Long, durationMs: Long): List<LyricLine>? {
        if (foundMs <= 0 || durationMs <= 0) return null
        val k = durationMs.toDouble() / foundMs
        if (k !in 0.6..1.6) return null
        return lines.map { it.copy(timeMs = (it.timeMs * k).toLong()) }
    }

    private suspend fun lrclibStretched(title: String, artist: String, durationMs: Long): Lyrics? {
        if (durationMs <= 0) return null
        val items = fetchJson("https://lrclib.net/api/search?track_name=${title.encodeURLParameter()}&artist_name=${artist.encodeURLParameter()}")?.arr.orEmpty()
        for (e in items) {
            if (!sameSong(e.path("trackName").str.orEmpty(), e.path("artistName").str.orEmpty(), title, artist)) continue
            val lines = e.path("syncedLyrics").str?.let { parseLrc(it) }?.takeIf { it.isNotEmpty() } ?: continue
            val dur = ((e.path("duration").num ?: 0L) * 1000)
            fitTo(lines, dur, durationMs)?.let { return Lyrics(it, null, "LRCLIB") }
        }
        return null
    }

    private suspend fun netease(title: String, artist: String, durationMs: Long, stretch: Boolean = false): Lyrics? {
        if (stretch && durationMs <= 0) return null
        val referer = "https://music.163.com/"
        val search = fetchJson("https://music.163.com/api/search/get/web?s=${"$title $artist".encodeURLParameter()}&type=1&limit=10", referer)
        val songs = search.path("result", "songs").arr.orEmpty()
        val nt = norm(title)
        val na = norm(artist)
        val song = songs.filter { s ->
            val d = s.path("duration").num ?: 0
            if (stretch) d > 0 && sameSong(s.path("name").str.orEmpty(), s.path("artists").arr.orEmpty().joinToString(" ") { it.path("name").str.orEmpty() }, title, artist)
            else durationMs <= 0 || d <= 0 || abs(d - durationMs) <= 6000
        }.maxByOrNull { s ->
            var score = 0
            val st = norm(s.path("name").str.orEmpty())
            if (st == nt) score += 3 else if (st.contains(nt) || nt.contains(st)) score += 1
            if (s.path("artists").arr.orEmpty().any { a -> norm(a.path("name").str.orEmpty()).let { it.isNotEmpty() && (na.contains(it) || it.contains(na)) } }) score += 3
            score
        } ?: return null
        val id = song.path("id").num ?: return null
        val lrc = fetchJson("https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1", referer).path("lrc", "lyric").str ?: return null
        if (lrc.contains("纯音乐")) return null
        val lines = parseLrc(lrc).filterNot { Regex("^(作词|作曲|编曲|制作人|混音|母带|录音|和声|吉他|贝斯|鼓|监制|出品|发行|OP|SP)\\s*[:：]").containsMatchIn(it.text) }
        if (lines.size < 3) return null
        if (!stretch) return Lyrics(lines, null, "NetEase")
        return fitTo(lines, song.path("duration").num ?: 0, durationMs)?.let { Lyrics(it, null, "NetEase") }
    }

    private suspend fun youtube(track: Track): Lyrics? {
        if (track.source != Source.YOUTUBE_MUSIC) return null
        val text = innerTube?.lyrics(track.id) ?: return null
        return Lyrics(null, text, "YouTube Music")
    }

    private suspend fun genius(title: String, artist: String): Lyrics? {
        val search = fetchJson("https://genius.com/api/search/multi?per_page=5&q=${"$title $artist".encodeURLParameter()}")
        val hits = search.path("response", "sections").arr.orEmpty()
            .filter { it.path("type").str == "song" }
            .flatMap { it.path("hits").arr.orEmpty() }
        val na = norm(artist)
        val hit = hits.firstOrNull { h -> norm(h.path("result", "primary_artist", "name").str.orEmpty()).let { na.isNotEmpty() && (it.contains(na) || na.contains(it)) } }
            ?: hits.firstOrNull() ?: return null
        val url = hit.path("result", "url").str ?: return null
        val html = fetch(url) ?: return null
        val text = extractGenius(html)?.takeIf { it.isNotBlank() } ?: return null
        return Lyrics(null, text, "Genius")
    }

    private fun norm(s: String) = s.lowercase().onlyWordChars()

    companion object {
        private val tag = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")

        fun parseLrc(text: String): List<LyricLine> = text.lines().flatMap { line ->
            val stamps = tag.findAll(line).toList()
            if (stamps.isEmpty()) return@flatMap emptyList()
            val content = line.substring(stamps.last().range.last + 1).trim()
            stamps.map { m ->
                val (mm, ss, frac) = m.destructured
                val ms = when (frac.length) {
                    0 -> 0
                    1 -> frac.toInt() * 100
                    2 -> frac.toInt() * 10
                    else -> frac.take(3).toInt()
                }
                LyricLine(mm.toLong() * 60_000 + ss.toLong() * 1000 + ms, content)
            }
        }.sortedBy { it.timeMs }

        private fun matchingDivEnd(html: String, start: Int): Int {
            var depth = 0
            var i = start
            while (i < html.length) {
                if (html.startsWith("<div", i)) depth++
                else if (html.startsWith("</div>", i)) {
                    depth--
                    if (depth == 0) return i + 6
                }
                i++
            }
            return html.length
        }

        private fun removeExcluded(fragment: String): String {
            var s = fragment
            while (true) {
                val attr = s.indexOf("data-exclude-from-selection=\"true\"")
                if (attr < 0) return s
                val start = s.lastIndexOf("<div", attr)
                if (start < 0) return s
                s = s.removeRange(start, matchingDivEnd(s, start))
            }
        }

        fun extractGenius(html: String): String? {
            val parts = mutableListOf<String>()
            var from = 0
            while (true) {
                val attr = html.indexOf("data-lyrics-container=\"true\"", from)
                if (attr < 0) break
                val start = html.lastIndexOf("<div", attr)
                val end = matchingDivEnd(html, start)
                parts += removeExcluded(html.substring(start, end))
                from = end
            }
            if (parts.isEmpty()) return null
            return parts.joinToString("\n") { p ->
                p.replace(Regex("<br\\s*/?>"), "\n")
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&amp;", "&").replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'")
                    .replace("&lt;", "<").replace("&gt;", ">")
            }.lines().joinToString("\n") { it.trim() }.replace(Regex("\n{3,}"), "\n\n").trim()
        }
    }

    /** Podcast transcript (WebVTT, SRT, Podcasting 2.0 JSON, HTML or plain text) as lyrics. */
    private fun transcript(body: String): Lyrics {
        val text = body.trim()
        if (text.startsWith("{")) {
            val segs = runCatching { json.parseToJsonElement(text).jsonObject["segments"]!!.jsonArray }.getOrNull()
            if (segs != null) {
                val lines = segs.mapNotNull { e ->
                    val o = e.jsonObject
                    val start = o["startTime"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                    val b = o["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (b.isEmpty()) null else LyricLine((start * 1000).toLong(), b)
                }
                return Lyrics(mergeShort(lines), null, "Transcript")
            }
        }
        val cue = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->""")
        if (cue.containsMatchIn(text)) {
            val lines = mutableListOf<LyricLine>()
            text.replace("\r", "").split(Regex("\n\\s*\n")).forEach { block ->
                val rows = block.lines()
                val at = rows.indexOfFirst { cue.containsMatchIn(it) }
                if (at < 0) return@forEach
                val m = cue.find(rows[at])!!.groupValues
                val ms = ((m[1].toLongOrNull() ?: 0) * 3600 + m[2].toLong() * 60 + m[3].toLong()) * 1000 + m[4].padEnd(3, '0').toLong()
                val words = rows.drop(at + 1).joinToString(" ").replace(Regex("<[^>]+>"), "").trim()
                if (words.isNotEmpty()) lines += LyricLine(ms, words)
            }
            if (lines.isNotEmpty()) return Lyrics(mergeShort(lines), null, "Transcript")
        }
        val plain = text.replace(Regex("<(br|p|/p)[^>]*>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), "").trim()
        return Lyrics(null, plain.ifBlank { null }, "Transcript")
    }

    // cues of a word or two read badly as lyric lines: join them up to about a sentence
    private fun mergeShort(lines: List<LyricLine>): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        for (l in lines) {
            val last = out.lastOrNull()
            if (last != null && last.text.length < 60 && !last.text.endsWith(".") && !last.text.endsWith("?") && !last.text.endsWith("!")) out[out.lastIndex] = LyricLine(last.timeMs, last.text + " " + l.text)
            else out += l
        }
        return out
    }
}
