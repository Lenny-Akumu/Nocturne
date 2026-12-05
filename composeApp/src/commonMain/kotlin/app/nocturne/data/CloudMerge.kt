package app.nocturne.data

import app.nocturne.model.CollectionRef
import app.nocturne.model.Track
import kotlinx.serialization.Serializable

@Serializable
internal data class LibraryPart(
    val liked: List<Track> = emptyList(),
    val saved: List<CollectionRef> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val folders: Map<String, List<String>> = emptyMap(),
    val notInterested: List<Track> = emptyList(),
    val dislikedArtists: Map<String, Int> = emptyMap(),
) {
    val empty get() = liked.isEmpty() && saved.isEmpty() && playlists.isEmpty()
}

@Serializable
internal data class HistoryPart(
    val history: List<HistoryEntry> = emptyList(),
    val plays: List<PlayEvent> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val recapArchive: Map<String, MonthSnap> = emptyMap(),
)

/**
 * Three-way merges against the last version both sides agreed on ([base]):
 * what this device removed stays removed, what it added is kept, and the rest comes from the cloud.
 * Without a base (first sign-in) it's a plain union.
 */
internal object CloudMerge {
    private fun <T, K> list(base: List<T>?, local: List<T>, remote: List<T>, key: (T) -> K): List<T> {
        if (base == null) return (local + remote).distinctBy(key)
        val b = base.mapTo(HashSet(), key)
        val l = local.mapTo(HashSet(), key)
        val r = remote.mapTo(HashSet(), key)
        return local.filter { key(it) !in b && key(it) !in r } + remote.filter { key(it) in l || key(it) !in b }
    }

    private fun <V> map(base: Map<String, V>?, local: Map<String, V>, remote: Map<String, V>): Map<String, V> {
        if (base == null) return remote + local
        val out = remote.toMutableMap()
        for ((k, v) in local) if (base[k] != v) out[k] = v
        for (k in base.keys) if (k !in local) out.remove(k)
        return out
    }

    private fun tracks(base: List<Track>?, local: List<Track>, remote: List<Track>): List<Track> {
        if (base == null) return (local + remote).distinctBy { it.key }
        if (local == base) return remote
        if (remote == base) return local
        val b = base.mapTo(HashSet()) { it.key }
        val r = remote.mapTo(HashSet()) { it.key }
        val l = local.mapTo(HashSet()) { it.key }
        return local.filter { it.key in r || it.key !in b } + remote.filter { it.key !in b && it.key !in l }
    }

    private fun playlists(base: List<LocalPlaylist>?, local: List<LocalPlaylist>, remote: List<LocalPlaylist>): List<LocalPlaylist> {
        val b = base?.associateBy { it.id }
        val l = local.associateBy { it.id }
        val r = remote.associateBy { it.id }
        val out = ArrayList<LocalPlaylist>()
        for (rp in remote) {
            val bp = b?.get(rp.id)
            val lp = l[rp.id]
            when {
                lp == null -> if (b == null || bp == null) out += rp
                lp == bp -> out += rp
                rp == bp -> out += lp
                else -> out += lp.copy(tracks = tracks(bp?.tracks, lp.tracks, rp.tracks), version = maxOf(lp.version, rp.version))
            }
        }
        for (lp in local) {
            if (lp.id in r) continue
            val bp = b?.get(lp.id)
            if (bp == null || bp != lp) out += lp
        }
        return out
    }

    fun library(base: LibraryPart?, local: LibraryPart, remote: LibraryPart) = LibraryPart(
        liked = list(base?.liked, local.liked, remote.liked) { it.key },
        saved = list(base?.saved, local.saved, remote.saved) { it.key },
        playlists = playlists(base?.playlists, local.playlists, remote.playlists),
        folders = map(base?.folders, local.folders, remote.folders),
        notInterested = list(base?.notInterested, local.notInterested, remote.notInterested) { it.key },
        dislikedArtists = map(base?.dislikedArtists, local.dislikedArtists, remote.dislikedArtists),
    )

    fun history(base: HistoryPart?, local: HistoryPart, remote: HistoryPart): HistoryPart {
        val cleared = base != null && base.plays.isNotEmpty() && local.plays.isEmpty() && local.history.isEmpty()
        if (cleared) {
            // cleared here: only what was played elsewhere after the last sync survives
            val since = base!!.plays.maxOfOrNull { it.t } ?: 0
            val plays = remote.plays.filter { it.t > since }
            return HistoryPart(remote.history.filter { it.playedAt > since }, plays, emptyMap(), local.recapArchive)
        }
        val gone = base?.plays?.let { b -> b.mapTo(HashSet()) { it.k to it.t } - local.plays.mapTo(HashSet()) { it.k to it.t } }.orEmpty()
        val plays = (local.plays + remote.plays.filter { (it.k to it.t) !in gone })
            .distinctBy { it.k to it.t }.sortedByDescending { it.t }.take(20_000)
        val history = (local.history + remote.history).sortedByDescending { it.playedAt }.distinctBy { it.track.key }.take(2000)
        val counts = (local.playCounts.keys + remote.playCounts.keys).associateWith { k ->
            val l = local.playCounts[k] ?: 0
            val r = remote.playCounts[k] ?: 0
            val b = base?.playCounts?.get(k) ?: 0
            if (base == null) maxOf(l, r) else maxOf(l, r, l + r - b)
        }
        return HistoryPart(history, plays, counts, remote.recapArchive + local.recapArchive)
    }
}
