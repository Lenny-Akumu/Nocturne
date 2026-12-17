package app.nocturne.player

import app.nocturne.data.Lru
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.model.isOnline
import app.nocturne.source.MusicProvider
import app.nocturne.source.PreviewCatalog
import app.nocturne.source.YouTubeMusicProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Radio from several services: mostly the seed's own, the rest spread in between, each song once. */
object RadioMix {
    const val SEED_SHARE = 0.7f

    // the same song on two services: title without "feat." bits plus the main artist
    fun songKey(t: Track): String {
        val title = t.title.lowercase()
            .replace(Regex("[(\\[](feat|ft|with)\\.?\\s[^)\\]]*[)\\]]"), "")
            .replace(Regex("\\s(feat|ft)\\.?\\s.*"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val artist = t.artists.firstOrNull()?.name.orEmpty().lowercase()
            .replace(Regex("\\s*-\\s*topic$|vevo$"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        return "$title|$artist"
    }

    /** How many picks from other services go with [own] from the seed's: 30 to 70. */
    fun othersFor(own: Int, share: Float = SEED_SHARE): Int = kotlin.math.round(own * (1 - share) / share).toInt()

    /**
     * Interleaves [buckets]: about [share] of the picks from [seed]'s list, the rest taken in turn from the others.
     * The others never go past [othersFor] the seed's picks, unless [fill] (nothing of the seed's to mix with).
     * A song already in [exclude] (song keys) or picked from another service is skipped. Order within a list is kept.
     */
    fun mix(seed: Source, buckets: Map<Source, List<Track>>, share: Float = SEED_SHARE, exclude: Set<String> = emptySet(), limit: Int = 40, fill: Boolean = false): List<Track> {
        val seen = exclude.toMutableSet()
        val own = ArrayDeque(buckets[seed].orEmpty())
        val others = buckets.filterKeys { it != seed }.values.map { ArrayDeque(it) }.filter { it.isNotEmpty() }
        val ownUsable = own.map { songKey(it) }.distinct().count { it !in exclude }
        val cap = if (fill) Int.MAX_VALUE else othersFor(ownUsable, share)
        var turn = 0
        fun nextFrom(q: ArrayDeque<Track>): Track? {
            while (q.isNotEmpty()) { val t = q.removeFirst(); if (seen.add(songKey(t))) return t }
            return null
        }
        var fromOthers = 0
        fun nextOther(): Track? {
            if (fromOthers >= cap) return null
            repeat(others.size) {
                val q = others[turn % others.size]
                turn++
                nextFrom(q)?.let { fromOthers++; return it }
            }
            return null
        }
        val out = mutableListOf<Track>()
        var fromSeed = 0
        while (out.size < limit) {
            // keep the seed's share on target after every pick: S O S S S O S …
            val wantSeed = fromSeed < ((out.size + 1) * share + 0.5f).toInt()
            var mine = wantSeed
            val pick = (if (wantSeed) nextFrom(own) else nextOther())
                ?: (if (wantSeed) nextOther().also { mine = false } else nextFrom(own).also { mine = true })
                ?: break
            if (mine) fromSeed++
            out += pick
        }
        return out
    }

    /**
     * Slots picks from [extra] into [upcoming] (the part still to play) without moving anything already there:
     * each goes in right after a song from [seed], so that part keeps about [share] from the seed's service.
     * Songs in [exclude] or [upcoming] are skipped. Returns the new upcoming list and what went in.
     */
    fun spread(seed: Source, upcoming: List<Track>, extra: Map<Source, List<Track>>, share: Float = SEED_SHARE, exclude: Set<String> = emptySet()): Pair<List<Track>, List<Track>> {
        val own = upcoming.count { it.source == seed }
        var room = othersFor(own, share) - (upcoming.size - own)
        if (room <= 0) return upcoming to emptyList()
        val seen = exclude.toMutableSet().apply { upcoming.forEach { add(songKey(it)) } }
        val queues = extra.filterKeys { it != seed }.values.map { ArrayDeque(it) }.filter { it.isNotEmpty() }
        val picks = ArrayDeque<Track>()
        var turn = 0
        while (room > 0 && queues.any { it.isNotEmpty() }) {
            val q = queues[turn++ % queues.size]
            while (q.isNotEmpty()) { val t = q.removeFirst(); if (seen.add(songKey(t))) { picks += t; room--; break } }
        }
        if (picks.isEmpty()) return upcoming to emptyList()
        val placed = picks.toList()
        val out = mutableListOf<Track>()
        var mine = 0
        var others = 0
        for (t in upcoming) {
            out += t
            if (t.source == seed) mine++ else others++
            while (picks.isNotEmpty() && others < othersFor(mine, share)) { out += picks.removeFirst(); others++ }
        }
        out += picks
        return out to placed
    }
}

/** Finds the same song on another service (title, artists, length), cached; a wrong match is worse than none. */
class TrackMatcher(private val provider: (Source) -> MusicProvider?) {
    private val cache = Lru<String, Track?>(1000)
    private val lock = Mutex()
    private val gate = Semaphore(4)

    suspend fun find(target: Source, track: Track): Track? {
        if (track.source == target) return track
        val key = "${target.name}|${track.key}"
        lock.withLock { if (key in cache) return cache[key] }
        val p = provider(target) ?: return null
        val names = track.artists.map { it.name }.filter { it.isNotBlank() }
        val found = gate.withPermit {
            // a cancelled lookup isn't a miss: let the cancel through (a provider's own timeout is just a failure)
            try { Result.success(run {
                if (p is YouTubeMusicProvider) p.bestMatch(track.title, names.firstOrNull().orEmpty(), track.durationMs, names)
                else {
                    val hits = p.search("${track.title} ${names.take(2).joinToString(" ")}".trim(), SearchFilter.SONGS)
                        .filterIsInstance<MediaEntry.Song>().map { it.track }.filter { it.source == target }.take(10)
                    hits.withIndex()
                        .filter { (_, c) -> YouTubeMusicProvider.sure(track.title, names, track.durationMs, c) }
                        .maxByOrNull { (i, c) -> YouTubeMusicProvider.matchScore(track.title, names, track.durationMs, c) - i * 0.05 }?.value
                }
            }) } catch (e: kotlinx.coroutines.CancellationException) { currentCoroutineContext().ensureActive(); Result.failure(e) } catch (e: Exception) { Result.failure(e) }
        }
        // a failed lookup (network) isn't remembered, a clean miss is
        if (found.isSuccess) lock.withLock { cache[key] = found.getOrNull() }
        return found.getOrNull()
    }

    /** Matches in parallel (at most 4 lookups at once); null where nothing sure turned up. */
    suspend fun findAll(target: Source, tracks: List<Track>): List<Track?> = coroutineScope {
        tracks.map { async { find(target, it) } }.awaitAll()
    }
}

/**
 * A batch of radio picks as they come in: the seed service's own, the other services',
 * or, when the seed's service had nothing at all, a last resort so the radio isn't empty.
 */
class RadioPart(val own: List<Track> = emptyList(), val others: Map<Source, List<Track>> = emptyMap(), val fallback: List<Track> = emptyList())

/** Gathers radio candidates per service for [RadioMix], handing them over in parts so the first ones play early. */
class RadioGather(
    private val providers: Map<Source, MusicProvider>,
    private val enabled: () -> Set<Source>,
    private val matcher: TrackMatcher,
    private val off: () -> Set<Source> = { emptySet() },
    private val ownMs: Long = OWN_MS,
    private val otherMs: Long = OTHER_MS,
    private val mapMs: Long = MAP_MS,
) {
    // Apple Music / Deezer only stream 30 s previews, and their radio is YouTube's anyway
    private fun previewOnly(s: Source) = providers[s] is PreviewCatalog

    /**
     * The seed service's own picks go out first (borrowed ones mapped back a few at a time),
     * then each other enabled service's. Every part holds only new tracks, filed by their real source.
     */
    suspend fun gather(seed: Track, emit: suspend (RadioPart) -> Unit): Unit = coroutineScope {
        val src = seed.source
        val on = enabled()
        // a switched-off service still seeds the radio, its own picks just stay out
        val muted = off()
        val ownOk = src !in muted
        val radio = fetch(src, seed, ownMs)
        val mine = if (ownOk) radio.filter { it.source == src }.distinctBy { it.key } else emptyList()
        if (mine.isNotEmpty()) emit(RadioPart(own = mine))
        if (!src.isOnline) return@coroutineScope
        var ownCount = mine.size
        fun usable(s: Source) = s.isOnline && s != src && s in on && providers[s] != null && !previewOnly(s)
        val borrowed = radio.filter { it.source != src }.distinctBy { it.key }
        val bySource = borrowed.groupBy { it.source }

        // a service the seed's radio already came from needs no search + radio of its own
        val fetched = providers.keys.filter { usable(it) && (bySource[it]?.size ?: 0) < BORROWED_ENOUGH }.map { s ->
            async { withTimeoutOrNull(otherMs) { matcher.find(s, seed)?.takeIf { it.source == s }?.let { fetch(s, it, otherMs) } }.orEmpty() }
        }

        // few of its own (Spotify borrows YouTube's radio): look some up on the seed's service
        val mapped = mutableSetOf<String>()
        if (ownOk && mine.size < MAP_LOOKUPS && borrowed.isNotEmpty()) {
            val want = borrowed.take(MAP_LOOKUPS)
            val looks = want.map { b -> async { quiet { matcher.find(src, b)?.takeIf { it.source == src } } } }
            val batch = mutableListOf<Track>()
            suspend fun flush() {
                if (batch.isEmpty()) return
                val part = batch.toList()
                batch.clear()
                ownCount += part.size
                emit(RadioPart(own = part))
            }
            fun take(i: Int, t: Track?) { if (t != null) { batch += t; mapped += want[i].key } }
            var done = 0
            withTimeoutOrNull(mapMs) {
                for (i in want.indices) {
                    take(i, looks[i].await())
                    done = i + 1
                    // the first one goes out at once, then a few at a time
                    if (batch.size >= (if (ownCount == 0) 1 else BATCH)) flush()
                }
            }
            // out of time: keep the ones that did finish
            for (i in done until want.size) {
                val l = looks[i]
                if (l.isCompleted) take(i, runCatching { l.getCompleted() }.getOrNull()) else l.cancel()
            }
            flush()
        }

        val sent = linkedMapOf<Source, MutableList<Track>>()
        suspend fun offer(tracks: List<Track>) {
            val own = if (ownOk) tracks.filter { it.source == src } else emptyList()
            val others = tracks.filter { usable(it.source) }.groupBy { it.source }
            if (own.isEmpty() && others.isEmpty()) return
            ownCount += own.size
            others.forEach { (s, l) -> sent.getOrPut(s) { mutableListOf() } += l }
            emit(RadioPart(own = own, others = others))
        }
        offer(borrowed.filter { it.key !in mapped })
        fetched.forEach { offer(it.await()) }

        // nothing of the seed's service at all: the others alone, else what its radio borrowed
        if (ownCount == 0) {
            val last = if (sent.values.any { it.isNotEmpty() }) RadioMix.mix(src, sent, fill = true)
            else borrowed.filter { it.key !in mapped && it.source.isOnline && it.source !in muted && providers[it.source] != null && !previewOnly(it.source) }
            if (last.isNotEmpty()) emit(RadioPart(fallback = last))
        }
    }

    /** Everything in one go (tests, and anything that doesn't need it early). */
    suspend fun gatherAll(seed: Track): List<RadioPart> {
        val parts = mutableListOf<RadioPart>()
        gather(seed) { parts += it }
        return parts
    }

    private suspend fun fetch(source: Source, track: Track, ms: Long): List<Track> =
        withTimeoutOrNull(ms) { quiet { providers[source]?.related(track) } }.orEmpty()

    // a failure is just nothing; a real cancel goes through
    private suspend fun <T> quiet(block: suspend () -> T?): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    } catch (e: Exception) {
        null
    }

    companion object {
        const val OWN_MS = 10_000L
        // one budget per other service, search and radio together
        const val OTHER_MS = 8_000L
        const val MAP_MS = 8_000L
        const val MAP_LOOKUPS = 15
        const val BATCH = 4
        const val BORROWED_ENOUGH = 5
    }
}
