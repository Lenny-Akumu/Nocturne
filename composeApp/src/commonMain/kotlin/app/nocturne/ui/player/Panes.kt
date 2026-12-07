package app.nocturne.ui.player

import app.nocturne.data.enabled
import app.nocturne.data.on
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.components.rowMotion
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.rounded.Fullscreen
import app.nocturne.i18n.t
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.IosShare
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Translate
import app.nocturne.ui.kit.CircularProgressIndicator
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.nocturne.ui.kit.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.data.LyricsAlign
import app.nocturne.source.Lyrics
import app.nocturne.ui.components.MessageBox
import app.nocturne.model.Track
import app.nocturne.ui.components.TrackMenuContext
import app.nocturne.ui.components.TrackRow

@Composable
fun LyricsView() {
    val graph = AppGraph.instance
    val state by graph.player.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val track = state.current ?: return
    var lyrics by remember(track.key) { mutableStateOf<Lyrics?>(null) }
    var loading by remember(track.key) { mutableStateOf(true) }

    LaunchedEffect(track.key) {
        loading = true
        lyrics = runCatching { graph.lyrics.lyrics(track) }.getOrNull()
        loading = false
    }
    val target = app.nocturne.i18n.I18n.lang
    var translated by remember(track.key) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(lyrics, settings.lyricsTranslate, target) {
        translated = null
        val l = lyrics ?: return@LaunchedEffect
        if (!settings.lyricsTranslate || !app.nocturne.data.Feature.TRANSLATE.enabled) return@LaunchedEffect
        val src = l.synced?.takeIf { it.isNotEmpty() }?.map { it.text } ?: l.plain?.lines() ?: return@LaunchedEffect
        translated = graph.translator.lines(src, target)
        if (translated != null) app.nocturne.data.Achievements.unlock("translated")
    }
    var timingFor by remember { mutableStateOf<Track?>(null) }
    var card by remember(track.key) { mutableStateOf<Int?>(null) }
    timingFor?.let { tt ->
        LyricsTimingDialog(tt, if (tt.key == track.key) lyrics else null) {
            timingFor = null
            lyrics = null
            loading = true
            graph.scope.launch { lyrics = runCatching { graph.lyrics.lyrics(track) }.getOrNull(); loading = false }
        }
    }
    val cardLines = remember(lyrics) {
        lyrics?.synced?.takeIf { it.isNotEmpty() }?.map { it.text }?.filter { it.isNotBlank() }
            ?: lyrics?.plain?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    }
    card?.let { i -> LyricCardDialog(track, cardLines, i) { card = null } }
    val canTranslate = app.nocturne.data.Feature.TRANSLATE.on()
    val canSync = app.nocturne.data.Feature.LYRICS_SYNC.on()
    val canCard = app.nocturne.data.Feature.LYRICS_CARD.on()
    val canKaraoke = app.nocturne.data.Feature.KARAOKE.on()
    val translateButton: @Composable () -> Unit = {
        if (canTranslate) IconButton(onClick = { graph.settings.update { it.copy(lyricsTranslate = !it.lyricsTranslate) } }) {
            Icon(Icons.Rounded.Translate, t("Translate lyrics"), tint = if (settings.lyricsTranslate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val toolButtons: @Composable () -> Unit = {
        if (canCard && cardLines.isNotEmpty()) IconButton(onClick = { card = -1 }) {
            Icon(Icons.Rounded.IosShare, t("Lyrics card"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (canSync) IconButton(onClick = { timingFor = track }) {
            Icon(Icons.Rounded.AvTimer, t("Sync lyrics"), tint = if (graph.lyrics.hasOwnTiming(track)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    val align = if (settings.lyricsAlign == LyricsAlign.CENTER) TextAlign.Center else TextAlign.Start
    val l = lyrics
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        (l == null || l.isEmpty) && wantsLiveText(track) -> Box(Modifier.fillMaxSize()) {
            LiveTranscriptView(track)
            Row(Modifier.align(Alignment.TopEnd)) { toolButtons() }
        }
        l == null || l.isEmpty -> Box(Modifier.fillMaxSize()) {
            MessageBox(Icons.Rounded.Lyrics, "No lyrics found", "We couldn't find lyrics for this song.")
            Row(Modifier.align(Alignment.TopEnd)) { toolButtons() }
        }
        !l.synced.isNullOrEmpty() -> {
            val lines = l.synced
            val listState = rememberLazyListState()
            val current = lines.indexOfLast { it.timeMs <= app.nocturne.AppGraph.instance.player.heardMs(state.positionMs) + 300 }.coerceAtLeast(0)
            LaunchedEffect(current) {
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == current }) listState.scrollToItem(current)
                val info = listState.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.index == current } ?: return@LaunchedEffect
                val target = info.viewportStartOffset + info.viewportSize.height / 3
                listState.animateScrollBy((item.offset - target).toFloat())
            }
            var karaoke by remember { mutableStateOf(false) }
            if (karaoke) KaraokeDialog(lines) { karaoke = false }
            BoxWithConstraints(Modifier.fillMaxSize()) {
            val edge = maxHeight / 2
            Row(Modifier.align(Alignment.TopEnd).zIndex(1f)) {
                toolButtons()
                translateButton()
                if (canKaraoke) IconButton(onClick = { karaoke = true }) {
                    Icon(Icons.Rounded.Fullscreen, "Karaoke", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            BarLazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = edge / 2, bottom = edge)) {
                itemsIndexed(lines) { i, line ->
                    val active = i == current
                    val alpha by animateFloatAsState(if (active) 1f else if (i < current) 0.35f else 0.5f, label = "a")
                    val color by animateColorAsState(if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "c")
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .combinedClickable(
                                onClick = { graph.player.seekTo(line.timeMs) },
                                onLongClick = { if (canCard) card = cardLines.indexOf(line.text) },
                            )
                            .alpha(alpha)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Text(
                            line.text.ifBlank { "♪" },
                            fontSize = settings.lyricsTextSize.sp,
                            lineHeight = (settings.lyricsTextSize * 1.25f).sp,
                            fontWeight = FontWeight.Bold,
                            color = color,
                            textAlign = align,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        translated?.getOrNull(i)?.takeIf { it.isNotBlank() }?.let {
                            Text(it, fontSize = (settings.lyricsTextSize * 0.62f).sp, lineHeight = (settings.lyricsTextSize * 0.8f).sp,
                                color = color.copy(alpha = 0.75f), textAlign = align, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
                        }
                    }
                }
            }
            }
        }
        else -> Box(Modifier.fillMaxSize()) {
            val tr = translated
            if (tr == null) Text(
                l.plain.orEmpty(),
                fontSize = (settings.lyricsTextSize * 0.75f).sp,
                lineHeight = (settings.lyricsTextSize * 1.1f).sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = align,
                modifier = Modifier.fillMaxSize().scrollWithBar(rememberScrollState()).padding(vertical = 24.dp),
            ) else Column(Modifier.fillMaxSize().scrollWithBar(rememberScrollState()).padding(vertical = 24.dp)) {
                l.plain.orEmpty().lines().forEachIndexed { i, line ->
                    Text(line, fontSize = (settings.lyricsTextSize * 0.75f).sp, lineHeight = (settings.lyricsTextSize * 1.1f).sp,
                        fontWeight = FontWeight.SemiBold, textAlign = align, modifier = Modifier.fillMaxWidth())
                    tr.getOrNull(i)?.takeIf { it.isNotBlank() }?.let {
                        Text(it, fontSize = (settings.lyricsTextSize * 0.55f).sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = align, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
                    }
                }
            }
            Row(Modifier.align(Alignment.TopEnd)) { toolButtons(); translateButton() }
        }
    }
}

@Composable
fun QueueView() {
    val graph = AppGraph.instance
    val state by graph.player.state.collectAsState()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 1).coerceAtLeast(0))
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(t("Up next"), style = MaterialTheme.typography.titleLarge)
                Text(t("%s songs", state.queue.size) + (state.queueTitle?.let { " • $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(onClick = graph.player::clearQueue) { Icon(Icons.Rounded.ClearAll, "Clear queue") }
        }
        val settings by graph.settings.state.collectAsState()
        val queue = remember(state.queue) { state.queue.toList() }
        val keys = remember(queue) { app.nocturne.ui.components.occurrenceKeys(queue) }
        app.nocturne.ui.components.JumpBox(listState, state.index) {
        BarLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(queue, key = { i, qt -> keys.getOrNull(i) ?: "late:${qt.key}@$i" }) { i, qt ->
                val dim by androidx.compose.animation.core.animateFloatAsState(if (i < state.index) 0.5f else 1f, label = "played")
                androidx.compose.foundation.layout.Box(rowMotion().alpha(dim)) {
                    TrackRow(
                        qt,
                        onClick = { graph.player.skipTo(i) },
                        menuContext = TrackMenuContext(queueIndex = i),
                    )
                    // smart shuffle picks carry a small star
                    if (qt.key in state.smartPicks) SparkleStar(MaterialTheme.colorScheme.primary, Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 6.dp).size(12.dp))
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AllInclusive, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(t("Autoplay"), style = MaterialTheme.typography.titleSmall)
                        Text(
                            t("Keep playing similar songs when the queue ends"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = settings.autoplayRadio, onCheckedChange = { v ->
                        graph.settings.update { it.copy(autoplayRadio = v) }
                        if (v) graph.player.ensureAutoplay()
                    })
                }
            }
        }
        }
    }
}
