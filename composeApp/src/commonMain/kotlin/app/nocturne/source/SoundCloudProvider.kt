package app.nocturne.source

import app.nocturne.data.AccountsStore
import app.nocturne.model.AccountLibrary
import app.nocturne.model.ArtistRef
import app.nocturne.model.AudioQuality
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.MediaEntry
import app.nocturne.model.ResolvedStream
import app.nocturne.model.SearchFilter
import app.nocturne.model.Section
import app.nocturne.model.SectionLayout
import app.nocturne.model.Source
import app.nocturne.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class SoundCloudProvider(
    private val newPipe: NewPipeBackend,
    private val http: HttpClient,
    private val accounts: AccountsStore,
) : MusicProvider {
    override val source = Source.SOUNDCLOUD

    private val json = Json { ignoreUnknownKeys = true }

    override val isSignedIn: Boolean get() = accounts.value.soundcloudSignedIn

    private suspend fun api(path: String, signed: Boolean = true): JsonElement {
        val clientId = newPipe.soundcloudClientId()
        val sep = if (path.contains('?')) '&' else '?'
        val token = accounts.value.soundcloudToken.takeIf { signed && it.isNotBlank() }
        val response = http.get("https://api-v2.soundcloud.com/$path${sep}client_id=$clientId") {
            header("Origin", "https://soundcloud.com")
            header("Referer", "https://soundcloud.com/")
            token?.let { header("Authorization", "OAuth $it") }
        }
        // a stale login shouldn't break public reads
        if (response.status.value == 401 && token != null) return runCatching { api(path, signed = false) }
            .getOrElse { throw SourceUnavailableException("SoundCloud session expired, sign in again") }
        if (response.status.value == 401) throw SourceUnavailableException("SoundCloud: access refused (401)")
        if (!response.status.isSuccess()) throw SourceUnavailableException("SoundCloud: ${response.status}")
        return json.parseToJsonElement(response.bodyAsText())
    }

    suspend fun signIn(token: String) {
        val clean = token.trim().removePrefix("OAuth ").substringAfter("oauth_token=").substringBefore(';').trim()
        accounts.update { it.copy(soundcloudToken = clean) }
        val me = runCatching { api("me") }.getOrElse {
            accounts.update { a -> a.copy(soundcloudToken = "") }
            throw it
        }
        accounts.update { it.copy(soundcloudUserId = me.path("id").num, soundcloudName = me.path("username").str ?: "SoundCloud user", soundcloudAvatar = me.path("avatar_url").str) }
    }

    fun signOut() = accounts.update { it.copy(soundcloudToken = "", soundcloudUserId = null, soundcloudName = null, soundcloudAvatar = null) }

    override suspend fun library(): AccountLibrary? {
        val id = accounts.value.soundcloudUserId ?: return null
        if (!isSignedIn) return null
        val own = api("users/$id/playlists_without_albums?limit=50").path("collection").arr.orEmpty().mapNotNull { playlistRef(it) }
        val liked = runCatching { api("users/$id/playlist_likes?limit=50").path("collection").arr.orEmpty().mapNotNull { playlistRef(it.path("playlist")) } }.getOrDefault(emptyList())
        val albums = runCatching { api("users/$id/albums?limit=50").path("collection").arr.orEmpty().mapNotNull { playlistRef(it)?.copy(type = CollectionType.ALBUM) } }.getOrDefault(emptyList())
        val artists = runCatching {
            api("users/$id/followings?limit=50").path("collection").arr.orEmpty().mapNotNull { u ->
                val url = u.path("permalink_url").str ?: return@mapNotNull null
                CollectionRef(url, source, CollectionType.ARTIST, u.path("username").str ?: return@mapNotNull null, "Artist", u.path("avatar_url").str?.let(::upscaleArtwork))
            }
        }.getOrDefault(emptyList())
        return AccountLibrary(source, LikesRef, own + liked, albums, artists)
    }

    private val playlistIds = mutableMapOf<String, Long>()

    override suspend fun editablePlaylists(): List<CollectionRef> {
        val id = accounts.value.soundcloudUserId ?: return emptyList()
        if (!isSignedIn) return emptyList()
        return api("users/$id/playlists_without_albums?limit=100").path("collection").arr.orEmpty().mapNotNull { e ->
            playlistRef(e)?.also { ref -> e.path("id").num?.let { playlistIds[ref.id] = it } }
        }
    }

    /** Two-letter country a SoundCloud profile shows, if its owner set one. */
    suspend fun userCountry(url: String): String? =
        api("resolve?url=${url.encodeURLParameter()}", signed = false).path("country_code").str?.uppercase()?.takeIf { it.length == 2 }

    private suspend fun resolveId(url: String): Long =
        api("resolve?url=${url.encodeURLParameter()}").path("id").num ?: throw SourceUnavailableException("SoundCloud: not found")

    private suspend fun playlistTrackIds(pid: Long): List<Long> =
        api("playlists/$pid").path("tracks").arr.orEmpty().mapNotNull { it.path("id").num }

    private suspend fun write(method: HttpMethod, path: String, playlist: Map<String, JsonElement>): JsonElement? {
        val clientId = newPipe.soundcloudClientId()
        val r = http.request("https://api-v2.soundcloud.com/$path?client_id=$clientId") {
            this.method = method
            header("Authorization", "OAuth ${accounts.value.soundcloudToken}")
            contentType(ContentType.Application.Json)
            setBody(JsonObject(mapOf("playlist" to JsonObject(playlist))).toString())
        }
        if (r.status.value == 401) throw SourceUnavailableException("SoundCloud session expired, sign in again")
        if (!r.status.isSuccess()) throw SourceUnavailableException("SoundCloud: ${r.status}")
        return runCatching { json.parseToJsonElement(r.bodyAsText()) }.getOrNull()
    }

    private fun ids(list: List<Long>) = JsonArray(list.map { JsonPrimitive(it) })

    override suspend fun addToPlaylist(playlistId: String, tracks: List<Track>) {
        val pid = playlistIds[playlistId] ?: resolveId(playlistId)
        val add = tracks.map { resolveId(it.url ?: it.id) }
        write(HttpMethod.Put, "playlists/$pid", mapOf("tracks" to ids((playlistTrackIds(pid) + add).distinct())))
    }

    override suspend fun removeFromPlaylist(playlistId: String, track: Track) {
        val pid = playlistIds[playlistId] ?: resolveId(playlistId)
        val tid = resolveId(track.url ?: track.id)
        write(HttpMethod.Put, "playlists/$pid", mapOf("tracks" to ids(playlistTrackIds(pid).filter { it != tid })))
    }

    override suspend fun createPlaylist(name: String, tracks: List<Track>): CollectionRef {
        val add = tracks.map { resolveId(it.url ?: it.id) }
        val created = write(HttpMethod.Post, "playlists", mapOf("title" to JsonPrimitive(name), "sharing" to JsonPrimitive("private"), "tracks" to ids(add)))
        val ref = playlistRef(created) ?: throw SourceUnavailableException("Couldn't create playlist")
        created.path("id").num?.let { playlistIds[ref.id] = it }
        return ref
    }

    private fun playlistRef(e: JsonElement?): CollectionRef? {
        val url = e.path("permalink_url").str ?: return null
        val art = e.path("artwork_url").str ?: e.path("tracks", 0, "artwork_url").str
        return CollectionRef(url, source, CollectionType.PLAYLIST, e.path("title").str ?: return null, e.path("user", "username").str, art?.let(::upscaleArtwork))
    }

    private fun scTrack(e: JsonElement?): Track? {
        val url = e.path("permalink_url").str ?: return null
        return Track(
            id = url,
            source = source,
            title = e.path("title").str ?: return null,
            artists = listOfNotNull(e.path("user", "username").str?.let { ArtistRef(it, e.path("user", "permalink_url").str) }),
            durationMs = e.path("full_duration").num ?: e.path("duration").num ?: 0,
            artworkUrl = (e.path("artwork_url").str ?: e.path("user", "avatar_url").str)?.let(::upscaleArtwork),
            url = url,
        )
    }

    override suspend fun rate(track: Track, rating: Rating) {
        val uid = accounts.value.soundcloudUserId ?: return
        if (!isSignedIn) return
        val url = track.url ?: track.id
        val trackId = api("resolve?url=${url.encodeURLParameter()}").path("id").num ?: return
        val clientId = newPipe.soundcloudClientId()
        http.request("https://api-v2.soundcloud.com/users/$uid/track_likes/$trackId?client_id=$clientId") {
            method = if (rating == Rating.LIKE) HttpMethod.Put else HttpMethod.Delete
            header("Authorization", "OAuth ${accounts.value.soundcloudToken}")
        }
    }

    override suspend fun likedTracks(): List<Track> = likes(20_000)

    private suspend fun likes(max: Int): List<Track> {
        val id = accounts.value.soundcloudUserId ?: return emptyList()
        val tracks = mutableListOf<Track>()
        var next: String? = "users/$id/track_likes?limit=100"
        while (next != null && tracks.size < max) {
            val page = api(next)
            page.path("collection").arr.orEmpty().mapNotNullTo(tracks) { scTrack(it.path("track")) }
            next = page.path("next_href").str?.substringAfter("api-v2.soundcloud.com/")?.replace(Regex("[&?]client_id=[^&]*"), "")
        }
        return tracks
    }

    private val trackIds = mutableMapOf<String, Long>()

    private suspend fun trackIdOf(track: Track): Long {
        trackIds[track.key]?.let { return it }
        val direct = Regex("(?:tracks[:/])(\\d+)").find(track.id + " " + track.url.orEmpty())?.groupValues?.get(1)?.toLongOrNull()
        val id = direct ?: run {
            val url = (track.url ?: track.id).let { if (it.startsWith("http")) it else "https://soundcloud.com/$it" }
            runCatching { resolveId(url) }.getOrNull()
                ?: runCatching { resolveId(url.substringBefore('?').replace("://m.", "://")) }.getOrNull()
                ?: throw SourceUnavailableException("SoundCloud: couldn't find this track")
        }
        trackIds[track.key] = id
        return id
    }

    /** Timed comments, newest first; [next] continues a previous page. */
    suspend fun comments(track: Track, next: String? = null): CommentsPage {
        val page = if (next != null) api(next) else {
            val id = trackIdOf(track)
            // the web player's own query first, the older ones as a fallback
            val queries = listOf(
                "tracks/$id/comments?sort=newest&threaded=1&limit=20&offset=0&linked_partitioning=1",
                "tracks/$id/comments?threaded=0&filter_replies=0&limit=20&offset=0&linked_partitioning=1",
                "tracks/soundcloud:tracks:$id/comments?sort=newest&threaded=1&limit=20&offset=0&linked_partitioning=1",
            )
            var last: Throwable? = null
            queries.firstNotNullOfOrNull { q -> runCatching { api(q) }.onFailure { last = it }.getOrNull()?.takeIf { it.path("collection") != null } }
                ?: throw last ?: SourceUnavailableException("SoundCloud: no comments")
        }
        val items = page.path("collection").arr.orEmpty().mapNotNull { c ->
            val body = c.path("body").str?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            YtComment(
                id = (c.path("id").num?.toString() ?: c.path("urn").str ?: return@mapNotNull null),
                author = c.path("user").path("username").str ?: "SoundCloud",
                avatar = c.path("user").path("avatar_url").str,
                text = body,
                time = c.path("created_at").str?.take(10),
                likes = null,
                replies = null,
                atMs = c.path("timestamp").num,
            )
        }
        val nextPath = page.path("next_href").str?.substringAfter("api-v2.soundcloud.com/")?.replace(Regex("[&?]client_id=[^&]*"), "")
            ?.let { if (!it.contains('?') && it.contains('&')) it.replaceFirst('&', '?') else it }
        return CommentsPage(items, nextPath?.takeIf { items.isNotEmpty() })
    }

    override suspend fun search(query: String, filter: SearchFilter) = newPipe.search(source, query, filter)

    override suspend fun home(): List<Section> {
        val mine = if (isSignedIn) runCatching {
            val likes = likes(24).take(24)
            val lib = library()
            listOfNotNull(
                likes.takeIf { it.isNotEmpty() }?.let { Section("Your SoundCloud likes", it.map { t -> MediaEntry.Song(t) }, SectionLayout.QUICK_PICKS, source) },
                lib?.playlists?.takeIf { it.isNotEmpty() }?.let { Section("Your SoundCloud playlists", it.map { p -> MediaEntry.Collection(p) }, source = source) },
            )
        }.getOrDefault(emptyList()) else emptyList()
        val charts = runCatching { newPipe.charts(source) }.getOrDefault(emptyList())
        if (charts.isEmpty()) return mine
        return mine + Section("SoundCloud charts", charts.map { MediaEntry.Song(it) }, SectionLayout.QUICK_PICKS, source)
    }

    override suspend fun collection(ref: CollectionRef): CollectionPage = when {
        ref.id == LikesRef.id -> likedTracks().let { CollectionPage(LikesRef.copy(subtitle = app.nocturne.i18n.t("%s songs", it.size), artworkUrl = it.firstOrNull()?.artworkUrl), it) }
        ref.type == CollectionType.ARTIST -> newPipe.channel(source, ref.id, ref)
        else -> newPipe.playlist(source, ref.id, ref)
    }

    override suspend fun stream(track: Track, quality: AudioQuality): ResolvedStream =
        newPipe.stream(source, track.url ?: track.id, quality)

    override suspend fun details(track: Track): app.nocturne.model.TrackDetails {
        val j = api("tracks/${trackIdOf(track)}")
        return app.nocturne.model.TrackDetails(
            released = (j.path("release_date").str ?: j.path("display_date").str ?: j.path("created_at").str)?.take(10),
            plays = j.path("playback_count").num,
            likes = j.path("likes_count").num,
            reposts = j.path("reposts_count").num,
            comments = j.path("comment_count").num,
            genre = j.path("genre").str?.takeIf { it.isNotBlank() },
            label = j.path("label_name").str?.takeIf { it.isNotBlank() } ?: j.path("publisher_metadata", "p_line").str?.takeIf { it.isNotBlank() },
            album = j.path("publisher_metadata", "album_title").str?.takeIf { it.isNotBlank() },
            credits = listOfNotNull(
                j.path("publisher_metadata", "writer_composer").str?.takeIf { it.isNotBlank() }?.let { "Composer" to it },
                j.path("publisher_metadata", "artist").str?.takeIf { it.isNotBlank() }?.let { "Artist" to it },
            ),
        )
    }

    override suspend fun related(track: Track): List<Track> =
        runCatching { newPipe.related(source, track.url ?: track.id) }.getOrDefault(emptyList())

    override fun canOpen(url: String) = url.contains("soundcloud.com")

    override suspend fun open(url: String): MediaEntry? {
        val clean = url.substringBefore('?').trimEnd('/')
        val path = clean.substringAfter("soundcloud.com/", "")
        val segments = path.split('/').filter { it.isNotEmpty() }
        return when {
            segments.size >= 3 && segments[1] == "sets" -> MediaEntry.Collection(newPipe.playlist(source, clean, null).ref)
            segments.size == 1 -> MediaEntry.Collection(newPipe.channel(source, clean, null).ref)
            segments.size >= 2 -> MediaEntry.Song(newPipe.track(source, clean))
            else -> null
        }
    }

    companion object {
        val LikesRef = CollectionRef("me:likes", Source.SOUNDCLOUD, CollectionType.PLAYLIST, "Liked tracks", "SoundCloud")
    }
}
