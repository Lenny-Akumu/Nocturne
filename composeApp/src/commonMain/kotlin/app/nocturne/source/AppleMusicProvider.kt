package app.nocturne.source

import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Section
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

/** Apple Music catalog through the public iTunes Search API (no sign-in): 30 s previews, full songs via YouTube Music. */
class AppleMusicProvider(
    private val http: HttpClient,
    private val country: () -> String,
    youtube: YouTubeMusicProvider,
) : PreviewCatalog(youtube) {
    override val source = Source.APPLE_MUSIC
    override val previewMime = "audio/mp4"

    private val previews = app.nocturne.data.Lru<String, String>(3000)
    private val json = Json { ignoreUnknownKeys = true }

    // storefronts of things opened from a link (an album only sold in Japan is only found in "jp")
    private val stores = app.nocturne.data.Lru<String, String>(500)

    private fun store() = country().trim().lowercase().takeIf { it.length == 2 } ?: "us"
    private fun storeFor(id: String) = stores[id] ?: store()

    private suspend fun get(path: String, store: String = store()): JsonElement {
        val sep = if ('?' in path) '&' else '?'
        val r = http.get("https://itunes.apple.com/$path${sep}country=$store&media=music")
        if (!r.status.isSuccess()) throw SourceUnavailableException("Apple Music: ${r.status}")
        return json.parseToJsonElement(r.bodyAsText())
    }

    private fun remember(e: JsonElement?) {
        e.path("results").arr.orEmpty().forEach { r ->
            val id = r.path("trackId").num?.toString() ?: return@forEach
            r.path("previewUrl").str?.let { previews[id] = it }
        }
    }

    override suspend fun search(query: String, filter: SearchFilter): List<MediaEntry> {
        val term = query.encodeURLParameter()
        return when (filter) {
            SearchFilter.SONGS -> get("search?term=$term&entity=song&limit=40").let { j -> parseTracks(j).also { remember(j) }.map { MediaEntry.Song(it) } }
            SearchFilter.ALBUMS -> parseAlbums(get("search?term=$term&entity=album&limit=40")).map { MediaEntry.Collection(it) }
            SearchFilter.ARTISTS -> parseArtists(get("search?term=$term&entity=musicArtist&limit=25")).map { MediaEntry.Collection(it) }
            // the public API has no playlists
            SearchFilter.PLAYLISTS -> emptyList()
        }
    }

    override suspend fun collection(ref: CollectionRef): CollectionPage = when (ref.type) {
        CollectionType.ALBUM -> {
            val j = get("lookup?id=${ref.id}&entity=song&limit=200", storeFor(ref.id))
            val tracks = parseTracks(j).also { remember(j); keepStore(ref.id, it) }
            val head = parseAlbums(j).firstOrNull()
            CollectionPage(
                (head ?: ref).copy(id = ref.id, subtitle = head?.subtitle ?: ref.subtitle, artworkUrl = head?.artworkUrl ?: ref.artworkUrl),
                tracks,
                description = j.path("results").arr?.firstOrNull { it.path("wrapperType").str == "collection" }.path("copyright").str,
            )
        }
        CollectionType.ARTIST -> {
            val songs = get("lookup?id=${ref.id}&entity=song&limit=50", storeFor(ref.id))
            val albums = runCatching { parseAlbums(get("lookup?id=${ref.id}&entity=album&limit=50", storeFor(ref.id))) }.getOrDefault(emptyList())
            val tracks = parseTracks(songs).also { remember(songs); keepStore(ref.id, it) }
            albums.forEach { a -> stores[ref.id]?.let { stores[a.id] = it } }
            val name = songs.path("results").arr?.firstOrNull { it.path("wrapperType").str == "artist" }.path("artistName").str ?: ref.title
            val genre = songs.path("results").arr?.firstOrNull { it.path("wrapperType").str == "artist" }.path("primaryGenreName").str
            CollectionPage(
                ref.copy(title = name, subtitle = "Artist", artworkUrl = ref.artworkUrl ?: albums.firstOrNull()?.artworkUrl),
                tracks.distinctBy { it.title.lowercase() },
                stats = listOfNotNull(genre),
                sections = if (albums.isEmpty()) emptyList() else listOf(Section("Albums & singles", albums.map { MediaEntry.Collection(it) }, source = source)),
            )
        }
        else -> throw SourceUnavailableException("Apple Music: not supported")
    }

    override suspend fun previewUrl(track: Track): String? =
        previews[track.id] ?: get("lookup?id=${track.id}", storeFor(track.id)).path("results", 0, "previewUrl").str?.also { previews[track.id] = it }

    // songs of something opened in another storefront are looked up there too
    private fun keepStore(parent: String, tracks: List<Track>) {
        val sf = stores[parent] ?: return
        tracks.forEach { stores[it.id] = sf }
    }

    override suspend fun details(track: Track): TrackDetails? {
        val r = get("lookup?id=${track.id}", storeFor(track.id)).path("results", 0) ?: return null
        return TrackDetails(
            released = r.path("releaseDate").str?.take(10),
            genre = r.path("primaryGenreName").str,
            album = r.path("collectionName").str,
            trackNumber = r.path("trackNumber").num?.toInt(),
        )
    }

    override fun canOpen(url: String) = parseLink(url) != null

    override suspend fun open(url: String): MediaEntry? {
        val link = parseLink(url) ?: return null
        storefront(url)?.let { stores[link.second] = it }
        return when (link.first) {
            "song" -> parseTracks(get("lookup?id=${link.second}", storeFor(link.second))).firstOrNull()?.let { MediaEntry.Song(it) }
            "album" -> MediaEntry.Collection(CollectionRef(link.second, source, CollectionType.ALBUM, "Album"))
            "artist" -> MediaEntry.Collection(CollectionRef(link.second, source, CollectionType.ARTIST, "Artist"))
            else -> null
        }
    }

    companion object {
        fun artwork(url: String?): String? = url?.replace("100x100", "600x600")

        fun parseTrack(r: JsonElement?): Track? {
            if (r.path("wrapperType").str != "track" || r.path("kind").str.let { it != null && it != "song" }) return null
            val id = r.path("trackId").num?.toString() ?: return null
            return Track(
                id = id,
                source = Source.APPLE_MUSIC,
                title = r.path("trackName").str ?: return null,
                artists = listOfNotNull(r.path("artistName").str?.let { ArtistRef(it, r.path("artistId").num?.toString()) }),
                album = r.path("collectionName").str,
                albumId = r.path("collectionId").num?.toString(),
                durationMs = r.path("trackTimeMillis").num ?: 0,
                artworkUrl = artwork(r.path("artworkUrl100").str),
                explicit = r.path("trackExplicitness").str == "explicit",
                url = r.path("trackViewUrl").str?.substringBefore("&uo="),
            )
        }

        fun parseTracks(j: JsonElement?): List<Track> = j.path("results").arr.orEmpty().mapNotNull { parseTrack(it) }

        fun parseAlbums(j: JsonElement?): List<CollectionRef> = j.path("results").arr.orEmpty().mapNotNull { r ->
            if (r.path("wrapperType").str != "collection") return@mapNotNull null
            CollectionRef(
                r.path("collectionId").num?.toString() ?: return@mapNotNull null,
                Source.APPLE_MUSIC,
                CollectionType.ALBUM,
                r.path("collectionName").str ?: return@mapNotNull null,
                r.path("artistName").str,
                artwork(r.path("artworkUrl100").str),
            )
        }

        fun parseArtists(j: JsonElement?): List<CollectionRef> = j.path("results").arr.orEmpty().mapNotNull { r ->
            if (r.path("wrapperType").str != "artist") return@mapNotNull null
            CollectionRef(
                r.path("artistId").num?.toString() ?: return@mapNotNull null,
                Source.APPLE_MUSIC,
                CollectionType.ARTIST,
                r.path("artistName").str ?: return@mapNotNull null,
                r.path("primaryGenreName").str ?: "Artist",
            )
        }

        /** ("song" | "album" | "artist", id) from a music.apple.com link; null for what the public API can't open (playlists, stations). */
        fun parseLink(url: String): Pair<String, String>? {
            val u = url.trim()
            if ("music.apple.com/" !in u && "itunes.apple.com/" !in u) return null
            if (Regex("/(playlist|station|curator|music-video|room)/").containsMatchIn(u)) return null
            Regex("[?&]i=(\\d+)").find(u)?.let { return "song" to it.groupValues[1] }
            val m = Regex("/(song|album|artist)/(?:[^/?#]+/)?(?:id)?(\\d+)").find(u) ?: return null
            return m.groupValues[1] to m.groupValues[2]
        }

        /** The storefront ("us", "jp"…) a link points into, if it names one. */
        fun storefront(url: String): String? =
            Regex("(?:music|itunes)\\.apple\\.com/([a-z]{2})(?:/|$|\\?)").find(url.trim().lowercase())?.groupValues?.get(1)
    }
}
