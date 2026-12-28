package app.nocturne.party

import app.nocturne.AppGraph
import app.nocturne.FileStore
import app.nocturne.data.CloudMerge
import app.nocturne.data.LocalPlaylist
import app.nocturne.data.Persist
import app.nocturne.data.SyncLock
import app.nocturne.model.Track
import app.nocturne.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.random.Random

/** One shared playlist as it travels. [b]: the newest version of someone else's it already includes, [d]: who sent it (both missing from older apps). */
@Serializable
internal data class CoSnapshot(val v: Long, val n: String, val t: List<Track>, val c: String? = null, val b: Long? = null, val d: String? = null)

@Serializable
internal data class CoPast(val v: Long, val k: List<String>)

/** What we know about one code. [own]: the current version was made here on top of [b], [seen]: the newest one others have too. */
@Serializable
internal data class CoMark(val v: Long = 0, val fp: String = "", val own: Boolean = false, val seen: Long = 0, val b: Long = 0, val past: List<CoPast> = emptyList()) {
    fun keep(p: CoPast) = copy(past = (past.filter { it.v != p.v } + p).takeLast(24))
}

@Serializable
internal data class CoMarks(val id: String, val marks: Map<String, CoMark> = emptyMap())

/** Tells our edits from everyone else's, and joins two edits made at the same time. */
internal class CoLog(var state: CoMarks, private val now: () -> Long = ::nowMillis) {
    private val fresh = mutableSetOf<String>()

    private fun fingerprint(name: String, tracks: List<Track>, cover: String?) = name + "|" + tracks.joinToString(",") { it.key } + "|" + cover
    private fun keys(t: List<Track>) = t.take(MAX).map { it.key }
    private fun put(code: String, m: CoMark) { state = state.copy(marks = state.marks + (code to m)) }

    /** The next look at this code sends it out. */
    fun start(code: String) { fresh += code }

    fun prune(codes: Set<String>) {
        if (state.marks.keys.any { it !in codes }) state = state.copy(marks = state.marks.filterKeys { it in codes })
    }

    /** Our version of [p] if it was changed here since the last look. */
    fun edit(p: LocalPlaylist): CoSnapshot? {
        val code = p.shareCode ?: return null
        val fp = fingerprint(p.name, p.tracks, p.cover)
        val m = state.marks[code]
        if (m == null && code !in fresh) {
            // just joined: wait for the real list
            if (p.version == 0L && p.tracks.isEmpty()) return null
            // from a backup, the account or an older version: not an edit
            if (p.version != 0L) { put(code, CoMark(p.version, fp, false, p.version).keep(CoPast(p.version, keys(p.tracks)))); return null }
        }
        if (m != null && m.fp == fp) return null
        fresh -= code
        val v = maxOf(now(), p.version + 1, (m?.v ?: 0) + 1)
        val next = (m ?: CoMark()).copy(v = v, fp = fp, own = true, b = m?.seen ?: 0).keep(CoPast(v, keys(p.tracks)))
        put(code, next)
        return snapshot(p, next)
    }

    fun snapshot(p: LocalPlaylist, m: CoMark) =
        CoSnapshot(m.v, p.name, p.tracks.take(MAX), p.cover?.takeIf { app.nocturne.ui.components.isGeneratedCover(it) }, m.b, state.id)

    /** Ours, to send again after a reconnect. */
    fun own(p: LocalPlaylist): CoSnapshot? = state.marks[p.shareCode]?.takeIf { it.own }?.let { snapshot(p, it) }

    /** What [local] should become after [s] arrived, and whether the result has to go out. Null: nothing new. */
    fun receive(local: LocalPlaylist, s: CoSnapshot): Pair<CoSnapshot, Boolean>? {
        val code = local.shareCode ?: return null
        if (s.d == state.id) return null
        val m = state.marks[code] ?: CoMark(v = local.version, seen = local.version)
        val tie = s.v == m.v
        if (tie && (!m.own || s.b == null)) return null
        if (tie && keys(s.t) == keys(local.tracks)) { put(code, m.copy(seen = s.v)); return null }
        if (!tie && s.v <= m.seen) return null
        val apart = m.own && s.b != null && s.b < m.v
        if (!apart) {
            if (s.v <= m.v) return null
            put(code, m.copy(v = s.v, fp = fingerprint(s.n, s.t, s.c), own = false, seen = s.v).keep(CoPast(s.v, keys(s.t))))
            return s to false
        }
        // edited here and there without seeing each other; both sides come to the same list
        // the last version one side made and the other saw
        val from = maxOf(m.b, s.b ?: 0)
        val base = if (tie) emptyList() else m.past.firstOrNull { it.v == from }?.k ?: emptyList()
        val oursNewer = m.v > s.v || tie && state.id > s.d.orEmpty()
        val older = if (oursNewer) s.t else local.tracks
        val newer = if (oursNewer) local.tracks else s.t
        val t = CloudMerge.sharedTracks(base, older, newer)
        val name = if (oursNewer) local.name else s.n
        val cover = if (oursNewer) local.cover else s.c
        val v = maxOf(m.v, s.v) + 1
        val next = m.copy(v = v, fp = fingerprint(name, t, cover), own = true, seen = v, b = s.v).keep(CoPast(s.v, keys(s.t))).keep(CoPast(v, keys(t)))
        put(code, next)
        return CoSnapshot(v, name, t, cover, s.v, state.id) to true
    }

    companion object { const val MAX = 500 }
}

/**
 * Playlists edited together: every copy with the same code listens on a retained relay topic and
 * republishes its whole list whenever someone changes it here.
 */
class CoPlaylists(private val graph: AppGraph, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true }
    private val outgoing = MutableSharedFlow<Pair<String, CoSnapshot>>(extraBufferCapacity = 32)
    private val lock = SyncLock()
    private val log = CoLog(
        FileStore.read(FILE)?.let { runCatching { json.decodeFromString(CoMarks.serializer(), it) }.getOrNull() }
            ?: CoMarks(app.nocturne.secureRandomBytes(8).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }),
    )
    private val saver = Persist(FILE, 800) { json.encodeToString(CoMarks.serializer(), log.state) }

    private fun topic(code: String) = "nocturne/playlist/${code.lowercase()}"
    private fun shared() = graph.library.state.value.playlists.filter { it.shareCode != null }
    private fun bytes(s: CoSnapshot) = json.encodeToString(CoSnapshot.serializer(), s).encodeToByteArray()

    fun start() {
        val party = graph.party
        // reconnect with the new set of topics whenever a playlist is shared, joined or deleted
        scope.launch {
            graph.library.state.map { s -> s.playlists.mapNotNull { it.shareCode }.toSet() }.distinctUntilChanged().collectLatest { codes ->
                lock.locked { log.prune(codes) }
                if (codes.isEmpty()) return@collectLatest
                party.brokers.forEach { r ->
                    launch {
                        var fails = 0
                        while (true) {
                            try {
                                party.wsHttp.mqtt(r.url, onMessage = { t, b, _ -> receive(t, b) }) {
                                    codes.forEach { subscribe(topic(it)) }
                                    fails = 0
                                    // hear what others did first, then resend ours so nothing made offline is lost
                                    delay(1500)
                                    outgoing.onSubscription { shared().forEach { p -> lock.locked { log.own(p) }?.let { emit(p.shareCode!! to it) } } }
                                        .collect { (code, snap) -> if (code in codes) publish(topic(code), bytes(snap), retain = true) }
                                }
                            } catch (e: Throwable) {
                                currentCoroutineContext().ensureActive()
                            }
                            delay((2000L shl fails++.coerceAtMost(5)).coerceAtMost(60_000) + Random.nextLong(1000))
                        }
                    }
                }
            }
        }
        // our own edits go out
        scope.launch {
            graph.library.state.map { s -> s.playlists.filter { it.shareCode != null } }.distinctUntilChanged().collect { list ->
                lock.locked { list.forEach { p -> graph.library.playlist(p.id)?.let(::sendEdit) } }
            }
        }
    }

    private fun sendEdit(p: LocalPlaylist) {
        val code = p.shareCode ?: return
        val snap = log.edit(p)
        saver.schedule()
        snap ?: return
        graph.library.setPlaylistShare(p.id, code, snap.v)
        outgoing.tryEmit(code to snap)
    }

    private fun receive(topicName: String, payload: ByteArray) {
        if (payload.isEmpty()) return
        val snap = runCatching { json.decodeFromString(CoSnapshot.serializer(), payload.decodeToString()) }.getOrNull() ?: return
        lock.locked {
            val find = { shared().firstOrNull { topic(it.shareCode!!) == topicName } }
            sendEdit(find() ?: return@locked)
            val local = find() ?: return@locked
            val (result, send) = log.receive(local, snap) ?: return@locked
            saver.schedule()
            graph.library.applySharedPlaylist(local.shareCode!!, result.n, result.t, result.v, result.c)
            if (send) outgoing.tryEmit(local.shareCode to result.copy(t = result.t.take(CoLog.MAX)))
        }
    }

    /** Starts co-editing [playlistId]; returns the code to give friends. */
    fun share(playlistId: String): String? {
        val p = graph.library.playlist(playlistId) ?: return null
        p.shareCode?.let { return it }
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val code = (1..8).map { alphabet.random() }.joinToString("")
        lock.locked { log.start(code) }
        graph.library.setPlaylistShare(playlistId, code, nowMillis())
        return code
    }

    fun join(code: String) = graph.library.joinSharedPlaylist(code.filter { it.isLetterOrDigit() }.uppercase())

    fun stopSharing(playlistId: String) = graph.library.setPlaylistShare(playlistId, null, 0)

    private companion object { const val FILE = "co_playlists.json" }
}
