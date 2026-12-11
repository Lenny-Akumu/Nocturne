package app.nocturne.source

import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Section
import app.nocturne.model.SectionLayout
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.model.TrackDetails
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Deezer catalog through its public API (no sign-in): 30 s previews, full songs via YouTube Music. */
class DeezerProvider(
    private val http: HttpClient,
    youtube: YouTubeMusicProvider,
) : PreviewCatalog(youtube) {
    override val source = Source.DEEZER

    // preview links expire (hdnea=exp=…), so each one remembers when it was seen
    private val previews = app.nocturne.data.Lru<String, Pair<String, Long>>(3000)
    private val isrcs = app.nocturne.data.Lru<String, String>(2000)
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun get(path: String): JsonElement {
        val r = http.get("https://api.deezer.com/$path")
        if (!r.status.isSuccess()) throw SourceUnavailableException("Deezer: ${r.status}")
        val j = json.parseToJsonElement(r.bodyAsText())
        j.path("error", "message").str?.let { throw SourceUnavailableException("Deezer: $it") }
        return j
    }

    private fun keep(items: List<JsonElement>) {
        items.forEach { e -> val id = e.path("id").num?.toString() ?: return@forEach; e.path("preview").str?.takeIf { it.isNotBlank() }?.let { previews[id] = it to app.nocturne.nowMillis() } }
    }

    private fun tracksOf(items: List<JsonElement>, album: JsonElement? = null): List<Track> =
        items.mapNotNull { parseTrack(it, album) }.also { keep(items) }

    override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> {
        val q = query.encodeURLParameter()
        return when (filter) {
            SearchFilter.SONGS -> tracksOf(get("search?q=$q&limit=40").path("data").arr.orEmpty()).map { MediaEntry.Song(it) }
            SearchFilter.ALBUMS -> get("search/album?q=$q&limit=40").path("data").arr.orEmpty().mapNotNull { parseAlbum(it) }.map { MediaEntry.Collection(it) }
            SearchFilter.ARTISTS -> get("search/artist?q=$q&limit=25").path("data").arr.orEmpty().mapNotNull { parseArtist(it) }.map { MediaEntry.Collection(it) }
            SearchFilter.PLAYLISTS -> get("search/playlist?q=$q&limit=40").path("data").arr.orEmpty().mapNotNull { parsePlaylist(it) }.map { MediaEntry.Collection(it) }
        }
    }

    override suspend fun home(): List<Section> {
        val c = get("chart")
        return listOfNotNull(
            tracksOf(c.path("tracks", "data").arr.orEmpty()).takeIf { it.isNotEmpty() }
                ?.let { Section("Deezer charts", it.map { t -> MediaEntry.Song(t) }, SectionLayout.QUICK_PICKS, source) },
            c.path("albums", "data").arr.orEmpty().mapNotNull { parseAlbum(it) }.takeIf { it.isNotEmpty() }
                ?.let { Section("Top albums on Deezer", it.map { a -> MediaEntry.Collection(a) }, source = source) },
            c.path("playlists", "data").arr.orEmpty().mapNotNull { parsePlaylist(it) }.takeIf { it.isNotEmpty() }
                ?.let { Section("Popular playlists on Deezer", it.map { p -> MediaEntry.Collection(p) }, source = source) },
        )
    }

    override suspend fun collection(ref: CollectionRef): CollectionPage = when (ref.type) {
        CollectionType.ALBUM -> {
            val a = get("album/${ref.id}")
            CollectionPage(
                parseAlbum(a) ?: ref,
                tracksOf(a.path("tracks", "data").arr.orEmpty(), a),
                description = listOfNotNull(a.path("release_date").str?.take(4), a.path("label").str).joinToString(" · ").ifBlank { null },
            )
        }
        CollectionType.PLAYLIST -> {
            val p = get("playlist/${ref.id}")
            val items = p.path("tracks", "data").arr.orEmpty().toMutableList()
            val total = p.path("nb_tracks").num?.toInt() ?: items.size
            // long playlists come in pages
            while (items.size < total && items.size < 1000) {
                val more = runCatching { get("playlist/${ref.id}/tracks?index=${items.size}&limit=100").path("data").arr.orEmpty() }.getOrDefault(emptyList())
                if (more.isEmpty()) break
                items += more
            }
            CollectionPage(parsePlaylist(p) ?: ref, tracksOf(items), description = p.path("description").str?.takeIf { it.isNotBlank() })
        }
        CollectionType.ARTIST -> {
            val a = runCatching { get("artist/${ref.id}") }.getOrNull()
            val top = tracksOf(get("artist/${ref.id}/top?limit=50").path("data").arr.orEmpty())
            val albums = runCatching { get("artist/${ref.id}/albums?limit=50").path("data").arr.orEmpty().mapNotNull { parseAlbum(it, a.path("name").str ?: ref.title) } }.getOrDefault(emptyList())
            CollectionPage(
                parseArtist(a) ?: ref,
                top,
                stats = listOfNotNull(a.path("nb_fan").num?.takeIf { it > 0 }?.let { app.nocturne.i18n.t("%s fans", app.nocturne.model.compactCount(it)) }),
                sections = if (albums.isEmpty()) emptyList() else listOf(Section("Albums & singles", albums.map { MediaEntry.Collection(it) }, source = source)),
            )
        }
        CollectionType.LOCAL -> error("Local collections are handled by the library")
    }

    private suspend fun full(track: Track): JsonElement = get("track/${track.id}").also { t ->
        t.path("preview").str?.takeIf { it.isNotBlank() }?.let { previews[track.id] = it to app.nocturne.nowMillis() }
        t.path("isrc").str?.let { isrcs[track.id] = it }
    }

    override suspend fun previewUrl(track: Track): String? {
        previews[track.id]?.let { (url, at) -> if (fresh(url, at, app.nocturne.nowMillis())) return url }
        return full(track).path("preview").str?.takeIf { it.isNotBlank() }
    }

    override suspend fun isrc(track: Track): String? = isrcs[track.id] ?: full(track).path("isrc").str

    override suspend fun details(track: Track): TrackDetails {
        val t = full(track)
        return TrackDetails(
            released = t.path("release_date").str,
            album = t.path("album", "title").str,
            trackNumber = t.path("track_position").num?.toInt(),
            credits = t.path("contributors").arr.orEmpty().mapNotNull { c -> c.path("name").str?.let { (c.path("role").str ?: "Artist") to it } },
        )
    }

    override fun canOpen(url: String) = parseLink(url) != null || isShortLink(url)

    override suspend fun open(url: String): MediaEntry? {
        val (type, id) = parseLink(url) ?: (if (isShortLink(url)) expand(url)?.let { parseLink(it) } else null) ?: return null
        return when (type) {
            "track" -> parseTrack(full(Track(id, source, "")))?.let { MediaEntry.Song(it) }
            "album" -> MediaEntry.Collection(CollectionRef(id, source, CollectionType.ALBUM, "Album"))
            "playlist" -> MediaEntry.Collection(CollectionRef(id, source, CollectionType.PLAYLIST, "Playlist"))
            else -> MediaEntry.Collection(CollectionRef(id, source, CollectionType.ARTIST, "Artist"))
        }
    }

    /** Where a share link (deezer.page.link, link.deezer.com/s/…) leads: the redirect's end, or a deezer.com link in the page. */
    private suspend fun expand(url: String): String? = runCatching {
        val r = http.get(url.trim().let { if ("://" in it) it else "https://$it" })
        val end = r.call.request.url.toString()
        if (parseLink(end) != null) end else linkIn(r.bodyAsText())
    }.getOrNull()

    companion object {
        private const val PREVIEW_MAX_AGE = 60 * 60_000L

        /** Whether a preview link seen at [savedAt] still works: not past its exp= time (with a minute to spare) nor older than an hour. */
        fun fresh(url: String, savedAt: Long, now: Long): Boolean {
            if (now - savedAt > PREVIEW_MAX_AGE) return false
            val exp = Regex("exp(?:=|%3D)(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull() ?: return true
            return exp * 1000 - now > 60_000
        }

        /** [album] fills in what an album's own track list leaves out. */
        fun parseTrack(e: JsonElement?, album: JsonElement? = null): Track? {
            if (e.path("type").str.let { it != null && it != "track" }) return null
            val id = e.path("id").num?.toString() ?: return null
            val alb = e.path("album") ?: album
            val main = e.path("artist")
            val contributors = e.path("contributors").arr.orEmpty().mapNotNull { c -> c.path("name").str?.let { ArtistRef(it, c.path("id").num?.toString()) } }
            val artists = contributors.ifEmpty { listOfNotNull(main.path("name").str?.let { ArtistRef(it, main.path("id").num?.toString()) }) }
            return Track(
                id = id,
                source = Source.DEEZER,
                title = e.path("title").str ?: return null,
                artists = artists,
                album = alb.path("title").str,
                albumId = alb.path("id").num?.toString(),
                durationMs = (e.path("duration").num ?: 0) * 1000,
                artworkUrl = alb.path("cover_xl").str ?: alb.path("cover_big").str,
                explicit = e.path("explicit_lyrics").bool ?: false,
                url = e.path("link").str ?: "https://www.deezer.com/track/$id",
            )
        }

        fun parseAlbum(e: JsonElement?, artist: String? = null): CollectionRef? {
            return CollectionRef(
                e.path("id").num?.toString() ?: return null,
                Source.DEEZER,
                CollectionType.ALBUM,
                e.path("title").str ?: return null,
                e.path("artist", "name").str ?: artist,
                e.path("cover_xl").str ?: e.path("cover_big").str,
            )
        }

        fun parseArtist(e: JsonElement?): CollectionRef? {
            return CollectionRef(
                e.path("id").num?.toString() ?: return null,
                Source.DEEZER,
                CollectionType.ARTIST,
                e.path("name").str ?: return null,
                "Artist",
                e.path("picture_xl").str ?: e.path("picture_big").str,
            )
        }

        fun parsePlaylist(e: JsonElement?): CollectionRef? {
            return CollectionRef(
                e.path("id").num?.toString() ?: return null,
                Source.DEEZER,
                CollectionType.PLAYLIST,
                e.path("title").str ?: return null,
                e.path("creator", "name").str ?: e.path("user", "name").str,
                e.path("picture_xl").str ?: e.path("picture_big").str,
            )
        }

        fun isShortLink(url: String) = "deezer.page.link/" in url || "link.deezer.com/s/" in url

        /** First deezer.com link to a track, album, playlist or artist in a page. */
        fun linkIn(html: String): String? =
            Regex("https?://(?:www\\.)?deezer\\.com/[^\"'\\s<>]+").findAll(html).map { it.value }.firstOrNull { parseLink(it) != null }

        /** ("track" | "album" | "playlist" | "artist", id) from a deezer.com link. */
        fun parseLink(url: String): Pair<String, String>? {
            if ("deezer.com/" !in url) return null
            val m = Regex("deezer\\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist|artist)/(\\d+)").find(url) ?: return null
            return m.groupValues[1] to m.groupValues[2]
        }
    }
}
