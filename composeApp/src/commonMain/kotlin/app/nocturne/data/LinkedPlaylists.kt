package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.model.MediaEntry
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.nowMillis
import kotlinx.coroutines.delay

/** Playlists imported by link stay in step with the original (e.g. Spotify's Your Top Songs). */
object LinkedPlaylists {
    private const val EVERY = 6 * 60 * 60_000L

    fun sourceOf(origin: String): Source = when {
        "spotify" in origin || origin.startsWith("playlist:") || origin.startsWith("album:") -> Source.SPOTIFY
        "soundcloud" in origin -> Source.SOUNDCLOUD
        else -> Source.YOUTUBE_MUSIC
    }

    suspend fun fetch(graph: AppGraph, origin: String): List<Track> =
        if (sourceOf(origin) == Source.SPOTIFY) graph.spotify.importCollection(origin).second
        else {
            val entry = graph.openUrl(origin) as? MediaEntry.Collection ?: return emptyList()
            graph.provider(entry.ref.source).collection(entry.ref).tracks
        }

    suspend fun syncNow(graph: AppGraph, id: String): Boolean {
        val p = graph.library.state.value.playlists.firstOrNull { it.id == id } ?: return false
        val origin = p.origin ?: return false
        var tracks = runCatching { fetch(graph, origin) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return false
        // Spotify's public page stops at ~100 songs: don't cut a longer playlist down to that
        if (sourceOf(origin) == Source.SPOTIFY && tracks.size in 90..100 && p.tracks.size > tracks.size) {
            val got = tracks.mapTo(HashSet()) { it.key }
            tracks = tracks + p.tracks.drop(tracks.size).filter { it.key !in got }
        }
        graph.library.syncLinked(id, tracks)
        return true
    }

    suspend fun loop(graph: AppGraph) {
        delay(20_000)
        while (true) {
            graph.library.state.value.playlists
                .filter { it.origin != null && nowMillis() - it.syncedAt > EVERY }
                .forEach { syncNow(graph, it.id); delay(3_000) }
            delay(30 * 60_000L)
        }
    }
}
