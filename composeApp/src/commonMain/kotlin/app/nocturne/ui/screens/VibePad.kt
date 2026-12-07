package app.nocturne.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.ui.components.Mood
import app.nocturne.ui.components.TrackRow
import app.nocturne.ui.components.buildMoodMix
import app.nocturne.ui.kit.CircularProgressIndicator
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.style.pixel.pxCircle
import app.nocturne.ui.style.pixel.pxRound
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the dot sits: x = sad..happy, y = calm..energetic, both -1..1. */
private data class Vibe(val x: Float, val y: Float)

// what to ask for in each cell of a 3×3 grid (rows: energetic, middle, calm; columns: sad, neutral, happy)
private val grid = listOf(
    listOf("dark aggressive phonk", "energetic electronic", "upbeat dance hits"),
    listOf("melancholic indie", "chill vibes", "feel good songs"),
    listOf("sad slow songs", "calm ambient", "happy acoustic chill"),
)

// mood words per cell, to pair with the genres you like
private val moodWords = listOf(
    listOf("aggressive", "energetic", "upbeat"),
    listOf("melancholic", "chill", "feel good"),
    listOf("sad slow", "calm", "happy"),
)

private fun moodFor(v: Vibe): String {
    val col = if (v.x < -0.33f) 0 else if (v.x > 0.33f) 2 else 1
    val row = if (v.y > 0.33f) 0 else if (v.y < -0.33f) 2 else 1
    return moodWords[row][col]
}

private val genreWords = listOf(
    "phonk", "drift phonk", "hardstyle", "hardtekk", "hoodtrap", "trap", "drill", "funk", "brazilian funk", "montagem",
    "hyperpop", "rage", "emo rap", "rap", "hip hop", "lofi", "lo-fi", "synthwave", "darkwave", "witch house", "nightcore",
    "dubstep", "drum and bass", "dnb", "techno", "house", "edm", "metalcore", "metal", "rock", "punk", "indie", "pop",
    "r&b", "jazz", "k-pop", "jpop", "anime", "breakcore", "jersey club", "reggaeton", "afrobeats", "country", "classical",
)

/** Genres that show up most in your liked songs (titles, albums), best first. */
private fun likedGenres(liked: List<Track>): List<String> {
    val counts = HashMap<String, Int>()
    // liked is newest first
    liked.take(400).forEach { t ->
        val text = (t.title + " " + (t.album ?: "")).lowercase()
        genrePatterns.filter { (_, r) -> r.containsMatchIn(text) }.map { it.first }
            .let { hits -> hits.filterNot { h -> hits.any { it != h && it.contains(h) } } }
            .forEach { counts[it] = (counts[it] ?: 0) + 1 }
    }
    return counts.entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(3).map { it.key }
}

private val genrePatterns by lazy { genreWords.map { g -> g to Regex("\\b" + Regex.escape(g) + "\\b") } }

private fun queryFor(v: Vibe): String {
    val col = if (v.x < -0.33f) 0 else if (v.x > 0.33f) 2 else 1
    val row = if (v.y > 0.33f) 0 else if (v.y < -0.33f) 2 else 1
    return grid[row][col]
}

/** Remembered across visits so coming back shows the same point and list. */
private val compilation = Regex(
    "\\b(full album|compilation|megamix|non-?stop mix|best of|greatest hits|\\d+ (songs|tracks)|\\d+ ?(hours?|hrs?) (of|mix|loop|version)|1 ?hr)\\b|\\d+\\s*-\\s*\\d+\\s*min",
    RegexOption.IGNORE_CASE,
)

/** No hour-long uploads or song bundles: at most 7 minutes, and nothing titled like a compilation. */
private fun singleSong(t: Track): Boolean =
    t.durationMs <= 7 * 60_000L && !compilation.containsMatchIn(t.title)

private object VibeState {
    var vibe by mutableStateOf<Vibe?>(null)
    val trail = mutableStateListOf<Vibe>()
    var tracks by mutableStateOf<List<Track>>(emptyList())
    var fresh by mutableStateOf(false)
}

@Composable
fun VibePadScreen(padding: PaddingValues) {
    val graph = AppGraph.instance
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val player by graph.player.state.collectAsState()
    val title = t("Vibe pad")
    val live = player.queueTitle == title
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var drag by remember { mutableStateOf<Vibe?>(null) }
    val shown = drag ?: VibeState.vibe

    fun commit(v: Vibe) {
        VibeState.vibe = v
        VibeState.trail += v
        if (VibeState.trail.size > 12) VibeState.trail.removeAt(0)
        job?.cancel()
        job = scope.launch {
            busy = true
            val q = queryFor(v)
            val lib = graph.library.state.value
            // your genres from liked songs, in the mood of the dot
            val genres = likedGenres(lib.liked).map { "${moodFor(v)} $it" }
            val mix = try {
                if (VibeState.fresh) {
                    val heard = lib.playCounts.keys
                    buildMoodMix(Mood(title, Icons.Rounded.PlayArrow, 0, 0, "", listOf(q, "$q ${1970 + app.nocturne.nowMillis() / 31_556_952_000L}", "$q new") + genres)).filter { it.key !in heard }
                } else {
                    val base = buildMoodMix(Mood(title, Icons.Rounded.PlayArrow, 0, 0, q))
                    val mine = if (genres.isEmpty()) emptyList() else buildMoodMix(Mood(title, Icons.Rounded.PlayArrow, 0, 0, "", genres))
                    // half from your genres, half from the mood and your artists
                    buildList { for (i in 0 until maxOf(base.size, mine.size)) { mine.getOrNull(i)?.let(::add); base.getOrNull(i)?.let(::add) } }.distinctBy { it.key }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList()
            }
            .filter(::singleSong)
            busy = false
            if (mix.isEmpty()) { graph.toast(t("Couldn't build this mix right now")); return@launch }
            VibeState.tracks = mix
            // already playing the pad: the next songs follow the dot, the current one keeps going
            if (graph.player.state.value.queueTitle == title) graph.player.replaceUpcoming(mix, title)
        }
    }

    val ld = LocalLayoutDirection.current
    Column(
        Modifier.fillMaxSize().padding(
            start = padding.calculateStartPadding(ld), end = padding.calculateEndPadding(ld),
            top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding(),
        ),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, top = 12.dp))
        Text(
            t("Drag the dot below, the queue follows it"),
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val list = VibeState.tracks
            if (list.isEmpty()) {
                Text(
                    if (busy) "" else t("Tap anywhere on the pad to start"),
                    color = cs.onSurfaceVariant, modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            } else LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list, key = { i, tr -> tr.key + "#" + i }) { i, tr ->
                    TrackRow(tr, onClick = { graph.player.play(list, i, title) }, modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(!VibeState.fresh, { if (VibeState.fresh) { VibeState.fresh = false; VibeState.vibe?.let(::commit) } }, { Text(t("My taste")) })
            FilterChip(VibeState.fresh, { if (!VibeState.fresh) { VibeState.fresh = true; VibeState.vibe?.let(::commit) } }, { Text(t("Something new")) })
            Spacer(Modifier.weight(1f))
            if (VibeState.trail.isNotEmpty()) Box(
                Modifier.size(40.dp).clip(pxCircle).background(cs.surfaceContainerHigh)
                    .clickable {
                        job?.cancel()
                        busy = false
                        VibeState.vibe = null
                        VibeState.trail.clear()
                        VibeState.tracks = emptyList()
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.RestartAlt, t("Reset"), Modifier.size(22.dp), tint = cs.onSurface) }
            if (VibeState.tracks.isNotEmpty() && !live) Box(
                Modifier.size(44.dp).clip(pxCircle).background(cs.primary)
                    .clickable { graph.player.play(VibeState.tracks, 0, title) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PlayArrow, t("Play"), Modifier.size(24.dp), tint = cs.onPrimary) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
            val side = min(min(maxWidth, 360.dp), maxHeight * 0.55f)
            Pad(shown, VibeState.trail, Modifier.align(Alignment.Center).width(maxWidth).height(side), onMove = { drag = it }, onUp = { drag = null; commit(it) })
        }
    }
}

@Composable
private fun Pad(dot: Vibe?, trail: List<Vibe>, modifier: Modifier, onMove: (Vibe) -> Unit, onUp: (Vibe) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = pxRound(26.dp)
    Box(modifier.clip(shape).background(Color(0xFF1B1922))) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                fun at(o: Offset) = Vibe((o.x / size.width * 2 - 1).coerceIn(-1f, 1f), (1 - o.y / size.height * 2).coerceIn(-1f, 1f))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var last = at(down.position)
                    onMove(last)
                    try {
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull() ?: break
                            if (!c.pressed) break
                            last = at(c.position)
                            onMove(last)
                            c.consume()
                        }
                    } finally { onUp(last) }
                }
            },
        ) {
            val w = size.width; val h = size.height
            fun corner(c: Color, o: Offset) = drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.55f), Color.Transparent), o, w * 0.8f))
            corner(Color(0xFF2B6CFF), Offset(0f, 0f))
            corner(Color(0xFFFF3D7F), Offset(w, 0f))
            corner(Color(0xFF1AA39A), Offset(0f, h))
            corner(Color(0xFFFFB02E), Offset(w, h))
            drawLine(Color.White.copy(alpha = 0.14f), Offset(w / 2, 10f), Offset(w / 2, h - 10f))
            drawLine(Color.White.copy(alpha = 0.14f), Offset(10f, h / 2), Offset(w - 10f, h / 2))
            fun pos(v: Vibe) = Offset((v.x + 1) / 2 * w, (1 - v.y) / 2 * h)
            if (trail.size > 1) {
                val p = Path().apply { trail.forEachIndexed { i, v -> val o = pos(v); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                drawPath(p, Color.White.copy(alpha = 0.3f), style = Stroke(2.dp.toPx()))
                trail.dropLast(1).forEach { drawCircle(Color.White.copy(alpha = 0.4f), 4.dp.toPx(), pos(it)) }
            }
            dot?.let {
                val o = pos(it)
                drawCircle(cs.primary.copy(alpha = 0.35f), 34.dp.toPx(), o)
                drawCircle(Color.White.copy(alpha = 0.25f), 26.dp.toPx(), o)
                drawCircle(Color.White, 18.dp.toPx(), o)
            }
        }
        val label = MaterialTheme.typography.labelSmall
        Text(t("Energy") + " ↑", style = label, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp))
        Text(t("Calm"), style = label, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
        Text(t("Gloomy"), style = label, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp))
        Text(t("Happy"), style = label, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
    }
}
