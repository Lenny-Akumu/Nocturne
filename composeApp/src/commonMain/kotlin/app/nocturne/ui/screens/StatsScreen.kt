package app.nocturne.ui.screens

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import app.nocturne.ui.components.BarLazyColumn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import app.nocturne.ui.kit.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.nowMillis
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.MessageBox
import app.nocturne.ui.components.TrackRow
import app.nocturne.ui.components.brandColor

private val periods = listOf("Week" to 7L, "Month" to 30L, "Year" to 365L, "All time" to 0L)

@Composable
fun StatsView(padding: PaddingValues, header: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {}) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    var period by remember { mutableIntStateOf(1) }
    val days = periods[period].second
    val from = if (days == 0L) 0L else nowMillis() - days * 86_400_000L
    val plays = library.plays.filter { it.t >= from }
    if (library.plays.isEmpty()) {
        BarLazyColumn(contentPadding = padding) {
            header()
            item { MessageBox(Icons.Rounded.BarChart, "No stats yet", "Listen to some music and your stats will show up here.") }
        }
        return
    }
    val minutes = plays.sumOf { it.d } / 60_000
    val topTracks = plays.groupingBy { it.k }.eachCount().entries.sortedByDescending { it.value }.take(15)
        .mapNotNull { (k, n) -> graph.library.trackFor(k)?.let { it to n } }
    val topArtists = plays.flatMap { p -> p.a.split(", ").filter { it.isNotBlank() }.map { it to p.k } }
        .groupBy { it.first }.entries.sortedByDescending { it.value.size }.take(10)
        .map { (name, list) -> Triple(name, list.size, graph.library.trackFor(list.first().second)?.artworkUrl) }

    val artistCount = plays.flatMap { it.a.split(", ") }.filter { it.isNotBlank() }.distinct().size
    val spanDays = if (days == 0L) ((nowMillis() - (library.plays.minOfOrNull { it.t } ?: nowMillis())) / 86_400_000L + 1).coerceAtLeast(1) else days
    val sources = plays.groupingBy { it.k.substringBefore(':') }.eachCount().entries.sortedByDescending { it.value }

    BarLazyColumn(contentPadding = padding) {
        header()
        item { PeriodTabs(period) { period = it } }
        item { HeroCard(periods[period].first, minutes, plays.size, topTracks.firstOrNull(), topArtists.firstOrNull()?.first) }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("🔥", t("Day streak"), "${streak(library.plays)}", Modifier.weight(1f))
                    StatCard("⏱", t("Per day"), "${minutes / spanDays} " + t("min"), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("🎤", t("Artists"), "$artistCount", Modifier.weight(1f))
                    StatCard("✨", t("New artists"), "${newArtists(library.plays, from)}", Modifier.weight(1f))
                }
            }
        }
        if (sources.size > 1) item { SourcesCard(sources) }
        item { ActivityChart(plays, days) }
        item { ListeningClock(plays) }
        if (topArtists.isNotEmpty()) item {
            StatsCard(t("Top artists"), null) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(topArtists.size) { i ->
                        val (name, count, art) = topArtists[i]
                        val big = i == 0
                        Column(Modifier.width(if (big) 116.dp else 92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box {
                                Artwork(art, Modifier.size(if (big) 108.dp else 84.dp), pxCircle)
                                Box(
                                    Modifier.align(Alignment.BottomEnd).size(26.dp).clip(pxCircle)
                                        .background(if (big) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center,
                                ) { Text("${i + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (big) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$count", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            Text(t("plays"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (topTracks.isNotEmpty()) item {
            val top = topTracks.first().second.toFloat()
            StatsCard(t("Top tracks"), null) {
                topTracks.forEachIndexed { i, (track, n) ->
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // the row sits inside swipe actions, so the weight goes on a wrapper
                            Box(Modifier.weight(1f)) { TrackRow(track, onClick = { graph.player.play(topTracks.map { it.first }, i, t("Top tracks")) }, index = i + 1) }
                            Text("×$n", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp, end = 4.dp))
                        }
                        Box(Modifier.padding(start = 12.dp, end = 4.dp, bottom = 4.dp).fillMaxWidth().height(3.dp).clip(pxCircle).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))) {
                            Box(Modifier.fillMaxWidth(n / top).height(3.dp).clip(pxCircle).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** A readable block even over a busy wallpaper. */
@Composable
private fun StatsCard(title: String, subtitle: String?, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(pxRound(22.dp))
            .background(cs.surfaceContainer.copy(alpha = 0.9f)).padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun PeriodTabs(selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(pxCircle).background(cs.surfaceContainer.copy(alpha = 0.9f)).padding(4.dp),
    ) {
        periods.forEachIndexed { i, (label, _) ->
            val on = i == selected
            Text(
                t(label), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else null, maxLines = 1,
                color = if (on) cs.onPrimary else cs.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f).clip(pxCircle).background(if (on) cs.primary else androidx.compose.ui.graphics.Color.Transparent).clickable { onSelect(i) }.padding(vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun SourcesCard(sources: List<Map.Entry<String, Int>>) {
    val total = sources.sumOf { it.value }.toFloat()
    fun color(k: String) = runCatching { app.nocturne.model.Source.valueOf(k).brandColor }.getOrNull() ?: androidx.compose.ui.graphics.Color.Gray
    fun label(k: String) = runCatching { app.nocturne.model.Source.valueOf(k).label }.getOrNull() ?: k.lowercase()
    StatsCard(t("Where you listen"), null) {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(pxCircle)) {
            sources.forEach { (k, n) -> Box(Modifier.weight(n / total).fillMaxHeight().background(color(k))) }
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            sources.forEach { (k, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(pxCircle).background(color(k)))
                    Text(" " + label(k) + " · ${(n * 100 / total).toInt()}%", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

// Local offset from the device clock (minutes), so hours and days follow the user's time zone.
internal fun tzOffsetMin(): Long {
    val utc = (nowMillis() / 60_000L) % 1440
    var d = app.nocturne.minuteOfDay() - utc
    if (d > 840) d -= 1440
    if (d < -720) d += 1440
    return d
}

private fun localDay(t: Long, off: Long) = (t / 60_000L + off) / 1440
internal fun localHour(t: Long, off: Long) = (((t / 60_000L + off) % 1440 + 1440) % 1440 / 60).toInt()

private fun streak(plays: List<app.nocturne.data.PlayEvent>): Int {
    val off = tzOffsetMin()
    val days = plays.map { localDay(it.t, off) }.toSet()
    var d = localDay(nowMillis(), off)
    if (d !in days) d -= 1
    var n = 0
    while (d in days) { n++; d-- }
    return n
}

private fun newArtists(plays: List<app.nocturne.data.PlayEvent>, from: Long): Int {
    if (from == 0L) return 0
    val before = plays.filter { it.t < from }.flatMap { it.a.split(", ") }.toSet()
    return plays.filter { it.t >= from }.flatMap { it.a.split(", ") }.filter { it.isNotBlank() && it !in before }.distinct().size
}

@Composable
private fun HeroCard(period: String, minutes: Long, plays: Int, top: Pair<app.nocturne.model.Track, Int>?, topArtist: String?) {
    val cs = MaterialTheme.colorScheme
    val white = androidx.compose.ui.graphics.Color.White
    val shown by androidx.compose.animation.core.animateIntAsState(minutes.toInt(), androidx.compose.animation.core.tween(900), label = "min")
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).height(210.dp).clip(pxRound(28.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
    ) {
        top?.first?.artworkUrl?.let { art -> Artwork(art, Modifier.matchParentSize().blur(36.dp).alpha(0.55f)) }
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.05f), androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp).padding(end = 96.dp)) {
            Text(t(period).uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = white.copy(alpha = 0.8f), letterSpacing = 2.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$shown", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = white, maxLines = 1)
                Text(" " + t("min"), style = MaterialTheme.typography.titleMedium, color = white.copy(alpha = 0.85f), modifier = Modifier.padding(bottom = 6.dp))
            }
            Text(
                t("%s plays", plays) + (if (minutes >= 120) " · ≈ ${minutes / 60} " + t("h") else ""),
                style = MaterialTheme.typography.bodyMedium, color = white.copy(alpha = 0.9f), maxLines = 1,
            )
            topArtist?.let { Text("★ $it", style = MaterialTheme.typography.bodySmall, color = white.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        top?.let { (track, n) ->
            Column(Modifier.align(Alignment.TopEnd).padding(16.dp).width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Artwork(track.artworkUrl, Modifier.size(84.dp).clip(pxRound(18.dp)))
                Text("#1 · ×$n", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = white, modifier = Modifier.padding(top = 4.dp))
                Text(track.title, style = MaterialTheme.typography.labelSmall, color = white.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Bars(values: List<Float>, labels: List<String>, highlight: Int, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val max = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            values.forEachIndexed { i, v ->
                val h by androidx.compose.animation.core.animateFloatAsState((v / max).coerceIn(0.02f, 1f), androidx.compose.animation.core.tween(600, delayMillis = i * 12), label = "bar")
                Box(Modifier.weight(1f).fillMaxHeight(h).clip(pxRound(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                    .background(
                        if (i == highlight) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(cs.tertiary, cs.primary))
                        else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.55f), cs.primary.copy(alpha = 0.2f))),
                    ))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) }
        }
    }
}

@Composable
private fun ActivityChart(plays: List<app.nocturne.data.PlayEvent>, days: Long) {
    if (plays.isEmpty()) return
    val off = tzOffsetMin()
    val today = localDay(nowMillis(), off)
    val n = when (days) { 7L -> 7; 30L -> 30; else -> 12 }
    val values: List<Float>
    val labels: List<String>
    if (n == 12) {
        // last 12 months, 30-day buckets
        values = (11 downTo 0).map { k -> plays.filter { (today - localDay(it.t, off)) / 30 == k.toLong() }.sumOf { it.d }.toFloat() }
        labels = (11 downTo 0).map { if (it % 3 == 0) "-${it}" else "" }
    } else {
        values = (n - 1 downTo 0).map { k -> plays.filter { today - localDay(it.t, off) == k.toLong() }.sumOf { it.d }.toFloat() }
        labels = (n - 1 downTo 0).map { if (n == 7 || it % 5 == 0) (if (it == 0) t("Today") else "-$it") else "" }
    }
    val best = values.indices.maxByOrNull { values[it] } ?: -1
    val bestMin = (values.getOrNull(best) ?: 0f) / 60_000f
    StatsCard(t("Activity"), t("Minutes listened") + if (bestMin >= 1f) " · " + t("best: %s min", bestMin.toInt()) else "") {
        Bars(values, labels, best, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ListeningClock(plays: List<app.nocturne.data.PlayEvent>) {
    if (plays.size < 5) return
    val off = tzOffsetMin()
    val hours = IntArray(24)
    plays.forEach { hours[localHour(it.t, off)]++ }
    val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
    val persona = when (peak) {
        in 5..10 -> "Early bird"
        in 11..16 -> "Daytime listener"
        in 17..21 -> "Evening viber"
        else -> "Night owl"
    }
    StatsCard(t("When you listen"), t("You're a %s · most plays around %s:00", t(persona), peak)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ClockDial(hours, peak, Modifier.size(150.dp))
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Morning" to (5..11), "Day" to (12..16), "Evening" to (17..21), "Night" to ((22..23) + (0..4))).forEach { (name, range) ->
                    val n = range.sumOf { hours[it] }
                    val share = n * 100 / hours.sum().coerceAtLeast(1)
                    Column {
                        Text(t(name) + " · $share%", style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.width(110.dp).height(5.dp).clip(pxCircle).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))) {
                            Box(Modifier.fillMaxWidth(share / 100f).height(5.dp).clip(pxCircle).background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(emoji: String, label: String, value: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.clip(pxRound(20.dp)).background(cs.surfaceContainer.copy(alpha = 0.9f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(pxCircle).background(cs.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 18.sp) }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = cs.primary, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 24-hour dial: a bar per hour around the clock, midnight at the top. */
@Composable
private fun ClockDial(hours: IntArray, peak: Int, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val max = (hours.maxOrNull() ?: 1).coerceAtLeast(1).toFloat()
    val grow by androidx.compose.animation.core.animateFloatAsState(1f, androidx.compose.animation.core.tween(800), label = "dial")
    Box(modifier, contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val c = center
            val inner = size.minDimension * 0.2f
            val outer = size.minDimension * 0.5f
            drawCircle(cs.outlineVariant.copy(alpha = 0.35f), inner, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            for (h in 0 until 24) {
                val a = (h * 15.0 - 90.0) * kotlin.math.PI / 180.0
                val len = inner + (outer - inner) * (0.08f + 0.92f * hours[h] / max) * grow
                val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
                drawLine(
                    if (h == peak) cs.tertiary else cs.primary.copy(alpha = 0.35f + 0.6f * hours[h] / max),
                    androidx.compose.ui.geometry.Offset(c.x + dx * inner, c.y + dy * inner),
                    androidx.compose.ui.geometry.Offset(c.x + dx * len, c.y + dy * len),
                    strokeWidth = size.minDimension * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
        }
        Text("$peak:00", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SmartMixes(onPlay: (List<app.nocturne.model.Track>, String) -> Unit) {
    val mixes = smartMixes()
    if (mixes.isEmpty()) return
    Column {
        Text(t("Your mixes"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(mixes) { (title, tracks) ->
                Column(Modifier.width(150.dp).clip(pxRound(18.dp)).clickable { onPlay(tracks, t(title)) }.padding(4.dp)) {
                    Box(Modifier.size(142.dp).clip(pxRound(16.dp))) {
                        val arts = tracks.mapNotNull { it.artworkUrl }.distinct().take(4)
                        if (arts.size >= 4) Column {
                            Row { Artwork(arts[0], Modifier.size(71.dp)); Artwork(arts[1], Modifier.size(71.dp)) }
                            Row { Artwork(arts[2], Modifier.size(71.dp)); Artwork(arts[3], Modifier.size(71.dp)) }
                        } else Artwork(arts.firstOrNull(), Modifier.size(142.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(t(title), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(t("%s songs", tracks.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// Mixes built from listening history: (untranslated title, tracks).
@Composable
fun smartMixes(): List<Pair<String, List<app.nocturne.model.Track>>> {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val now = nowMillis()
    val month = now - 30L * 86_400_000L
    val onRepeat = library.plays.filter { it.t >= month }.groupingBy { it.k }.eachCount().entries
        .sortedByDescending { it.value }.filter { it.value >= 2 }.take(40).mapNotNull { graph.library.trackFor(it.key) }
    val forgotten = library.history.filter { it.playedAt < month && (library.playCounts[it.track.key] ?: 0) >= 3 }
        .sortedByDescending { library.playCounts[it.track.key] ?: 0 }.take(40).map { it.track }
    val likedMix = remember(library.liked.size) { library.liked.shuffled().take(50) }
    val night = remember(library.history.size, library.history.firstOrNull()?.playedAt) {
        val off = app.nocturne.ui.screens.tzOffsetMin()
        library.history.filter { val h = app.nocturne.ui.screens.localHour(it.playedAt, off); h >= 21 || h <= 4 }.map { it.track }.distinctBy { it.key }.take(40)
    }
    val daily by graph.dailyMixes.state.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { graph.dailyMixes.refresh() }
    return daily.map { it.title to it.tracks } + listOfNotNull(
        ("On repeat" to onRepeat).takeIf { onRepeat.size >= 4 },
        ("Long time no listen" to forgotten).takeIf { forgotten.size >= 4 },
        ("Liked mix" to likedMix).takeIf { likedMix.size >= 4 },
        ("Late night" to night).takeIf { night.size >= 6 },
    )
}

@Composable
internal fun AchievementsRow() {
    val settings by AppGraph.instance.settings.state.collectAsState()
    val got = settings.achievements
    val list = app.nocturne.data.Achievements.all.sortedByDescending { got[it.id] ?: -1L }
    val cs = MaterialTheme.colorScheme
    Text(
        t("Achievements") + "  ${got.keys.count { k -> list.any { it.id == k } }}/${list.size}",
        style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 8.dp),
    )
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list, key = { it.id }) { a ->
            val on = a.id in got
            Column(
                Modifier.width(132.dp).height(150.dp).clip(pxRound(18.dp))
                    .background(if (on) cs.primaryContainer else cs.surfaceContainerHigh.copy(alpha = 0.6f))
                    .padding(12.dp),
            ) {
                Text(if (on || !a.secret) a.emoji else "❔", fontSize = 30.sp, modifier = Modifier.alpha(if (on) 1f else 0.35f))
                Spacer(Modifier.height(8.dp))
                Text(if (on || !a.secret) t(a.title) else t("Secret"), style = MaterialTheme.typography.titleSmall,
                    color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(if (a.secret && !on) t("Find it yourself") else t(a.hint), style = MaterialTheme.typography.bodySmall,
                    color = (if (on) cs.onPrimaryContainer else cs.onSurfaceVariant).copy(alpha = 0.8f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
