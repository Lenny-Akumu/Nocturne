package app.nocturne.ui.screens

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import app.nocturne.ui.encodePng
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.data.RecapKind
import app.nocturne.data.RecapPeriod
import app.nocturne.data.Recaps
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.ui.Screen
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.components.MessageBox
import app.nocturne.ui.components.TrackRow
import app.nocturne.ui.kit.FilledTonalButton
import app.nocturne.ui.kit.Icon

private val MONTH_GRADS = listOf(
    listOf(Color(0xFF1B2B6B), Color(0xFF5B8CFF)), listOf(Color(0xFF3B1E54), Color(0xFFE0915A)), listOf(Color(0xFF0F4C4C), Color(0xFF3DDC97)),
    listOf(Color(0xFF4A1238), Color(0xFFFF5C8A)), listOf(Color(0xFF2B1666), Color(0xFF9B6BFF)), listOf(Color(0xFF4A2A06), Color(0xFFFFB547)),
)
private val SEASON_GRADS = listOf(
    listOf(Color(0xFF0E2A55), Color(0xFF9AD0FF)), listOf(Color(0xFF14512E), Color(0xFFB8F27A)),
    listOf(Color(0xFF6B2A0A), Color(0xFFFFC24B)), listOf(Color(0xFF5A1A0A), Color(0xFFE86A2A)),
)
private val YEAR_GRAD = listOf(Color(0xFF1A0B3D), Color(0xFF7B4DF0), Color(0xFFFF7AD9))

private fun grad(p: RecapPeriod) = when (p.kind) {
    RecapKind.MONTH -> MONTH_GRADS[(p.n - 1) % MONTH_GRADS.size]
    RecapKind.SEASON -> SEASON_GRADS[p.n]
    RecapKind.YEAR -> YEAR_GRAD
}

private fun label(p: RecapPeriod) = Recaps.title(p) { t(it) }

@Composable
private fun Header(title: String) {
    val nav = AppGraph.instance.navigator
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (nav.canGoBack) IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("Back")) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Every month, season and year you listened in. */
@Composable
fun RecapsScreen(padding: PaddingValues) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val all = remember(library.plays.size, library.recapArchive.size) { Recaps.available(graph.library) }
    BarLazyColumn(contentPadding = padding) {
        item { Header(t("Recap")) }
        if (all.isEmpty()) {
            item { MessageBox(Icons.Rounded.BarChart, "No Recap yet", "Listen to some music and your Recap will show up here.") }
            return@BarLazyColumn
        }
        for ((kind, name) in listOf(RecapKind.YEAR to "Years", RecapKind.SEASON to "Seasons", RecapKind.MONTH to "Months")) {
            val list = all.filter { it.kind == kind }
            if (list.isEmpty()) continue
            item { Text(t(name), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 8.dp)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.id }) { p -> PeriodCard(p) }
                }
            }
        }
    }
}

@Composable
private fun PeriodCard(p: RecapPeriod) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val r = remember(p, library.plays.size) { Recaps.compute(p, graph.library) }
    val shape = pxRound(22.dp)
    Column(
        Modifier.width(if (p.kind == RecapKind.YEAR) 220.dp else 176.dp).clip(shape)
            .background(Brush.linearGradient(grad(p)))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable { graph.navigator.push(Screen.Recap(p.id)) }
            .padding(14.dp),
    ) {
        Text(label(p), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(
            if (Recaps.isCurrent(p)) t("So far") else t("%s min", r.minutes),
            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
            r.tracks.take(4).forEach { (tr, _) ->
                Artwork(tr.artworkUrl, Modifier.size(44.dp).border(2.dp, Color.Black.copy(alpha = 0.3f), pxRound(11.dp)), pxRound(11.dp))
            }
        }
    }
}

/** One period's Wrapped: big numbers, top artists, and the top songs as a playlist. */
@Composable
fun RecapScreen(id: String, padding: PaddingValues) {
    val graph = AppGraph.instance
    val p = remember(id) { RecapPeriod.parse(id) } ?: return
    val library by graph.library.state.collectAsState()
    val r = remember(p, library.plays.size, library.recapArchive.size) { Recaps.compute(p, graph.library) }
    val title = label(p)
    val name = t("Recap %s", title)
    val tracks = r.tracks.map { it.first }
    BarLazyColumn(contentPadding = padding) {
        item { Header(name) }
        item {
            val shape = pxRound(28.dp)
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(shape)
                    .background(Brush.linearGradient(grad(p))).border(1.dp, Color.White.copy(alpha = 0.14f), shape).padding(22.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        (if (p.kind == RecapKind.YEAR) t("Wrapped") else t("Recap")).uppercase() + if (Recaps.isCurrent(p)) " · " + t("So far").uppercase() else "",
                        color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                    )
                }
                Text(title, color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Big("${r.minutes}", t("minutes"))
                    Big("${r.plays}", t("plays"))
                    Big("${r.tracks.size}", t("songs"))
                }
                r.tracks.firstOrNull()?.let { (top, n) ->
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(pxRound(18.dp)).background(Color.Black.copy(alpha = 0.22f))
                            .clickable { graph.player.play(tracks, 0, name) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(top.artworkUrl, Modifier.size(64.dp), pxRound(12.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(t("Your top song"), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                            Text(top.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t("%s plays", n), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                r.artists.firstOrNull()?.let { (artist, n) ->
                    Spacer(Modifier.height(10.dp))
                    Text(t("Top artist: %s", artist) + " · " + t("%s plays", n), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (tracks.isNotEmpty()) item { PlaylistButtons(name, tracks, showOpen = true, subtitle = title) }
        item {
            var story by remember { mutableStateOf(false) }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { story = true }, enabled = r.plays > 0) {
                    Icon(Icons.Rounded.IosShare, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Share as a story"))
                }
            }
            if (story) RecapStoryDialog(r, title, p) { story = false }
        }
        if (r.peakHour != null || r.topDay != null || r.newArtists.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                r.peakHour?.let { h -> Fact(Icons.Rounded.Schedule, t("Your hour"), t(hourName(h)) + " · " + "%02d:00".fmt(h)) }
                r.topDay?.let { (day, min) -> Fact(Icons.Rounded.CalendarMonth, t("Biggest day"), Recaps.dayLabel(day) { t(it) } + " · " + t("%s minutes", min)) }
                if (r.newArtists.isNotEmpty()) Fact(Icons.Rounded.NewReleases, t("New to you"), t("%s artists for the first time", r.newArtists.size) + ": " + r.newArtists.take(3).joinToString(", "))
            }
        }
        if (r.artists.size > 1) {
            item { Text(t("Top artists"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 8.dp)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(r.artists.take(10)) { (artist, n) ->
                        val art = r.tracks.firstOrNull { (tr, _) -> tr.artists.any { it.name == artist } }?.first?.artworkUrl
                        Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Artwork(art, Modifier.size(88.dp), pxCircle)
                            Spacer(Modifier.height(6.dp))
                            Text(artist, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t("%s plays", n), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (tracks.isNotEmpty()) {
            item { Text(t("Top songs"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 4.dp)) }
            items(r.tracks.take(50).size) { i ->
                val (track, n) = r.tracks[i]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).padding(start = 4.dp)) { TrackRow(track, onClick = { graph.player.play(tracks, i, name) }, index = i + 1) }
                    Text("×$n", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.padding(end = 18.dp))
                }
            }
        }
    }
}

@Composable
private fun Big(value: String, caption: String) {
    Column {
        Text(value, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text(caption, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PlaylistButtons(name: String, tracks: List<Track>, showOpen: Boolean = false, subtitle: String = "") {
    val graph = AppGraph.instance
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(onClick = { graph.player.play(tracks, 0, name) }) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(t("Play"))
        }
        FilledTonalButton(onClick = { graph.player.play(tracks, 0, name, shuffle = true) }) {
            Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
        }
        var saved by androidx.compose.runtime.remember(name, tracks) { androidx.compose.runtime.mutableStateOf(false) }
        FilledTonalButton(enabled = !saved, onClick = {
            saved = true
            graph.library.createPlaylist(name, tracks)
            graph.toast(t("Saved to your playlists"))
        }) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(t("Save"))
        }
        if (showOpen) FilledTonalButton(onClick = { graph.navigator.push(Screen.Tracks(name, subtitle, tracks)) }) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(18.dp))
        }
    }
}

/** A made-up playlist (Recap, Time capsule): play it, shuffle it or keep it. */
@Composable
fun TracksScreen(s: Screen.Tracks, padding: PaddingValues) {
    val graph = AppGraph.instance
    BarLazyColumn(contentPadding = padding) {
        item { Header(s.title) }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(112.dp).clip(pxRound(18.dp))) {
                    val arts = s.tracks.mapNotNull { it.artworkUrl }.distinct().take(4)
                    if (arts.size < 4) Artwork(arts.firstOrNull(), Modifier.size(112.dp), pxRound(18.dp))
                    else Column {
                        arts.chunked(2).forEach { row -> Row { row.forEach { Artwork(it, Modifier.size(56.dp), pxRound(0.dp)) } } }
                    }
                }
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(s.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(s.subtitle, t("%s songs", s.tracks.size)).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { PlaylistButtons(s.title, s.tracks) }
        items(s.tracks.size) { i ->
            TrackRow(s.tracks[i], onClick = { graph.player.play(s.tracks, i, s.title) }, modifier = Modifier.padding(start = 4.dp), index = i + 1)
        }
    }
}

/** Home card at the start of a month (and in December for the year): your Recap is ready. */
@Composable
fun RecapReadyCard(modifier: Modifier = Modifier) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val (month, day) = remember { app.nocturne.currentMonthDay() }
    val now = remember { Recaps.currentMonth() }
    val p = when {
        month == 12 -> RecapPeriod(RecapKind.YEAR, now / 12)
        day <= 7 -> (now - 1).let { RecapPeriod(RecapKind.MONTH, it / 12, it % 12 + 1) }
        else -> return
    }
    if (settings.recapDismissed == p.id) return
    val r = remember(p, library.plays.size) { Recaps.compute(p, graph.library) }
    if (r.plays < 10) return
    val shape = pxRound(22.dp)
    Box(
        modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(grad(p))).border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable { graph.navigator.push(Screen.Recap(p.id)) }.padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.width(6.dp))
                    Text((if (p.kind == RecapKind.YEAR) t("Wrapped") else t("Recap")).uppercase(), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                Spacer(Modifier.size(6.dp))
                Text(t("Your %s is ready", label(p)), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(t("%s min", r.minutes), r.artists.firstOrNull()?.let { t("Top artist: %s", it.first) }).joinToString(" · "),
                    color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    r.tracks.take(5).forEach { (tr, _) -> Artwork(tr.artworkUrl, Modifier.size(40.dp).border(2.dp, Color.Black.copy(alpha = 0.3f), pxRound(10.dp)), pxRound(10.dp)) }
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).size(28.dp).clip(pxCircle)
                .clickable { graph.settings.update { it.copy(recapDismissed = p.id) } },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Close, t("Hide"), Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.7f)) }
    }
}

/** Profile entry to every Recap. */
@Composable
fun RecapEntry() {
    val graph = AppGraph.instance
    val shape = pxRound(20.dp)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(YEAR_GRAD)).clickable { graph.navigator.push(Screen.Recaps) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(28.dp), tint = Color.White)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(t("Recap"), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(t("Your months, seasons and years in music"), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun String.fmt(h: Int) = replace("%02d", h.toString().padStart(2, '0'))

private fun hourName(h: Int) = when (h) {
    in 5..11 -> "Morning listener"
    in 12..17 -> "Afternoon listener"
    in 18..22 -> "Evening listener"
    else -> "Night owl"
}

@Composable
private fun Fact(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().clip(pxRound(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// 9:16 card for Instagram / Telegram stories, drawn once on screen and saved from that layer.
@Composable
private fun RecapStoryDialog(r: app.nocturne.data.RecapResult, title: String, p: RecapPeriod, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.width(300.dp).aspectRatio(9f / 16f)
                    .drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }
                    .clip(pxRound(24.dp)).background(Brush.linearGradient(grad(p))).padding(22.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        app.nocturne.ui.NocturneLogo(Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(((if (p.kind == RecapKind.YEAR) t("Wrapped") else t("Recap")) + " · " + title).uppercase(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                    Spacer(Modifier.height(18.dp))
                    r.tracks.firstOrNull()?.let { (top, _) ->
                        Artwork(top.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f), pxRound(18.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(t("Your top song"), color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                        Text(top.title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(top.artistNames, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Big("${r.minutes}", t("minutes"))
                        Big("${r.plays}", t("plays"))
                    }
                    Spacer(Modifier.height(10.dp))
                    r.artists.take(3).forEachIndexed { i, (a, _) ->
                        Text("${i + 1}. $a", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Nocturne", color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onDismiss) { Text(t("Cancel")) }
                FilledTonalButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val name = "Nocturne " + title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        val where = runCatching { app.nocturne.ui.shareImage(layer.toImageBitmap().encodePng(), name) }
                            .onFailure { graph.toast(t("Couldn't make the picture")) }.getOrNull()
                        where?.let { graph.toast(t("Saved to %s", it)) }
                        busy = false
                        if (where != null || app.nocturne.platformKind != app.nocturne.PlatformKind.DESKTOP) onDismiss()
                    }
                }) { Icon(Icons.Rounded.IosShare, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Share")) }
            }
        }
    }
}
