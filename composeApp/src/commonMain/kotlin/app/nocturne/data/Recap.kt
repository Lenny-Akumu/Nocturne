package app.nocturne.data

import app.nocturne.model.Track
import app.nocturne.nowMillis
import kotlinx.serialization.Serializable

/** One finished month, kept after its plays drop out of the play log. */
@Serializable
data class MonthSnap(
    val minutes: Long,
    val plays: Int,
    val tracks: Map<String, Int>,
    val artists: Map<String, Int>,
    val meta: List<Track> = emptyList(),
)

enum class RecapKind { MONTH, SEASON, YEAR }

/** A Wrapped / Recap period. Seasons: winter = Dec of the year before + Jan + Feb. */
data class RecapPeriod(val kind: RecapKind, val year: Int, val n: Int = 0) {
    val id: String get() = when (kind) {
        RecapKind.MONTH -> "m-$year-$n"
        RecapKind.SEASON -> "s-$year-$n"
        RecapKind.YEAR -> "y-$year"
    }

    /** Months as year * 12 + (month - 1). */
    val months: List<Int> get() = when (kind) {
        RecapKind.MONTH -> listOf(year * 12 + n - 1)
        RecapKind.YEAR -> (0..11).map { year * 12 + it }
        RecapKind.SEASON -> when (n) {
            0 -> listOf(year * 12 - 1, year * 12, year * 12 + 1)
            else -> (0..2).map { year * 12 + n * 3 - 1 + it }
        }
    }

    companion object {
        fun parse(id: String): RecapPeriod? = id.split("-").let { p ->
            when (p.firstOrNull()) {
                "m" -> RecapPeriod(RecapKind.MONTH, p[1].toInt(), p[2].toInt())
                "s" -> RecapPeriod(RecapKind.SEASON, p[1].toInt(), p[2].toInt())
                "y" -> RecapPeriod(RecapKind.YEAR, p[1].toInt())
                else -> null
            }
        }
    }
}

val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
val SEASON_NAMES = listOf("Winter", "Spring", "Summer", "Autumn")

data class RecapResult(
    val period: RecapPeriod,
    val minutes: Long,
    val plays: Int,
    val tracks: List<Pair<Track, Int>>,
    val artists: List<Pair<String, Int>>,
    val days: Int,
    /** Artists first heard in this period. */
    val newArtists: List<String> = emptyList(),
    /** Hour of day (0..23) with the most listening, from the detailed log. */
    val peakHour: Int? = null,
    /** Busiest day as days since epoch, with its minutes. */
    val topDay: Pair<Long, Long>? = null,
)

object Recaps {
    private const val DAY = 86_400_000L

    // Local offset from the device clock, minutes.
    private fun tzOffsetMin(): Long {
        val utc = (nowMillis() / 60_000L) % 1440
        var d = app.nocturne.minuteOfDay() - utc
        if (d > 840) d -= 1440
        if (d < -720) d += 1440
        return d
    }

    // Howard Hinnant's civil_from_days.
    private fun civil(days: Long): Triple<Int, Int, Int> {
        val z = days + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
        return Triple(y, m, d)
    }

    fun monthOf(t: Long, off: Long = tzOffsetMin()): Int = civil((t / 60_000L + off).floorDiv(1440L)).let { (y, m, _) -> y * 12 + m - 1 }
    private fun dayOf(t: Long, off: Long) = (t / 60_000L + off).floorDiv(1440L)

    fun currentMonth(): Int = monthOf(nowMillis())

    /** Freezes finished months that are still in the play log but not archived yet. */
    fun archive(library: Library) {
        val d = library.state.value
        if (d.plays.isEmpty()) return
        val off = tzOffsetMin()
        val now = currentMonth()
        val byMonth = d.plays.groupBy { monthOf(it.t, off) }
        val oldest = byMonth.keys.minOrNull() ?: return
        val add = byMonth.filterKeys { it < now && it > oldest && "$it" !in d.recapArchive }
        if (add.isEmpty()) return
        val snaps = add.mapKeys { "${it.key}" }.mapValues { (_, plays) ->
            val tracks = plays.groupingBy { it.k }.eachCount().entries.sortedByDescending { it.value }.take(100).associate { it.key to it.value }
            MonthSnap(
                minutes = plays.sumOf { it.d } / 60_000,
                plays = plays.size,
                tracks = tracks,
                artists = artistCounts(plays).entries.sortedByDescending { it.value }.take(50).associate { it.key to it.value },
                meta = tracks.keys.mapNotNull(library::trackFor),
            )
        }
        library.addRecapSnaps(snaps)
    }

    private fun artistCounts(plays: List<PlayEvent>) =
        plays.flatMap { p -> p.a.split(", ").map { it.trim() }.filter { it.isNotEmpty() } }.groupingBy { it }.eachCount()

    fun compute(period: RecapPeriod, library: Library): RecapResult {
        val d = library.state.value
        val off = tzOffsetMin()
        val months = period.months.toSet()
        val tracks = HashMap<String, Int>()
        val artists = HashMap<String, Int>()
        val meta = HashMap<String, Track>()
        var minutes = 0L
        var plays = 0
        val live = d.plays.filter { monthOf(it.t, off) in months }
        val liveMonths = live.map { monthOf(it.t, off) }.toSet()
        for (m in months) {
            if (m in liveMonths) continue
            val s = d.recapArchive["$m"] ?: continue
            minutes += s.minutes; plays += s.plays
            s.tracks.forEach { (k, n) -> tracks[k] = (tracks[k] ?: 0) + n }
            s.artists.forEach { (k, n) -> artists[k] = (artists[k] ?: 0) + n }
            s.meta.forEach { meta[it.key] = it }
        }
        minutes += live.sumOf { it.d } / 60_000
        plays += live.size
        live.groupingBy { it.k }.eachCount().forEach { (k, n) -> tracks[k] = (tracks[k] ?: 0) + n }
        artistCounts(live).forEach { (k, n) -> artists[k] = (artists[k] ?: 0) + n }
        val top = tracks.entries.sortedByDescending { it.value }
            .mapNotNull { (k, n) -> (meta[k] ?: library.trackFor(k))?.let { it to n } }.take(100)
        // first month each artist shows up in, over everything we still know
        val firstSeen = HashMap<String, Int>()
        d.recapArchive.forEach { (k, snap) -> val m = k.toIntOrNull() ?: return@forEach; snap.artists.keys.forEach { a -> if (m < (firstSeen[a] ?: Int.MAX_VALUE)) firstSeen[a] = m } }
        d.plays.forEach { p -> val m = monthOf(p.t, off); p.a.split(", ").map { it.trim() }.filter { it.isNotEmpty() }.forEach { a -> if (m < (firstSeen[a] ?: Int.MAX_VALUE)) firstSeen[a] = m } }
        val oldest = firstSeen.values.minOrNull()
        val fresh = artists.keys.filter { a -> firstSeen[a]?.let { it in months && it != oldest } == true }.sortedByDescending { artists[it] }
        val hours = live.groupingBy { (((it.t / 60_000L + off) % 1440 + 1440) % 1440 / 60).toInt() }.fold(0L) { acc, e -> acc + e.d }
        val byDay = live.groupBy { dayOf(it.t, off) }.mapValues { (_, ps) -> ps.sumOf { it.d } / 60_000 }
        return RecapResult(
            period, minutes, plays, top,
            artists.entries.sortedByDescending { it.value }.take(20).map { it.key to it.value },
            live.map { dayOf(it.t, off) }.toSet().size,
            newArtists = fresh.take(20),
            peakHour = hours.maxByOrNull { it.value }?.key,
            topDay = byDay.maxByOrNull { it.value }?.toPair(),
        )
    }

    /** Every period with listening in it, newest first. The current one counts as "so far". */
    fun available(library: Library): List<RecapPeriod> {
        val d = library.state.value
        val off = tzOffsetMin()
        val months = (d.plays.map { monthOf(it.t, off) } + d.recapArchive.keys.mapNotNull { it.toIntOrNull() }).toSet()
        val out = LinkedHashSet<RecapPeriod>()
        months.sortedDescending().forEach { m ->
            val y = m / 12
            val mo = m % 12 + 1
            out += RecapPeriod(RecapKind.MONTH, y, mo)
        }
        val seasons = months.map { m -> val mo = m % 12; val y = m / 12; if (mo == 11) RecapPeriod(RecapKind.SEASON, y + 1, 0) else RecapPeriod(RecapKind.SEASON, y, ((mo + 1) / 3) % 4) }
        out += seasons.distinct().sortedByDescending { it.months.first() }
        out += months.map { RecapPeriod(RecapKind.YEAR, it / 12) }.distinct().sortedByDescending { it.year }
        return out.toList()
    }

    fun title(p: RecapPeriod, t: (String) -> String): String = when (p.kind) {
        RecapKind.MONTH -> "${t(MONTH_NAMES[p.n - 1])} ${p.year}"
        RecapKind.SEASON -> "${t(SEASON_NAMES[p.n])} ${p.year}"
        RecapKind.YEAR -> "${p.year}"
    }

    fun isCurrent(p: RecapPeriod): Boolean = currentMonth() in p.months

    /** "d month" for a day number from [RecapResult.topDay]. */
    fun dayLabel(day: Long, t: (String) -> String): String = civil(day).let { (_, m, d) -> "$d ${t(MONTH_NAMES[m - 1])}" }
}
