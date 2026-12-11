package app.nocturne.player

import app.nocturne.data.Lru
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.model.isOnline
import app.nocturne.source.MusicProvider
import app.nocturne.source.YouTubeMusicProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

    /**
     * Interleaves [buckets]: about [share] of the picks from [seed]'s list, the rest taken in turn from the others.
     * A song already in [exclude] (song keys) or picked from another service is skipped. Order within a list is kept.
     */
    fun mix(seed: Source, buckets: Map<Source, List<Track>>, share: Float = SEED_SHARE, exclude: Set<String> = emptySet(), limit: Int = 40): List<Track> {
        val seen = exclude.toMutableSet()
        val own = ArrayDeque(buckets[seed].orEmpty())
        val others = buckets.filterKeys { it != seed }.values.map { ArrayDeque(it) }.filter { it.isNotEmpty() }
        var turn = 0
        fun nextFrom(q: ArrayDeque<Track>): Track? {
            while (q.isNotEmpty()) { val t = q.removeFirst(); if (seen.add(songKey(t))) return t }
            return null
        }
        fun nextOther(): Track? {
            repeat(others.size) {
                val q = others[turn % others.size]
                turn++
                nextFrom(q)?.let { return it }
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
            runCatching {
                if (p is YouTubeMusicProvider) p.bestMatch(track.title, names.firstOrNull().orEmpty(), track.durationMs, names)
                else {
                    val hits = p.search("${track.title} ${names.take(2).joinToString(" ")}".trim(), SearchFilter.SONGS)
                        .filterIsInstance<MediaEntry.Song>().map { it.track }.filter { it.source == target }.take(10)
                    hits.withIndex()
                        .filter { (_, c) -> YouTubeMusicProvider.sure(track.title, names, track.durationMs, c) }
                        .maxByOrNull { (i, c) -> YouTubeMusicProvider.matchScore(track.title, names, track.durationMs, c) - i * 0.05 }?.value
                }
            }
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

/** Gathers radio candidates per service for [RadioMix]. */
class RadioGather(
    private val providers: Map<Source, MusicProvider>,
    private val enabled: () -> Set<Source>,
    private val matcher: TrackMatcher,
) {
    suspend fun gather(seed: Track): Map<Source, List<Track>> = coroutineScope {
        val own = async { fetch(seed.source, seed) }
        if (!seed.source.isOnline) return@coroutineScope mapOf(seed.source to own.await())
        val others = providers.keys.filter { it.isOnline && it != seed.source && it in enabled() }.map { s ->
            s to async { withTimeoutOrNull(OTHER_MS) { matcher.find(s, seed) }?.let { fetch(s, it) }.orEmpty() }
        }
        val buckets = linkedMapOf<Source, MutableList<Track>>(seed.source to mutableListOf())
        own.await().forEach { t -> buckets.getOrPut(t.source) { mutableListOf() } += t }
        others.forEach { (s, d) -> buckets.getOrPut(s) { mutableListOf() } += d.await() }
        // the seed's service had few of its own (Spotify borrows YouTube's radio): look a few up there
        val mine = buckets.getValue(seed.source)
        if (mine.size < MAP_LOOKUPS) {
            val borrowed = buckets.filterKeys { it != seed.source }.values.flatten().distinctBy { RadioMix.songKey(it) }.take(MAP_LOOKUPS)
            val mapped = withTimeoutOrNull(MAP_MS) { matcher.findAll(seed.source, borrowed) } ?: List(borrowed.size) { null }
            val done = mutableSetOf<String>()
            borrowed.zip(mapped).forEach { (from, to) ->
                if (to != null && to.source == seed.source) { mine += to; done += from.key }
            }
            buckets.values.forEach { l -> l.removeAll { it.key in done } }
        }
        buckets.mapValues { it.value.distinctBy { t -> t.key } }
    }

    private suspend fun fetch(source: Source, track: Track): List<Track> =
        withTimeoutOrNull(OTHER_MS) { runCatching { providers[source]?.related(track).orEmpty() }.getOrDefault(emptyList()) }.orEmpty()

    companion object {
        const val OTHER_MS = 10_000L
        const val MAP_MS = 8_000L
        const val MAP_LOOKUPS = 15
    }
}
