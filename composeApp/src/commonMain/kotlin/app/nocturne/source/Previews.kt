package app.nocturne.source

import app.nocturne.FileStore
import app.nocturne.model.AudioQuality
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track
import kotlinx.coroutines.flow.MutableStateFlow

/** Track keys whose audio is the service's 30-second preview, not the full song (kept across launches). */
object Previews {
    private const val FILE = "previews.txt"

    val keys = MutableStateFlow(runCatching { FileStore.read(FILE)?.lines()?.filter { it.isNotBlank() }?.toSet() }.getOrNull() ?: emptySet())

    fun isPreview(track: Track) = track.key in keys.value

    fun mark(track: Track, preview: Boolean) {
        val now = keys.value
        val next = if (preview) (now + track.key).toList().takeLast(500).toSet() else now - track.key
        if (next == now) return
        keys.value = next
        runCatching { FileStore.write(FILE, next.joinToString("\n")) }
    }
}

/**
 * Public catalogs that only serve 30 s previews (Apple Music, Deezer):
 * the full song comes from its YouTube Music match, the preview is the fallback.
 */
abstract class PreviewCatalog(private val youtube: YouTubeMusicProvider) : MusicProvider {
    private val matches = app.nocturne.data.Lru<String, Track>(2000)
    private val misses = app.nocturne.data.Lru<String, Long>(500)

    /** The 30 s preview url, or null if the service has none for this track. */
    protected abstract suspend fun previewUrl(track: Track): String?

    /** ISRC for an exact match, when the service tells it. */
    protected open suspend fun isrc(track: Track): String? = null

    protected open val previewMime = "audio/mpeg"

    protected open suspend fun findMatch(track: Track, isrc: String?): Track? =
        youtube.bestMatch(track.title, track.artists.firstOrNull()?.name.orEmpty(), track.durationMs, track.artists.map { it.name }, isrc)

    suspend fun match(track: Track): Track? {
        matches[track.key]?.let { return it }
        // don't search again for a song that just had no match
        misses[track.key]?.let { if (app.nocturne.nowMillis() - it < 10 * 60_000) return null }
        val code = try {
            kotlinx.coroutines.withTimeout(4_000) { isrc(track) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) { null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        val m = try {
            findMatch(track, code)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // a network hiccup isn't "no match": try again next time
            return null
        }
        if (m == null) misses[track.key] = app.nocturne.nowMillis() else matches[track.key] = m
        return m
    }

    override suspend fun stream(track: Track, quality: AudioQuality): ResolvedStream {
        val full = match(track)?.let { m -> runCatching { youtube.stream(m, quality) }.getOrNull() }
        if (full != null) {
            Previews.mark(track, false)
            return full
        }
        val preview = runCatching { previewUrl(track) }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: throw SourceUnavailableException(app.nocturne.i18n.t("No exact copy of “%s” to play", track.title))
        Previews.mark(track, true)
        return ResolvedStream(preview, mimeType = previewMime, preview = true)
    }

    override suspend fun related(track: Track): List<Track> = match(track)?.let { youtube.related(it) }.orEmpty()

    override suspend fun videoStream(track: Track): String? = match(track)?.let { youtube.videoStream(it) }
}
