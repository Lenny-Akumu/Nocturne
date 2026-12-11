package app.nocturne.player

import app.nocturne.model.Track
import kotlin.random.Random

/** Smarter shuffle: spreads each artist's songs out instead of a plain random order. */
object Shuffle {
    /** Main artist, used to keep the same artist apart. Songs without one never clash. */
    fun artistOf(t: Track): String = t.artists.firstOrNull()?.name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "#${t.key}"

    // singles and songs without an album share one group
    private fun albumOf(t: Track): String = t.albumId ?: t.album?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: ""

    /** [tracks] with the one at [firstIndex] kept first and the rest spread out after it. */
    fun startingWith(tracks: List<Track>, firstIndex: Int, random: Random = Random, recent: Set<String> = emptySet()): List<Track> {
        if (firstIndex !in tracks.indices) return spread(tracks, random, recent = recent)
        val first = tracks[firstIndex]
        val rest = tracks.filterIndexed { i, _ -> i != firstIndex }
        return listOf(first) + spread(rest, random, after = first, recent = recent)
    }

    /**
     * Every track once, in a random order where the same artist is never back to back when that's possible.
     * [after] is the song that plays just before; songs in [recent] (keys) go towards the end.
     */
    fun spread(tracks: List<Track>, random: Random = Random, after: Track? = null, recent: Set<String> = emptySet()): List<Track> {
        if (tracks.size < 2) return tracks.toList()
        val (old, fresh) = tracks.partition { it.key in recent }
        val order = dither(fresh, random) + dither(old, random)
        return untangle(order, after?.let(::artistOf))
    }

    // Spotify-style: each artist's songs evenly across 0..1 with a random offset and a little jitter,
    // and inside an artist the same for albums.
    private fun dither(tracks: List<Track>, random: Random): List<Track> =
        evenly(tracks.groupBy(::artistOf).values.map { evenly(it.groupBy(::albumOf).values.map { a -> a.shuffled(random) }, random) }, random)

    private fun evenly(groups: List<List<Track>>, random: Random): List<Track> {
        if (groups.size == 1) return groups[0]
        val placed = ArrayList<Pair<Double, Track>>(groups.sumOf { it.size })
        for (songs in groups) {
            val n = songs.size
            val offset = random.nextDouble() / n
            songs.forEachIndexed { i, t ->
                val jitter = (random.nextDouble() - 0.5) * 0.2 / n
                placed += (offset + i.toDouble() / n + jitter) to t
            }
        }
        return placed.sortedBy { it.first }.map { it.second }
    }

    // Walks the order and takes the earliest song that doesn't repeat the last artist.
    // An artist that would otherwise run out of room goes now. Left as is when no fix exists.
    private fun untangle(order: List<Track>, lastArtist: String?): List<Track> {
        val items = order.map { it to artistOf(it) }
        val counts = HashMap<String, Int>()
        for ((_, a) in items) counts[a] = (counts[a] ?: 0) + 1
        val total = order.size
        val top = counts.values.max()
        val lastCount = lastArtist?.let { counts[it] } ?: 0
        if (top > (total + 1) / 2 || lastCount > total / 2) return order
        // artists by how many songs they have left, so the biggest is found without scanning them all
        val byCount = Array(top + 1) { HashSet<String>() }
        for ((a, c) in counts) byCount[c] += a
        var maxC = top
        val left = ArrayDeque(items)
        val out = ArrayList<Track>(total)
        var last = lastArtist
        while (left.isNotEmpty()) {
            val remaining = left.size
            while (maxC > 0 && byCount[maxC].isEmpty()) maxC--
            val forced = if (maxC * 2 > remaining) byCount[maxC].firstOrNull { it != last } else null
            val i = if (forced != null) left.indexOfFirst { it.second == forced }
            else left.indexOfFirst { it.second != last }.takeIf { it >= 0 } ?: 0
            val (t, a) = left.removeAt(i)
            val c = counts.getValue(a)
            byCount[c] -= a
            counts[a] = c - 1
            if (c > 1) byCount[c - 1] += a
            out += t
            last = a
        }
        return out
    }

    /**
     * Recommendations for smart shuffle, best first: songs that several seeds agree on and songs by artists the user likes
     * lead, songs heard lately trail. Liked songs by artists already playing are mixed in too. Skips [have] and blocked ones.
     */
    fun rankPicks(
        found: List<List<Track>>,
        liked: List<Track>,
        queue: List<Track>,
        have: Set<String>,
        recent: Set<String>,
        blocked: (Track) -> Boolean,
        random: Random = Random,
        perArtist: Int = 2,
    ): List<Track> {
        val likedArtists = liked.flatMapTo(HashSet()) { t -> t.artists.map { it.name.trim().lowercase() } }
        val likedKeys = liked.mapTo(HashSet()) { it.key }
        val hits = HashMap<String, Int>()
        for (l in found) for (k in l.mapTo(HashSet()) { it.key }) hits[k] = (hits[k] ?: 0) + 1
        // round-robin across seeds so one seed doesn't take over
        val seen = have.toMutableSet()
        val related = mutableListOf<Track>()
        val max = found.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) for (l in found) l.getOrNull(i)?.let { t -> if (t.key !in seen && !blocked(t)) { seen += t.key; related += t } }
        fun score(t: Track): Int {
            var s = hits[t.key] ?: 0
            if (t.artists.any { it.name.trim().lowercase() in likedArtists }) s += 1
            if (t.key in likedKeys) s += 1
            if (t.key in recent) s -= 3
            return s
        }
        val ranked = related.sortedByDescending(::score)
        // liked songs by the artists in the queue or in the recommendations
        val near = (queue + ranked).mapTo(HashSet(), ::artistOf)
        val familiar = liked.filter { it.key !in seen && it.key !in recent && artistOf(it) in near && !blocked(it) }
            .distinctBy { it.key }.shuffled(random).take(ranked.size / 2 + 1)
        // every third pick is a familiar one
        val mixed = mutableListOf<Track>()
        var r = 0
        var f = 0
        while (r < ranked.size || f < familiar.size) {
            if ((mixed.size % 3 == 2 || r >= ranked.size) && f < familiar.size) mixed += familiar[f++] else mixed += ranked[r++]
        }
        val count = HashMap<String, Int>()
        return mixed.distinctBy { it.key }.filter { t ->
            val a = artistOf(t)
            val c = count[a] ?: 0
            count[a] = c + 1
            c < perArtist
        }
    }

    /**
     * Slips [picks] into [rest] after every [every] songs, choosing a pick whose artist differs from both neighbours
     * when one is left. [before] plays just before [rest]. Returns the queue and the picks used.
     */
    fun mixIn(rest: List<Track>, picks: List<Track>, before: Track?, every: Int = 3, limit: Int = 3 + rest.size / 3): Pair<List<Track>, List<Track>> {
        val pool = picks.toMutableList()
        val used = mutableListOf<Track>()
        val out = mutableListOf<Track>()
        fun take(next: Track?) {
            if (pool.isEmpty() || used.size >= limit) return
            val prev = (out.lastOrNull() ?: before)?.let(::artistOf)
            val nextArtist = next?.let(::artistOf)
            val i = pool.indexOfFirst { artistOf(it) != prev && artistOf(it) != nextArtist }.takeIf { it >= 0 }
                ?: pool.indexOfFirst { artistOf(it) != prev }.takeIf { it >= 0 } ?: 0
            val p = pool.removeAt(i)
            out += p
            used += p
        }
        rest.forEachIndexed { i, t ->
            out += t
            if (i % every == every - 1) take(rest.getOrNull(i + 1))
        }
        while (pool.isNotEmpty() && used.size < limit) take(null)
        return out to used
    }
}
