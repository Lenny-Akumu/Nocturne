package app.nocturne.data

import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Serializable
data class DnaArtist(val name: String, val share: Float)

/** A listening profile made on the device from plays and likes; friends see it. */
@Serializable
data class MusicDna(
    val v: Int = 1,
    val artists: List<DnaArtist> = emptyList(),
    val genres: List<String> = emptyList(),
    /** "1980s" -> share; empty when the songs don't say their year. */
    val decades: Map<String, Float> = emptyMap(),
    /** 0 calm .. 1 intense; null when no genre was found. */
    val energy: Float? = null,
    /** 0 mainstream .. 1 niche. */
    val niche: Float = 0.5f,
    /** Share of plays between 22:00 and 05:00. */
    val night: Float = 0f,
    /** Distinct artists per play, 0..1. */
    val variety: Float = 0f,
    val tracks: List<Track> = emptyList(),
    val plays: Int = 0,
)

data class TasteMatch(
    /** 0..100 */
    val percent: Int,
    val sharedArtists: List<String>,
    /** My songs they don't have, best first. */
    val forThem: List<Track>,
    /** Their songs I don't have, best first. */
    val forMe: List<Track>,
    val sharedGenres: List<String>,
)

object Dna {
    private val genreWords = listOf(
        "phonk", "drift phonk", "hardstyle", "hardtekk", "hoodtrap", "trap", "drill", "funk", "brazilian funk", "montagem",
        "hyperpop", "rage", "emo rap", "rap", "hip hop", "lofi", "lo-fi", "synthwave", "darkwave", "witch house", "nightcore",
        "dubstep", "drum and bass", "dnb", "techno", "house", "edm", "metalcore", "metal", "rock", "punk", "indie", "pop",
        "r&b", "jazz", "k-pop", "jpop", "anime", "breakcore", "jersey club", "reggaeton", "afrobeats", "country", "classical",
    )
    private val genrePatterns by lazy { genreWords.map { g -> g to Regex("\\b" + Regex.escape(g) + "\\b") } }

    private val energyOf = mapOf(
        "phonk" to .9f, "drift phonk" to .92f, "hardstyle" to 1f, "hardtekk" to 1f, "hoodtrap" to .8f, "trap" to .75f, "drill" to .75f,
        "funk" to .7f, "brazilian funk" to .85f, "montagem" to .85f, "hyperpop" to .85f, "rage" to .85f, "emo rap" to .5f, "rap" to .65f,
        "hip hop" to .6f, "lofi" to .15f, "lo-fi" to .15f, "synthwave" to .6f, "darkwave" to .55f, "witch house" to .5f, "nightcore" to .9f,
        "dubstep" to .9f, "drum and bass" to .9f, "dnb" to .9f, "techno" to .85f, "house" to .7f, "edm" to .85f, "metalcore" to 1f,
        "metal" to .95f, "rock" to .7f, "punk" to .85f, "indie" to .5f, "pop" to .6f, "r&b" to .45f, "jazz" to .3f, "k-pop" to .7f,
        "jpop" to .65f, "anime" to .65f, "breakcore" to 1f, "jersey club" to .85f, "reggaeton" to .75f, "afrobeats" to .7f,
        "country" to .5f, "classical" to .2f,
    )
    private val nicheGenres = setOf("witch house", "breakcore", "hardtekk", "hoodtrap", "darkwave", "montagem", "jersey club", "drift phonk", "phonk", "rage", "hyperpop", "synthwave", "metalcore")
    private val mainGenres = setOf("pop", "k-pop", "rap", "hip hop", "edm", "r&b", "reggaeton", "country", "rock", "house")
    private val yearRx = Regex("\\b(19[5-9]\\d|20[0-2]\\d)\\b")
    private val remaster = Regex("remaster|anniversary|reissue|deluxe", RegexOption.IGNORE_CASE)

    /** How often each genre word shows up in the songs' titles and albums. */
    fun genreCounts(tracks: List<Track>): Map<String, Int> {
        val counts = HashMap<String, Int>()
        tracks.forEach { t ->
            val text = (t.title + " " + (t.album ?: "")).lowercase()
            genrePatterns.filter { (_, r) -> r.containsMatchIn(text) }.map { it.first }
                // "drift phonk" beats "phonk"
                .let { hits -> hits.filterNot { h -> hits.any { it != h && it.contains(h) } } }
                .forEach { counts[it] = (counts[it] ?: 0) + 1 }
        }
        return counts
    }

    /**
     * [tzOffsetMin]: minutes to add to UTC for the local clock.
     * [top]: the most played songs (what Blend uses), best first.
     */
    fun compute(plays: List<PlayEvent>, liked: List<Track>, top: List<Track>, recent: List<Track>, tzOffsetMin: Long): MusicDna {
        val artistPlays = HashMap<String, Int>()
        val display = HashMap<String, String>()
        plays.forEach { p ->
            p.a.split(", ").map { it.trim() }.filter { it.isNotEmpty() }.forEach { a ->
                val k = a.lowercase()
                artistPlays[k] = (artistPlays[k] ?: 0) + 1
                display.getOrPut(k) { a }
            }
        }
        // likes count as a couple of plays each
        liked.take(500).forEach { t ->
            t.artists.map { it.name.trim() }.filter { it.isNotEmpty() }.forEach { a ->
                val k = a.lowercase()
                artistPlays[k] = (artistPlays[k] ?: 0) + 2
                display.getOrPut(k) { a }
            }
        }
        val total = artistPlays.values.sum().coerceAtLeast(1)
        val artists = artistPlays.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(25)
            .map { DnaArtist(display[it.key] ?: it.key, round3(it.value.toFloat() / total)) }

        val pool = (top + liked.take(400) + recent.take(200)).distinctBy { it.key }
        val genreHits = genreCounts(pool)
        val genres = genreHits.entries.filter { it.value >= 2 }.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(5).map { it.key }
        val hitSum = genreHits.values.sum()
        val energy = if (hitSum == 0) null else round3(genreHits.entries.sumOf { (g, n) -> (energyOf[g] ?: .5f).toDouble() * n }.toFloat() / hitSum)

        val years = pool.mapNotNull { t ->
            val text = (t.album ?: "") + " " + t.title
            if (remaster.containsMatchIn(text)) null else yearRx.find(text)?.value?.toInt()
        }
        val decades = if (years.size < 5) emptyMap() else years.groupingBy { "${it / 10 * 10}s" }.eachCount()
            .mapValues { round3(it.value.toFloat() / years.size) }

        val night = if (plays.isEmpty()) 0f else round3(plays.count { localHour(it.t, tzOffsetMin).let { h -> h >= 22 || h < 5 } }.toFloat() / plays.size)
        val variety = if (plays.isEmpty()) 0f else round3((artistPlays.size.toFloat() / plays.size).coerceAtMost(1f))

        return MusicDna(
            artists = artists, genres = genres, decades = decades, energy = energy,
            niche = niche(plays, genreHits, variety), night = night, variety = variety,
            tracks = top.take(30).map { it.forFriends() }, plays = plays.size,
        )
    }

    private fun localHour(t: Long, off: Long) = (((t / 60_000L + off) % 1440 + 1440) % 1440 / 60).toInt()

    /** Where the plays come from, how many artists, and which genres. */
    fun niche(plays: List<PlayEvent>, genres: Map<String, Int>, variety: Float): Float {
        val src = if (plays.isEmpty()) .4f else plays.map { p ->
            when (p.k.substringBefore(':')) {
                Source.SOUNDCLOUD.name -> .8f
                Source.LOCAL.name -> .7f
                else -> .35f
            }
        }.average().toFloat()
        val nicheHits = genres.filterKeys { it in nicheGenres }.values.sum()
        val mainHits = genres.filterKeys { it in mainGenres }.values.sum()
        val g = if (nicheHits + mainHits == 0) .5f else nicheHits.toFloat() / (nicheHits + mainHits)
        return round3((.45f * src + .3f * g + .25f * variety).coerceIn(0f, 1f))
    }

    /** How alike two profiles are, and what each could play the other. */
    fun compare(mine: MusicDna, theirs: MusicDna): TasteMatch {
        val a = mine.artists.associate { it.name.lowercase() to it.share.toDouble() }
        val b = theirs.artists.associate { it.name.lowercase() to it.share.toDouble() }
        val artistSim = cosine(a, b)
        val ga = mine.genres.toSet()
        val gb = theirs.genres.toSet()
        val genreSim = if (ga.isEmpty() || gb.isEmpty()) null else (ga intersect gb).size.toDouble() / (ga union gb).size
        val energySim = if (mine.energy != null && theirs.energy != null) 1.0 - kotlin.math.abs(mine.energy - theirs.energy) else null
        val nicheSim = 1.0 - kotlin.math.abs(mine.niche - theirs.niche)
        // songs from someone's device have no id, so they'd all look like the same "LOCAL:" song
        val myKeys = mine.tracks.filter { it.id.isNotBlank() }.map { it.key }.toSet()
        val theirKeys = theirs.tracks.filter { it.id.isNotBlank() }.map { it.key }.toSet()
        val trackSim = if (myKeys.isEmpty() || theirKeys.isEmpty()) 0.0 else (myKeys intersect theirKeys).size.toDouble() / minOf(myKeys.size, theirKeys.size)

        // artists matter most; missing parts hand their weight to the rest
        val parts = listOfNotNull(
            artistSim to .5, trackSim to .15, nicheSim to .1,
            genreSim?.let { it to .15 }, energySim?.let { it to .1 },
        )
        val raw = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
        // cosine on sparse taste is low even for close friends; lift the curve a bit
        val percent = if (mine.artists.isEmpty() || theirs.artists.isEmpty()) 0 else (sqrt(raw.coerceIn(0.0, 1.0)) * 100).roundToInt()

        val shared = mine.artists.filter { it.name.lowercase() in b }
            .sortedByDescending { it.share * (b[it.name.lowercase()] ?: 0.0).toFloat() }.map { it.name }

        fun recs(from: MusicDna, toKeys: Set<String>, toArtists: Set<String>) = from.tracks
            .filter { it.key !in toKeys && it.id.isNotBlank() }
            // songs by artists they already like first
            .sortedByDescending { t -> if (t.artists.any { it.name.lowercase() in toArtists }) 1 else 0 }
            .take(10)

        return TasteMatch(
            percent = percent.coerceIn(0, 100),
            sharedArtists = shared.take(12),
            forThem = recs(mine, theirKeys, b.keys),
            forMe = recs(theirs, myKeys, a.keys),
            sharedGenres = mine.genres.filter { it in gb },
        )
    }

    fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val dot = a.entries.sumOf { (k, v) -> v * (b[k] ?: 0.0) }
        val na = sqrt(a.values.sumOf { it * it })
        val nb = sqrt(b.values.sumOf { it * it })
        return if (na == 0.0 || nb == 0.0) 0.0 else dot / (na * nb)
    }

    private fun round3(f: Float) = (f * 1000).roundToInt() / 1000f
}

/** What a friend may see of a song: no file paths from this device, and only https links. */
fun Track.forFriends(): Track = when {
    source == Source.LOCAL && !id.startsWith("https://") ->
        copy(id = "", url = null, artworkUrl = artworkUrl.httpsOnly(), albumId = null)
    else -> copy(url = url.httpsOnly(), artworkUrl = artworkUrl.httpsOnly())
}

/** The same rules on a song that came from a friend, in case their app didn't follow them. */
fun Track.fromFriend(): Track = forFriends()

fun MusicDna.fromFriend(): MusicDna = copy(tracks = tracks.map { it.fromFriend() })

internal fun String?.httpsOnly(): String? = this?.takeIf { it.startsWith("https://") }

/** A friend's song that can be played here (not a file on their device). */
val Track.playableForFriend: Boolean get() = id.isNotBlank() && (source != Source.LOCAL || id.startsWith("https://"))
