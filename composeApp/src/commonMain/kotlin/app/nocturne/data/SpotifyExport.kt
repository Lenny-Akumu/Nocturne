package app.nocturne.data

import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Spotify's "Download your data" archive: playlists and liked songs, no sign-in. */
object SpotifyExport {
    data class Result(val playlists: List<Pair<String, List<Track>>>, val liked: List<Track>)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Picked files: the zip itself or the JSON files from it. Null if nothing usable was found. */
    fun read(files: List<Pair<String, ByteArray>>, unzip: (ByteArray) -> Map<String, ByteArray>?): Result? {
        val all = buildList {
            files.forEach { (name, bytes) ->
                if (name.endsWith(".zip", true)) unzip(bytes)?.forEach { (n, b) -> add(n to b) } ?: throw ZipUnsupported()
                else add(name to bytes)
            }
        }
        val playlists = mutableListOf<Pair<String, List<Track>>>()
        val liked = mutableListOf<Track>()
        all.forEach { (path, bytes) ->
            val name = path.substringAfterLast('/')
            when {
                name.startsWith("Playlist", true) && name.endsWith(".json", true) -> parse(bytes)?.let { playlists += readPlaylists(it) }
                name.equals("YourLibrary.json", true) -> parse(bytes)?.let { liked += readLiked(it) }
            }
        }
        if (playlists.isEmpty() && liked.isEmpty()) return null
        return Result(playlists.filter { it.second.isNotEmpty() }, liked.distinctBy { it.key })
    }

    class ZipUnsupported : Exception()

    private fun parse(bytes: ByteArray): JsonElement? = runCatching { json.parseToJsonElement(bytes.decodeToString()) }.getOrNull()

    private fun readPlaylists(root: JsonElement): List<Pair<String, List<Track>>> =
        (root.obj?.get("playlists") as? JsonArray).orEmpty().mapNotNull { p ->
            val o = p.obj ?: return@mapNotNull null
            val name = o.str("name") ?: return@mapNotNull null
            val tracks = (o["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                val i = item.obj ?: return@mapNotNull null
                val t = i["track"]?.obj ?: i
                track(t.str("trackName"), t.str("artistName"), t.str("albumName"), t.str("trackUri"))
            }
            name to tracks
        }

    private fun readLiked(root: JsonElement): List<Track> =
        (root.obj?.get("tracks") as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            track(o.str("track"), o.str("artist"), o.str("album"), o.str("uri"))
        }

    private fun track(title: String?, artist: String?, album: String?, uri: String?): Track? {
        if (title.isNullOrBlank()) return null
        val id = uri?.takeIf { it.startsWith("spotify:track:") }?.removePrefix("spotify:track:") ?: return null
        return Track(
            id = id, source = Source.SPOTIFY, title = title,
            artists = artist?.split(", ")?.filter { it.isNotBlank() }?.map { ArtistRef(it) }.orEmpty(),
            album = album?.takeIf { it.isNotBlank() },
            url = "https://open.spotify.com/track/$id",
        )
    }

    private val JsonElement.obj get() = this as? JsonObject
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
}
