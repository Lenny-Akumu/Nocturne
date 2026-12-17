package app.nocturne.ui

import app.nocturne.model.collapseNonWord
import app.nocturne.ui.components.trackMenuClick
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.ui.components.displayTitle
import app.nocturne.BuildInfo
import app.nocturne.i18n.t
import app.nocturne.player.RepeatMode
import app.nocturne.source.Lyrics
import app.nocturne.ui.components.Artwork

/** Arch design (desktop, wide): a terminal-style layout of titled boxes, keyboard-first. */
@Composable
internal fun ArchShell(top: Dp, onExpand: () -> Unit) {
    val graph = AppGraph.instance
    val nav = graph.navigator
    val cs = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val compact = maxWidth < 1000.dp
    val sideWidth = if (maxWidth < 1250.dp) 270.dp else 320.dp
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = top + 10.dp, bottom = 12.dp)) {
        ArchHeader()
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val sideWide = graph.settings.state.collectAsState().value.sideMenuWide
            SideSwitch(sideWide) { w ->
                if (w) TuiBox("[1] tree", Modifier.width(if (compact) 220.dp else 260.dp).fillMaxHeight()) { TreeNav() }
                else TuiBox("[1]", Modifier.width(58.dp).fillMaxHeight(), pad = false) { KeyStrip() }
            }
            val title = (sideTabs + settingsTab).firstOrNull { it.screen == nav.currentTab }?.label ?: "Nocturne"
            TuiBox("[3] ${t(title).lowercase()}", Modifier.weight(1f).fillMaxHeight(), focused = true, pad = false) {
                ScreenHost(PaddingValues(top = 4.dp, bottom = 12.dp))
            }
            if (!compact) Column(Modifier.width(sideWidth).fillMaxHeight()) {
                ArchNow(onExpand)
                ArchLyrics(Modifier.weight(1f).fillMaxWidth())
            }
        }
        ArchPlayback()
    }
    }
}

@Composable
private fun ArchHeader() {
    val cs = MaterialTheme.colorScheme
    val wall = app.nocturne.data.AppBackground.state.collectAsState().value != null
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        .then(if (wall) Modifier.background(cs.background.copy(alpha = 0.82f)).padding(horizontal = 6.dp) else Modifier)) {
        Text("▞▚ nocturne", style = MaterialTheme.typography.titleLarge, color = cs.primary)
        Spacer(Modifier.width(16.dp))
        Text("${BuildInfo.VERSION} · tui", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = archGreen())) { append("● youtube  ") }
                withStyle(SpanStyle(color = cs.tertiary)) { append("● spotify  ") }
                withStyle(SpanStyle(color = cs.secondary)) { append("● soundcloud") }
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Box with its title cut into the top border, like a TUI pane. */
@Composable
internal fun TuiBox(
    title: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    focused: Boolean = false,
    pad: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.padding(top = 10.dp)) {
        Box(Modifier.matchParentSize().background(cs.background.copy(alpha = 0.82f)).border(1.dp, if (focused) cs.primary.copy(alpha = 0.7f) else cs.outline))
        Box(Modifier.fillMaxWidth().padding(if (pad) PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp) else PaddingValues(top = 12.dp, start = 1.dp, end = 1.dp, bottom = 1.dp)), content = content)
        Text(
            title, style = MaterialTheme.typography.labelLarge, color = cs.secondary,
            modifier = Modifier.offset(x = 12.dp, y = (-10).dp).background(cs.background).padding(horizontal = 6.dp),
        )
    }
}

@Composable
private fun TuiRow(label: String, selected: Boolean, key: String = "", dim: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(if (selected) cs.surfaceContainerHigh else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            (if (selected) "> " else "  ") + label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = when { selected -> cs.primary; dim -> cs.onSurfaceVariant; else -> cs.onSurface }, modifier = Modifier.weight(1f),
        )
        if (key.isNotEmpty()) Text(key, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
    }
}

@Composable
private fun ArchNow(onExpand: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val player by AppGraph.instance.player.state.collectAsState()
    val track = player.current
    TuiBox("[4] ${t("now")}") {
        Column(Modifier.trackMenuClick(track, onClick = onExpand)) {
            Artwork(track?.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f), RectangleShape)
            Spacer(Modifier.height(10.dp))
            if (track == null) Text(t("Nothing playing"), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            else {
                Text(track.title, color = cs.primary, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(track.artistNames, track.album).joinToString(" — "), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("♪ " + track.source.label, color = cs.tertiary, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ArchLyrics(modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val graph = AppGraph.instance
    val player by graph.player.state.collectAsState()
    val track = player.current
    var lyrics by remember(track?.key) { mutableStateOf<Lyrics?>(null) }
    LaunchedEffect(track?.key) { lyrics = track?.let { runCatching { graph.lyrics.lyrics(it) }.getOrNull() } }
    TuiBox("[5] ${t("lyrics")}", modifier) {
        val synced = lyrics?.synced?.takeIf { it.isNotEmpty() }
        // (text, is current, time to seek to)
        val lines: List<Triple<String, Boolean, Long?>> = when {
            synced != null -> {
                val at = synced.indexOfLast { it.timeMs <= app.nocturne.AppGraph.instance.player.heardMs(player.positionMs) }.coerceAtLeast(0)
                (maxOf(0, at - 3)..minOf(synced.lastIndex, at + 6)).map { Triple(synced[it].text, it == at, synced[it].timeMs) }
            }
            !lyrics?.plain.isNullOrBlank() -> lyrics!!.plain!!.lines().take(14).map { Triple(it, false, null) }
            else -> listOf(Triple(if (track == null) "" else t("No lyrics"), false, null))
        }
        Column {
            lines.forEach { (text, now, at) ->
                Text(
                    if (now) "» $text «" else text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = if (now) cs.primary else cs.onSurfaceVariant,
                    modifier = if (at != null) Modifier.fillMaxWidth().clickable { graph.player.seekTo(at) } else Modifier,
                )
            }
        }
    }
}

@Composable
private fun ArchPlayback() {
    val cs = MaterialTheme.colorScheme
    val graph = AppGraph.instance
    val p = graph.player
    val player by p.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    TuiBox("[${t("playback")}]", Modifier.fillMaxWidth().trackMenuClick(player.current) { graph.navigator.playerExpanded = true }) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (player.isBuffering) spinnerFrame() else if (player.isPlaying) "❚❚" else "▶", color = archGreen(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clickable { p.toggle() }.padding(end = 6.dp))
                Text("⏮", color = cs.onSurface, modifier = Modifier.clickable { p.previous() }.padding(horizontal = 4.dp))
                Text("⏭", color = cs.onSurface, modifier = Modifier.clickable { p.next() }.padding(horizontal = 4.dp))
                Text(" " + mmss(player.positionMs) + " ", style = MaterialTheme.typography.bodyMedium)
                SeekLine(player.positionMs, player.durationMs, Modifier.weight(1f)) { p.seekTo(it) }
                Text(" " + mmss(player.durationMs) + "   ", style = MaterialTheme.typography.bodyMedium)
                Text(t("vol") + " ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                app.nocturne.ui.player.BlockMeter(settings.volume, { p.setVolume(it) }, cs.tertiary, cs.outline.copy(alpha = 0.5f), Modifier.width(110.dp), cells = 10)
                Text(" ${(settings.volume * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Text(if (player.smartShuffle) "  ⇄✦" else "  ⇄", color = if (player.shuffle) cs.secondary else cs.onSurfaceVariant, modifier = Modifier.clickable { p.toggleShuffle() })
                Text(" " + if (player.repeat == RepeatMode.ONE) "⟳¹" else "⟳", color = if (player.repeat != RepeatMode.OFF) cs.secondary else cs.onSurfaceVariant, modifier = Modifier.clickable { p.cycleRepeat() })
            }
            Text(
                buildAnnotatedString {
                    listOf("space" to "play", "←→" to "seek", "⇧←→" to "next/prev", "↑↓" to "vol", "l" to "like", "s" to "shuffle", "r" to "repeat", "/" to "search", "esc" to "back").forEach { (k, v) ->
                        withStyle(SpanStyle(color = cs.onSurfaceVariant)) { append(k) }
                        append(" ")
                        withStyle(SpanStyle(color = cs.onSurface)) { append(t(v)) }
                        append("   ")
                    }
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
internal fun SeekLine(pos: Long, dur: Long, modifier: Modifier, onSeek: (Long) -> Unit) {
    @Suppress("NAME_SHADOWING") val pos = app.nocturne.ui.player.glide(pos, dur)
    val cs = MaterialTheme.colorScheme
    val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    var drag by remember { mutableStateOf<Float?>(null) }
    Canvas(
        modifier.height(16.dp)
            .pointerInput(dur) { detectTapGestures { o -> if (dur > 0) onSeek((o.x / size.width * dur).toLong()) } }
            .pointerInput(dur) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = it.x / size.width },
                    onDragEnd = { drag?.let { f -> if (dur > 0) onSeek((f.coerceIn(0f, 1f) * dur).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, _ -> drag = change.position.x / size.width }
            },
    ) {
        val f = (drag ?: frac).coerceIn(0f, 1f)
        val y = size.height / 2
        val x = size.width * f
        drawLine(cs.outline, Offset(x, y), Offset(size.width, y), 1.5.dp.toPx())
        drawLine(cs.primary, Offset(0f, y), Offset(x, y), 2.dp.toPx())
        drawCircle(cs.primary, 4.dp.toPx(), Offset(x, y))
    }
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "${(s / 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}"
}

// expanded: the menu as a `tree` listing, recent playlists inside the library folder
@Composable
private fun TreeNav() {
    val nav = AppGraph.instance.navigator
    val cs = MaterialTheme.colorScheme
    val tabs = sideTabs + settingsTab
    val lists = recentPlaylists()
    Column(Modifier.fillMaxHeight()) {
        Text("~/nocturne", style = MaterialTheme.typography.bodyMedium, color = cs.secondary, modifier = Modifier.padding(bottom = 6.dp))
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val room = if (tabs.none { it.screen == Screen.Library }) 0
                else ((maxHeight - 22.dp * (tabs.size + 2)) / 22.dp).toInt().coerceIn(0, 4).coerceAtMost(lists.size)
            Column {
                tabs.forEachIndexed { i, tab ->
                    val last = i == tabs.lastIndex
                    val on = nav.currentTab == tab.screen
                    TreeLine(if (last) "└── " else "├── ", t(tab.label).lowercase() + "/", on) { nav.selectTab(tab.screen) }
                    if (tab.screen == Screen.Library) lists.take(room).forEachIndexed { j, r ->
                        val name = r.ref.displayTitle().lowercase().collapseNonWord("_").take(22) + ".m3u"
                        TreeLine((if (last) "    " else "│   ") + (if (j == room - 1) "└── " else "├── "), name, false, count = r.count) { openList(r) }
                    }
                }
                Text("${tabs.size} dirs, $room files", style = MaterialTheme.typography.bodyMedium, color = archGreen(), modifier = Modifier.padding(top = 10.dp))
            }
        }
        Text("[«] " + t("Collapse menu").lowercase(), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().clickable { SideMenu.toggle() }.padding(vertical = 4.dp))
    }
}

@Composable
private fun TreeLine(branch: String, name: String, on: Boolean, count: Int = 0, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(22.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(branch, style = MaterialTheme.typography.bodyMedium, color = cs.outline, maxLines = 1, softWrap = false)
        Text(
            name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (on) cs.background else cs.onSurface,
            modifier = Modifier.weight(1f, fill = false).background(if (on) cs.primary else Color.Transparent).padding(horizontal = 2.dp),
        )
        if (count > 0) Text(" $count", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1)
    }
}

// collapsed: one key per row, the active one in reverse video
@Composable
private fun KeyStrip() {
    val nav = AppGraph.instance.navigator
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        @Composable
        fun key(tab: Tab) {
            val on = nav.currentTab == tab.screen
            Box(
                Modifier.padding(vertical = 2.dp).size(40.dp, 34.dp).background(if (on) cs.primary else Color.Transparent).clickable { nav.selectTab(tab.screen) },
                contentAlignment = Alignment.Center,
            ) { app.nocturne.ui.kit.Icon(if (on) tab.selectedIcon else tab.icon, t(tab.label), Modifier.size(18.dp), tint = if (on) cs.background else cs.onSurface) }
        }
        sideTabs.forEach { key(it) }
        Spacer(Modifier.weight(1f))
        key(settingsTab)
        Text("[»]", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.clickable { SideMenu.toggle() }.padding(6.dp))
    }
}

// gruvbox green that stays readable on the light cream background too
@Composable
internal fun archGreen(): Color = if (app.nocturne.ui.theme.LocalDarkTheme.current) Color(0xFFB8BB26) else Color(0xFF79740E)
