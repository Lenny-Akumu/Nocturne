package app.nocturne.ui.components

import app.nocturne.data.suggests
import app.nocturne.data.suggestSources
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Church
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.ui.graphics.vector.ImageVector
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.model.MediaEntry
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.ui.kit.CircularProgressIndicator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A vibe: title, emoji, gradient and what to ask YouTube Music for. */
class Mood(val title: String, val icon: ImageVector, val a: Long, val b: Long, val query: String, val only: List<String> = emptyList())

val Moods = listOf(
    Mood("Chill", Icons.Rounded.Waves, 0xFF2E8BC0, 0xFF6DD5ED, "chill"),
    Mood("Focus", Icons.Rounded.Headphones, 0xFF3A3F8F, 0xFF8E7CFF, "focus instrumental"),
    Mood("Workout", Icons.Rounded.FitnessCenter, 0xFFE53935, 0xFFFF8A3D, "workout gym"),
    Mood("Party", Icons.Rounded.Celebration, 0xFFD81B9A, 0xFFFF6FD8, "party hits"),
    Mood("Night drive", Icons.Rounded.DirectionsCar, 0xFF1A1A40, 0xFF5B2A86, "night drive phonk"),
    Mood("Sad", Icons.Rounded.Umbrella, 0xFF37474F, 0xFF78909C, "sad songs"),
    Mood("Romance", Icons.Rounded.Favorite, 0xFFB71C5A, 0xFFFF8FAB, "love songs"),
    Mood("Sleep", Icons.Rounded.Bedtime, 0xFF0F2027, 0xFF2C5364, "sleep ambient"),
)

/** Christian Edition: worship of repentance and recorded church services, nothing from the user's usual taste. */
val Repentance = Mood("Repentance", Icons.Rounded.Church, 0xFF2B1A12, 0xFF8A5A2B, "", listOf(
    "repentance worship song", "Psalm 51 worship", "Kyrie eleison choir", "Lord have mercy worship", "I Surrender All worship",
    "Покаянні пісні", "Господи помилуй хор", "Пісні покаяння християнські", "Божественна Літургія хор", "Богослужіння запис хор",
))

/**
 * Mood mix from the user's own taste: the mood searched together with their most played artists,
 * the plain mood, and radio from the first hits, shuffled together.
 */
suspend fun buildMoodMix(mood: Mood): List<Track> = coroutineScope {
    val g = AppGraph.instance
    // YouTube Music unless it's off under "Suggestions from": then the first full-song service that's on
    val s = g.settings.state.value
    val from = Source.YOUTUBE_MUSIC.takeIf { s.suggests(it) }
        ?: app.nocturne.data.orderedSources(s.sourceOrder).firstOrNull { it in s.suggestSources && g.provider(it) !is app.nocturne.source.PreviewCatalog }
        ?: Source.YOUTUBE_MUSIC
    val yt = g.provider(from)
    if (mood.only.isNotEmpty()) {
        val hits = mood.only.map { q ->
            async { runCatching { yt.search(q, SearchFilter.SONGS).mapNotNull { (it as? MediaEntry.Song)?.track }.take(6) }.getOrDefault(emptyList()) }
        }.awaitAll()
        val mixed = buildList { for (i in 0 until 6) hits.forEach { l -> l.getOrNull(i)?.let(::add) } }
        return@coroutineScope mixed.filterNot { g.library.isBlocked(it) || !s.suggests(it.source) }.distinctBy { it.key }
    }
    val artists = g.library.state.value.plays.flatMap { it.a.split(", ") }.filter { it.isNotBlank() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
    val queries = artists.map { "$it ${mood.query}" } + mood.query
    val found = queries.map { q ->
        async { runCatching { yt.search(q, SearchFilter.SONGS).mapNotNull { (it as? MediaEntry.Song)?.track }.take(12) }.getOrDefault(emptyList()) }
    }.awaitAll()
    val generic = found.last()
    val radio = generic.take(2).map { seed -> async { runCatching { yt.related(seed).take(15) }.getOrDefault(emptyList()) } }.awaitAll().flatten()
    (found.dropLast(1).flatten() + generic + radio)
        .filterNot { g.library.isBlocked(it) || !s.suggests(it.source) }
        .distinctBy { it.key }
        .distinctBy { it.title.lowercase() + it.artistNames.lowercase() }
        .shuffled()
        .take(60)
}

@Composable
fun MoodRow(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    val player = AppGraph.instance.player
    Column(modifier.padding(bottom = 10.dp)) {
        Text(t("Moods"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 8.dp))
        val state = rememberLazyListState()
        Box {
            LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!app.nocturne.ui.christian.Christian.active) item(key = "pad") { PadPill() }
                items(if (app.nocturne.ui.christian.Christian.active) listOf(Repentance) + Moods else Moods, key = { it.title }) { m ->
                    val go = {
                        busy = m.title
                        scope.launch {
                            val mix = try { buildMoodMix(m) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                            busy = null
                            if (mix.isNotEmpty()) player.play(mix, 0, t(m.title)) else AppGraph.instance.toast(t("Couldn't build this mix right now"))
                        }
                        Unit
                    }
                    MoodPill(m, busy, go)
                }
            }
            EdgeArrows(state)
        }
    }
}

// compact pills on the theme's surface, color only in the icon dot
@Composable
private fun MoodPill(m: Mood, busy: String?, go: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.height(52.dp).clip(pxCircle).background(cs.surfaceContainerHigh)
            .border(1.dp, Color(m.b).copy(alpha = 0.35f), pxCircle)
            .clickable(enabled = busy == null, onClick = go)
            .padding(start = 6.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(pxCircle).background(Brush.linearGradient(listOf(Color(m.a), Color(m.b)))), contentAlignment = Alignment.Center) {
            if (busy == m.title) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(m.icon, null, Modifier.size(20.dp), tint = Color.White)
        }
        Spacer(Modifier.width(10.dp))
        Text(t(m.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onSurface, maxLines = 1)
    }
}

// opens the vibe pad; a soft glow around it breathes in and out
@Composable
private fun PadPill() {
    val cs = MaterialTheme.colorScheme
    val breathe = app.nocturne.ui.ambientMotion()
    // read only while drawing: no recomposition per frame, and no frames at all in lite mode
    val pulse = if (breathe) androidx.compose.animation.core.rememberInfiniteTransition(label = "pad").animateFloat(
        initialValue = 0.25f, targetValue = 0.7f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1800), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "glow",
    ) else null
    val shape = pxCircle
    Row(
        Modifier.height(52.dp)
            .drawBehind {
                val glow = pulse?.value ?: 0.5f
                val spread = 5.dp.toPx()
                drawRoundRect(
                    cs.primary.copy(alpha = glow * 0.35f),
                    topLeft = androidx.compose.ui.geometry.Offset(-spread, -spread),
                    size = androidx.compose.ui.geometry.Size(size.width + spread * 2, size.height + spread * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 + spread),
                )
            }
            .clip(shape).background(cs.surfaceContainerHigh)
            .drawWithContent {
                drawContent()
                val sw = 1.5.dp.toPx()
                drawRoundRect(
                    cs.primary.copy(alpha = 0.35f + (pulse?.value ?: 0.5f) * 0.5f),
                    topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius((size.height - sw) / 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw),
                )
            }
            .clickable { AppGraph.instance.navigator.push(app.nocturne.ui.Screen.VibePad) }
            .padding(start = 6.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(pxCircle).background(Brush.sweepGradient(listOf(Color(0xFF2B6CFF), Color(0xFFFF3D7F), Color(0xFFFFB02E), Color(0xFF1AA39A), Color(0xFF2B6CFF)))),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White)) }
        Spacer(Modifier.width(10.dp))
        Text(t("Vibe pad"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onSurface, maxLines = 1)
    }
}
