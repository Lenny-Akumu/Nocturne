package app.nocturne.party

import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Blend: a shared playlist (see [CoPlaylists]) where every member weaves in their own most played songs.
 * Whenever the list someone sent lacks a good part of ours, ours go back in and the merged list goes out again.
 */
class Blend(private val graph: AppGraph, private val scope: CoroutineScope) {
    private val lastMerge = mutableMapOf<String, Long>()

    fun start() {
        scope.launch {
            graph.library.state.map { s -> s.playlists.filter { it.blend && it.shareCode != null }.map { it.id to it.tracks.map(Track::key) } }
                .distinctUntilChanged().collect { list -> list.forEach { (id, _) -> merge(id) } }
        }
    }

    /** Our most played songs; also the songs in Music DNA. */
    fun picks(): List<Track> {
        val top = graph.library.mostPlayed(25)
        return if (top.size >= 10) top else (top + graph.library.state.value.history.map { it.track }).distinctBy { it.key }.take(25)
    }

    private fun merge(id: String, force: Boolean = false) {
        val p = graph.library.playlist(id) ?: return
        if (p.version == 0L && p.tracks.isEmpty() && !force) {
            // just joined: wait a little for the friend's list, then start it ourselves
            if (lastMerge[id] == null) { lastMerge[id] = 0; scope.launch { kotlinx.coroutines.delay(8000); merge(id, true) } }
            return
        }
        val now = nowMillis()
        if (!force && now - (lastMerge[id] ?: 0) < 30_000) return
        val mine = picks()
        val have = p.tracks.map { it.key }.toSet()
        val missing = mine.filter { it.key !in have }
        if (missing.isEmpty() || (!force && p.tracks.isNotEmpty() && missing.size < 6)) return
        lastMerge[id] = now
        val out = ArrayList<Track>()
        val a = p.tracks.iterator()
        val b = missing.iterator()
        while (a.hasNext() || b.hasNext()) { if (a.hasNext()) out += a.next(); if (b.hasNext()) out += b.next() }
        graph.library.reorderPlaylist(id, out.distinctBy { it.key }.take(MAX))
    }

    /** New Blend; returns the code for the friend. */
    fun create(): String? {
        val p = graph.library.createPlaylist(t("Blend"), picks())
        graph.library.markBlend(p.id)
        return graph.coPlaylists.share(p.id)
    }

    fun join(code: String) {
        val p = graph.coPlaylists.join(code)
        graph.library.markBlend(p.id)
        merge(p.id)
    }

    private companion object { const val MAX = 100 }
}
