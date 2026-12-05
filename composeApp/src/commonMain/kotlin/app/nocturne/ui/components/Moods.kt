package app.nocturne.ui.components

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
    val yt = g.provider(Source.YOUTUBE_MUSIC)
    if (mood.only.isNotEmpty()) {
        val hits = mood.only.map { q ->
            async { runCatching { yt.search(q, SearchFilter.SONGS).mapNotNull { (it as? MediaEntry.Song)?.track }.take(6) }.getOrDefault(emptyList()) }
        }.awaitAll()
        val mixed = buildList { for (i in 0 until 6) hits.forEach { l -> l.getOrNull(i)?.let(::add) } }
        return@coroutineScope mixed.distinctBy { it.key }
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
        .filterNot { g.library.isBlocked(it) }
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
            LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(if (app.nocturne.ui.christian.Christian.active) listOf(Repentance) + Moods else Moods, key = { it.title }) { m ->
                    val go = {
                        busy = m.title
                        scope.launch {
                            val mix = runCatching { buildMoodMix(m) }.getOrDefault(emptyList())
                            busy = null
                            if (mix.isNotEmpty()) player.play(mix, 0, t(m.title)) else AppGraph.instance.toast(t("Couldn't build this mix right now"))
                        }
                        Unit
                    }
                    when (moodLook) {
                        1 -> MoodTile(m, busy, go)
                        2 -> MoodPill(m, busy, go)
                        3 -> MoodGlow(m, busy, go)
                        else -> MoodCard(m, busy, go)
                    }
                }
            }
            EdgeArrows(state)
        }
    }
}

// TODO pick one
var moodLook = 0

@Composable
private fun MoodCard(m: Mood, busy: String?, go: () -> Unit) {
    Box(
        Modifier.size(132.dp, 84.dp).clip(pxRound(18.dp))
            .background(Brush.linearGradient(listOf(Color(m.a), Color(m.b))))
            .clickable(enabled = busy == null, onClick = go)
            .padding(12.dp),
    ) {
        Box(Modifier.align(Alignment.TopEnd).size(30.dp).clip(pxCircle).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(m.icon, null, Modifier.size(18.dp), tint = Color.White)
        }
        Text(t(m.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.align(Alignment.BottomStart))
        if (busy == m.title) CircularProgressIndicator(Modifier.align(Alignment.TopStart).size(18.dp), color = Color.White, strokeWidth = 2.dp)
    }
}

// A: square poster, huge tilted icon bleeding off the corner
@Composable
private fun MoodTile(m: Mood, busy: String?, go: () -> Unit) {
    Box(
        Modifier.size(124.dp).clip(pxRound(20.dp))
            .background(Brush.verticalGradient(listOf(Color(m.b), Color(m.a))))
            .clickable(enabled = busy == null, onClick = go),
    ) {
        Icon(
            m.icon, null,
            Modifier.align(Alignment.BottomEnd).offset(18.dp, 14.dp).size(86.dp).rotate(-18f),
            tint = Color.White.copy(alpha = 0.28f),
        )
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.25f), 0.5f to Color.Transparent)))
        Text(
            t(m.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 2,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        )
        if (busy == m.title) CircularProgressIndicator(Modifier.align(Alignment.BottomStart).padding(12.dp).size(18.dp), color = Color.White, strokeWidth = 2.dp)
    }
}

// B: compact pills on the theme's surface, color only in the icon dot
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

// C: dark card with the mood's color glowing out of a corner
@Composable
private fun MoodGlow(m: Mood, busy: String?, go: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val glow = Color(m.b)
    Box(
        Modifier.size(150.dp, 92.dp).clip(pxRound(18.dp))
            .background(cs.surfaceContainer)
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 0.9f), radius = size.width, center = Offset(size.width, 0f))
                drawCircle(Brush.radialGradient(listOf(Color(m.a).copy(alpha = 0.35f), Color.Transparent), center = Offset(0f, size.height), radius = size.width * 0.6f), radius = size.width, center = Offset(0f, size.height))
            }
            .border(1.dp, glow.copy(alpha = 0.3f), pxRound(18.dp))
            .clickable(enabled = busy == null, onClick = go)
            .padding(12.dp),
    ) {
        if (busy == m.title) CircularProgressIndicator(Modifier.align(Alignment.TopStart).size(22.dp), color = glow, strokeWidth = 2.dp)
        else Icon(m.icon, null, Modifier.align(Alignment.TopStart).size(24.dp), tint = glow)
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(t(m.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cs.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(t("Mix"), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}
