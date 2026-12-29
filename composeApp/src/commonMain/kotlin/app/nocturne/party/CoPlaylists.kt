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

/** One shared playlist as it travels. [w]: the newest edit by each device that's in it (older apps don't send it). */
@Serializable
internal data class CoSnapshot(val v: Long, val n: String, val t: List<Track>, val c: String? = null, val w: Map<String, Long>? = null) {
    // two histories can end up with the same number
    fun sameEdits(o: CoSnapshot?) = o != null && o.v == v && o.w == w
}

@Serializable
internal data class CoPast(val w: Map<String, Long>, val k: List<String>)

/** What we know about one code: the version here, whose edits it has, and a few earlier lists to compare with. */
@Serializable
internal data class CoMark(val v: Long = 0, val fp: String = "", val w: Map<String, Long> = emptyMap(), val past: List<CoPast> = emptyList()) {
    fun keep(p: CoPast) = copy(past = (past.filter { it.w != p.w } + p).takeLast(24))
}

@Serializable
internal data class CoMarks(val id: String, val marks: Map<String, CoMark> = emptyMap())

/** Tells our edits from everyone else's, and joins edits made without seeing each other. */
internal class CoLog(var state: CoMarks, private val now: () -> Long = ::nowMillis, private val newId: () -> String = ::coId) {
    private val fresh = mutableSetOf<String>()

    private fun fingerprint(name: String, tracks: List<Track>, cover: String?) = name + "|" + tracks.joinToString(",") { it.key } + "|" + cover
    private fun keys(t: List<Track>) = t.take(MAX).map { it.key }
    private fun put(code: String, m: CoMark) { state = state.copy(marks = state.marks + (code to m)) }
    private infix fun Map<String, Long>.has(o: Map<String, Long>) = o.all { (d, v) -> (this[d] ?: 0) >= v }

    /** The next look at this code sends it out. */
    fun start(code: String) { fresh += code }

    fun prune(codes: Set<String>) {
        if (state.marks.keys.any { it !in codes }) state = state.copy(marks = state.marks.filterKeys { it in codes })
    }

    /** The same list can be here twice (joined on two devices, then one account): the newest copy counts, or the one just changed. */
    fun pick(copies: List<LocalPlaylist>): LocalPlaylist? {
        val newest = copies.maxOfOrNull { it.version } ?: return null
        val top = copies.filter { it.version == newest }
        // nothing noted yet: can't tell which one changed, so the fuller one
        val fp = state.marks[top.first().shareCode]?.fp ?: return top.maxBy { it.tracks.size }
        return top.firstOrNull { fingerprint(it.name, it.tracks, it.cover) != fp } ?: top.first()
    }

    /** The copy that's really from here: still at the noted version, the one just changed first. */
    fun ours(copies: List<LocalPlaylist>): LocalPlaylist? {
        val m = state.marks[copies.first().shareCode] ?: return null
        val same = copies.filter { it.version == m.v }
        return same.firstOrNull { fingerprint(it.name, it.tracks, it.cover) != m.fp } ?: same.firstOrNull()
    }

    /** Another copy had a higher version: ours has to reach it, or the copies never become the same. */
    fun raise(code: String, v: Long) { state.marks[code]?.let { if (v > it.v) put(code, it.copy(v = v)) } }

    /** An earlier state of the list, nothing in it is news. */
    fun known(p: LocalPlaylist) = keys(p.tracks).let { k -> state.marks[p.shareCode]?.past.orEmpty().any { it.k == k } }

    /** Another copy as something that came from outside: joined with ours, never sent as our edit. */
    fun fromCopy(p: LocalPlaylist) = CoSnapshot(p.version, p.name, p.tracks, p.cover, mapOf("copy " + p.id to p.version))

    /** Our version of [p] if it was changed here since the last look. */
    fun edit(p: LocalPlaylist): CoSnapshot? {
        val code = p.shareCode ?: return null
        val fp = fingerprint(p.name, p.tracks, p.cover)
        // older than what was noted here (a crash before saving, an old copy from the account): start over from it, the relays have the rest
        val had = state.marks[code]
        val m = had?.takeUnless { it.fp != fp && p.version != it.v }
        if (had != null && m == null) state = state.copy(marks = state.marks - code)
        // newer than what was noted: the account put it here, goes out without claiming to have everyone's edits
        if (m == null && code !in fresh && (had == null || p.version < had.v)) {
            // just joined: wait for the real list
            if (p.version == 0L && p.tracks.isEmpty()) return null
            // from the account or an older version: not an edit
            if (p.version != 0L) {
                val w = if (had == null) START else emptyMap()
                put(code, CoMark(p.version, fp, w).keep(CoPast(w, keys(p.tracks))))
                return null
            }
        }
        if (m != null && m.fp == fp) return null
        // joined and changed before the list came: it doesn't have what's in there, so it gets joined with it
        val from = m?.w ?: if (code in fresh) START else emptyMap()
        fresh -= code
        val v = maxOf(now(), p.version + 1, (m?.v ?: 0) + 1)
        val w = from + (state.id to v)
        put(code, (m ?: CoMark()).copy(v = v, fp = fp, w = w).keep(CoPast(w, keys(p.tracks))))
        return current(p)
    }

    /** What's here now, to send again to a relay that lost it. */
    fun current(p: LocalPlaylist): CoSnapshot? = state.marks[p.shareCode]?.let { m ->
        CoSnapshot(m.v, p.name, p.tracks.take(MAX), p.cover?.takeIf { app.nocturne.ui.components.isGeneratedCover(it) }, m.w)
    }

    /** What [local] should become after [s] arrived, and whether the result has to go out. Null: nothing new. */
    fun receive(local: LocalPlaylist, s: CoSnapshot): Pair<CoSnapshot, Boolean>? {
        val code = local.shareCode ?: return null
        var m = state.marks[code] ?: CoMark(v = local.version)
        if (s.w == null) {
            if (s.v <= m.v) return null
            return take(code, m, s, m.w + (OLD to s.v))
        }
        // a phone restored from a copy has the same id as the old one: go by a new one
        val mine = m.w[state.id]
        if (mine != null && (s.w[state.id] ?: 0) > mine) {
            val id = newId()
            m = m.copy(w = m.w - state.id + (id to mine), past = emptyList())
            state = state.copy(id = id)
            put(code, m)
        }
        if (s.w == m.w) {
            // the same edits joined twice: everyone settles on the same one
            val same = keys(s.t) == keys(local.tracks) && s.n == local.name
            if (same) return null
            if (s.v < m.v || s.v == m.v && order(s.n, s.t) < order(local.name, local.tracks)) return current(local)?.copy(t = local.tracks, c = local.cover)?.let { it to true }
            return take(code, m, s, s.w)
        }
        if (m.w has s.w) return null
        if (s.w has m.w) return take(code, m, s, s.w)
        val base = m.past.lastOrNull { s.w has it.w }?.k ?: emptyList()
        // the same order on every device, whoever does the joining
        val oursNewer = m.v > s.v || m.v == s.v && order(local.name, local.tracks) > order(s.n, s.t)
        val t = CloudMerge.sharedTracks(base, if (oursNewer) s.t else local.tracks, if (oursNewer) local.tracks else s.t)
        val w = (m.w.keys + s.w.keys).associateWith { maxOf(m.w[it] ?: 0, s.w[it] ?: 0) }
        val both = CoSnapshot(maxOf(m.v, s.v) + 1 + spread(w), if (oursNewer) local.name else s.n, t, if (oursNewer) local.cover else s.c, w)
        put(code, m.keep(CoPast(s.w, keys(s.t))).keep(CoPast(w, keys(t))).copy(v = both.v, fp = fingerprint(both.n, t, both.c), w = w))
        return both to true
    }

    // older apps ignore a version they already have, so different joins shouldn't end up with the same one
    private fun spread(w: Map<String, Long>) = w.entries.sumOf { (d, v) -> (d.hashCode() * 31L + v) and 0xffff } and 0xff

    private fun order(name: String, t: List<Track>) = fingerprint(name, t.take(MAX), null)

    private fun take(code: String, m: CoMark, s: CoSnapshot, w: Map<String, Long>): Pair<CoSnapshot, Boolean> {
        val v = maxOf(s.v, m.v)
        put(code, m.copy(v = v, fp = fingerprint(s.n, s.t, s.c), w = w).keep(CoPast(w, keys(s.t))))
        return s.copy(v = v, w = w) to false
    }

    companion object {
        const val MAX = 500
        private const val OLD = "old"
        private val START = mapOf(OLD to 1L)
    }
}

private fun coId() = app.nocturne.secureRandomBytes(6).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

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
            ?: CoMarks(coId()),
    )
    private val saver = Persist(FILE, 800) { json.encodeToString(CoMarks.serializer(), log.state) }

    private fun topic(code: String) = "nocturne/playlist/${code.lowercase()}"
    private fun groups() = graph.library.state.value.playlists.filter { it.shareCode != null }.groupBy { it.shareCode }.values
    private fun shared() = groups().mapNotNull(log::pick)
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
                                val there = mutableMapOf<String, CoSnapshot>()
                                party.wsHttp.mqtt(r.url, onMessage = { t, b, _ -> receive(t, b)?.let { there[t] = it } }) {
                                    codes.forEach { subscribe(topic(it)) }
                                    fails = 0
                                    // hear what others did first, then send what this relay doesn't have
                                    delay(1500)
                                    outgoing.onSubscription { shared().forEach { p -> lock.locked { log.current(p) }?.takeUnless { it.sameEdits(there[topic(p.shareCode!!)]) }?.let { publish(topic(p.shareCode!!), bytes(it), retain = true) } } }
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
            graph.library.state.map { s -> s.playlists.filter { it.shareCode != null } }.distinctUntilChanged().collect {
                lock.locked { groups().forEach(::look) }
            }
        }
    }

    /** Sends what changed here, then makes every copy of the list the same. */
    private fun look(copies: List<LocalPlaylist>) {
        val p = log.ours(copies) ?: log.pick(copies) ?: return
        sendEdit(p)
        for (c in copies) {
            if (c.id == p.id || c.tracks.isEmpty() || log.known(c)) continue
            val (r, send) = log.receive(graph.library.playlist(p.id) ?: return, log.fromCopy(c)) ?: continue
            saver.schedule()
            graph.library.applySharedPlaylist(p.shareCode!!, r.n, r.t, r.v, r.c)
            if (send) outgoing.tryEmit(p.shareCode to r.copy(t = r.t.take(CoLog.MAX)))
        }
        val q = graph.library.playlist(p.id) ?: return
        if (graph.library.state.value.playlists.any { it.shareCode == q.shareCode && (it.version != q.version || it.tracks != q.tracks || it.name != q.name || it.cover != q.cover) }) {
            val v = graph.library.state.value.playlists.filter { it.shareCode == q.shareCode }.maxOf { it.version }
            log.raise(q.shareCode!!, v)
            saver.schedule()
            graph.library.applySharedPlaylist(q.shareCode, q.name, q.tracks, v, q.cover)
        }
    }

    private fun sendEdit(p: LocalPlaylist) {
        val code = p.shareCode ?: return
        val snap = log.edit(p)
        saver.schedule()
        snap ?: return
        graph.library.applySharedPlaylist(code, p.name, p.tracks, snap.v, p.cover)
        outgoing.tryEmit(code to snap)
    }

    /** What came, if it could be read. */
    private fun receive(topicName: String, payload: ByteArray): CoSnapshot? {
        if (payload.isEmpty()) return null
        val snap = runCatching { json.decodeFromString(CoSnapshot.serializer(), payload.decodeToString()) }.getOrNull() ?: return null
        lock.locked {
            val find = { shared().firstOrNull { topic(it.shareCode!!) == topicName } }
            groups().firstOrNull { topic(it.first().shareCode!!) == topicName }?.let(::look) ?: return@locked
            val local = find() ?: return@locked
            val (result, send) = log.receive(local, snap) ?: return@locked
            saver.schedule()
            graph.library.applySharedPlaylist(local.shareCode!!, result.n, result.t, result.v, result.c)
            if (send) outgoing.tryEmit(local.shareCode to result.copy(t = result.t.take(CoLog.MAX)))
        }
        return snap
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
