package app.nocturne.ui.player

import app.nocturne.data.enabled
import app.nocturne.data.on
import app.nocturne.ui.components.BarLazyColumn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import app.nocturne.ui.components.onRightClick
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Airplay
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.data.DesignStyle
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.player.RepeatMode
import app.nocturne.source.Lyrics
import app.nocturne.ui.Cava
import app.nocturne.ui.GlassPane
import app.nocturne.ui.SeekLine
import app.nocturne.ui.TermBox
import app.nocturne.ui.TuiBox
import app.nocturne.ui.Wave
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.LocalTrackMenu
import app.nocturne.ui.components.MenuExtra
import app.nocturne.ui.components.TrackMenuContext
import app.nocturne.ui.kit.Icon
import kotlin.math.roundToInt

private val TPink get() = app.nocturne.ui.theme.StyledColors.accent ?: Color(0xFFF5C2E7)
private val TMauve = Color(0xFFCBA6F7)
private val TBlue = Color(0xFF89B4FA)
private val TSky = Color(0xFF89DCEB)
private val TGreen = Color(0xFFA6E3A1)
private val TPeach = Color(0xFFFAB387)
private val TRed = Color(0xFFF38BA8)
private val TYellow = Color(0xFFF9E2AF)
private val GYellow = Color(0xFFFABD2F)
private val GAqua = Color(0xFF8EC07C)
private val GGreen = Color(0xFFB8BB26)
private val GOrange get() = app.nocturne.ui.theme.StyledColors.accent ?: Color(0xFFFE8019)
private val GRed = Color(0xFFFB4934)
private val LPink get() = app.nocturne.ui.theme.StyledColors.accent ?: Color(0xFFFF5C7A)
private val LViolet = Color(0xFFB36BFF)

internal fun DesignStyle.hasOwnPlayer() = this == DesignStyle.LINUX || this == DesignStyle.ARCH || this == DesignStyle.TERMINAL

/** Backdrop for the styled players (drawn under the player content). */
@Composable
internal fun StyledPlayerBackground(style: DesignStyle, artwork: String?) {
    val cs = MaterialTheme.colorScheme
    when (style) {
        DesignStyle.LINUX -> {
            app.nocturne.ui.LinuxWallpaper(Modifier.fillMaxSize())
            app.nocturne.ui.BlurredArtwork(artwork, Modifier.fillMaxSize(), 90.dp, alpha = 0.45f)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        }
        else -> Box(Modifier.fillMaxSize().background(cs.background))
    }
}

@Composable
internal fun StyledPlayer(style: DesignStyle, onCollapse: () -> Unit) {
    when (style) {
        DesignStyle.LINUX -> LinuxPlayer(onCollapse)
        DesignStyle.ARCH -> ArchPlayer(onCollapse)
        else -> TerminalPlayer(onCollapse)
    }
}

// ---------- shared bits ----------

/** Tap, drag or scroll anywhere on the element to set a 0..1 value. */
private fun Modifier.dragValue(value: () -> Float, onChange: (Float) -> Unit): Modifier = this
    .pointerInput(Unit) { detectTapGestures { o -> onChange((o.x / size.width).coerceIn(0f, 1f)) } }
    .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> onChange((c.position.x / size.width).coerceIn(0f, 1f)) } }
    .pointerInput(Unit) {
        val own = LongArray(1)
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type != PointerEventType.Scroll || !app.nocturne.ui.WheelGuard.owns(e, own)) continue
                val dy = e.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                onChange((value() - dy * 0.05f).coerceIn(0f, 1f))
                e.changes.forEach { it.consume() }
            }
        }
    }

private fun Modifier.scrollVolume(): Modifier = pointerInput(Unit) {
    val own = LongArray(1)
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type != PointerEventType.Scroll || !app.nocturne.ui.WheelGuard.owns(e, own)) continue
            val dy = e.changes.firstOrNull()?.scrollDelta?.y ?: 0f
            setVolume((AppGraph.instance.settings.value.volume - dy * 0.05f).coerceIn(0f, 1f))
            e.changes.forEach { it.consume() }
        }
    }
}

/** ■■■■□□ cells you can click, drag or scroll. */
@Composable
internal fun BlockMeter(value: Float, onChange: (Float) -> Unit, on: Color, off: Color, modifier: Modifier = Modifier, cells: Int = 20) {
    // the gesture handlers live across recompositions, so read the latest value through state
    val cur by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    Canvas(modifier.height(14.dp).dragValue({ cur }, { change(it) })) {
        val cell = size.width / cells
        val filled = (value.coerceIn(0f, 1f) * cells + 0.001f).toInt()
        for (i in 0 until cells) drawRect(if (i < filled) on else off, Offset(i * cell, 1.dp.toPx()), Size(cell - 2.dp.toPx(), size.height - 2.dp.toPx()))
    }
}

@Composable
private fun LineMeter(value: Float, onChange: (Float) -> Unit, color: Color, modifier: Modifier = Modifier) {
    val cur by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    Canvas(modifier.height(22.dp).dragValue({ cur }, { change(it) })) {
        val y = size.height / 2
        val h = 5.dp.toPx()
        val x = size.width * value.coerceIn(0f, 1f)
        drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(color, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
        drawCircle(Color.White, 7.dp.toPx(), Offset(x, y))
    }
}

/** Swipe the artwork sideways for the next / previous song, like the regular player. */
private fun Modifier.swipeTracks(): Modifier = pointerInput(Unit) {
    var dx = 0f
    detectHorizontalDragGestures(
        onDragStart = { dx = 0f },
        onDragEnd = { val p = AppGraph.instance.player; if (dx < -150) p.next() else if (dx > 150) p.previous() },
    ) { _, d -> dx += d }
}

private fun setVolume(v: Float) = AppGraph.instance.player.setVolume(v)

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** "Playing on …" / instrumental note the regular player shows under its title. */
private fun statusNote(s: app.nocturne.player.PlayerState): String? =
    (s.remoteName ?: s.externalName)?.let { t("Playing on %s", it) } ?: t("Instrumental version").takeIf { s.instrumental }

private fun canComment(track: Track) = app.nocturne.data.Feature.COMMENTS.enabled && (track.source == Source.YOUTUBE_MUSIC || track.source == Source.SOUNDCLOUD)

/** Same ⋮ menu as the regular player: track actions plus sleep timer and visualizer. */
@Composable
private fun rememberMore(track: Track): () -> Unit {
    val menu = LocalTrackMenu.current
    val overlays = LocalOverlays.current
    return {
        val s = AppGraph.instance.player.state.value
        val sleep = s.sleepAtMs?.let { t("Sleep timer · %s min", ((it - nowMillis()) / 60_000).coerceAtLeast(0) + 1) }
            ?: if (s.sleepAfterTrack) t("Sleep timer") + " · " + t("End of track") else t("Sleep timer")
        menu(track, TrackMenuContext(extras = listOfNotNull(
            MenuExtra(Icons.Rounded.Bedtime, sleep) { overlays.sleep = true }.takeIf { app.nocturne.data.Feature.SLEEP_TIMER.enabled },
            MenuExtra(Icons.Rounded.BlurOn, t("Visualizer")) { overlays.visualizer = true }.takeIf { app.nocturne.data.Feature.VISUALIZER.enabled },
        )))
    }
}

private class LyricState(val lines: List<String>, val translated: List<String>?, val current: Int, val synced: Boolean, val times: List<Long> = emptyList(), val raw: Lyrics? = null)

@Composable
private fun rememberLyricState(track: Track, pos: Long, reload: Int = 0): LyricState? {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    var lyrics by remember(track.key) { mutableStateOf<Lyrics?>(null) }
    LaunchedEffect(track.key, reload) { lyrics = runCatching { graph.lyrics.lyrics(track) }.getOrNull() }
    val target = app.nocturne.i18n.I18n.lang
    var translated by remember(track.key) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(lyrics, settings.lyricsTranslate, target) {
        translated = null
        val l = lyrics ?: return@LaunchedEffect
        if (!settings.lyricsTranslate || !app.nocturne.data.Feature.TRANSLATE.enabled) return@LaunchedEffect
        val src = l.synced?.takeIf { it.isNotEmpty() }?.map { it.text } ?: l.plain?.lines() ?: return@LaunchedEffect
        translated = runCatching { graph.translator.lines(src, target) }.getOrNull()
    }
    val l = lyrics ?: return null
    val synced = l.synced?.takeIf { it.isNotEmpty() }
    return when {
        synced != null -> LyricState(synced.map { it.text }, translated, synced.indexOfLast { it.timeMs <= app.nocturne.AppGraph.instance.player.heardMs(pos) + 300 }.coerceAtLeast(0), true, synced.map { it.timeMs }, l)
        !l.plain.isNullOrBlank() -> LyricState(l.plain.lines(), translated, -1, false, raw = l)
        else -> null
    }
}

/** Lines around the current one, each with its translation under it when that's on. */
@Composable
private fun LyricList(track: Track, pos: Long, now: Color, idle: Color, sub: Color, marker: String, modifier: Modifier = Modifier) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    var reload by remember { mutableStateOf(0) }
    val st = rememberLyricState(track, pos, reload)
    val list = rememberLazyListState()
    var timingFor by remember { mutableStateOf<Track?>(null) }
    var karaoke by remember(track.key) { mutableStateOf(false) }
    timingFor?.let { tt -> LyricsTimingDialog(tt, if (tt.key == track.key) st?.raw else null) { timingFor = null; reload++ } }
    st?.raw?.synced?.takeIf { karaoke && it.isNotEmpty() }?.let { KaraokeDialog(it) { karaoke = false } }
    // same tools the regular lyrics pane has, as text keys
    val tools: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (st != null && app.nocturne.data.Feature.TRANSLATE.on()) Text(
                "[" + t("Translate lyrics").lowercase() + "]", color = if (settings.lyricsTranslate) now else sub, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { graph.settings.update { it.copy(lyricsTranslate = !it.lyricsTranslate) } },
            )
            if (st?.synced == true && app.nocturne.data.Feature.KARAOKE.on()) Text("[karaoke]", color = sub, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { karaoke = true })
            if (app.nocturne.data.Feature.LYRICS_SYNC.on()) Text(
                "[" + t("Sync lyrics").lowercase() + "]", color = if (graph.lyrics.hasOwnTiming(track)) now else sub, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { timingFor = track },
            )
        }
    }
    if (st == null) {
        Column(modifier) {
            tools()
            if (wantsLiveText(track)) LiveTranscriptView(track, Modifier.weight(1f))
            else Text(t("No lyrics"), color = idle, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    LaunchedEffect(st.current) { if (st.current > 1) list.animateScrollToItem(st.current - 1) }
    Column(modifier) {
        tools()
        BarLazyColumn(Modifier.weight(1f), state = list) {
            items(st.lines.size) { i ->
                val on = i == st.current
                Column(Modifier.fillMaxWidth().then(st.times.getOrNull(i)?.let { tm -> Modifier.clickable { AppGraph.instance.player.seekTo(tm) } } ?: Modifier).padding(end = 12.dp).padding(vertical = 3.dp)) {
                    Text(
                        (if (on) marker else " ".repeat(marker.length)) + st.lines[i],
                        color = if (on) now else idle, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal),
                    )
                    st.translated?.getOrNull(i)?.takeIf { it.isNotBlank() && it != st.lines[i] }?.let {
                        Text(" ".repeat(marker.length) + it, color = sub, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

// ---------- Linux: glass split ----------

private enum class LTab { QUEUE, LYRICS }

@Composable
private fun LinuxPlayer(onCollapse: () -> Unit) {
    val graph = AppGraph.instance
    val p = graph.player
    val state by p.state.collectAsState()
    val track = state.current ?: return
    val overlays = LocalOverlays.current
    var tab by remember { mutableStateOf(LTab.QUEUE) }
    var artOnly by remember { mutableStateOf(true) }
    // lyrics turned off in settings: no lyrics tab, like the regular player
    val showLyrics = graph.settings.state.collectAsState().value.showLyrics
    val shown = if (showLyrics) tab else LTab.QUEUE
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 900.dp && maxWidth > maxHeight
        Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 26.dp else 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LinuxTop(track, onCollapse)
            val tabs: @Composable (Modifier) -> Unit = { m ->
                GlassPane(m) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(4.dp)) {
                            LinuxTabChip(t("Queue"), shown == LTab.QUEUE && !(!wide && artOnly)) { tab = LTab.QUEUE; artOnly = false }
                            if (showLyrics) LinuxTabChip(t("Lyrics"), shown == LTab.LYRICS && !(!wide && artOnly)) { tab = LTab.LYRICS; artOnly = false }
                        }
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.weight(1f).fillMaxWidth()) { if (shown == LTab.QUEUE) QueueView() else LyricsView() }
                    }
                }
            }
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    GlassPane(Modifier.weight(1.1f).fillMaxHeight(), pad = false) { LinuxArt(track) }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        tabs(Modifier.weight(1f).fillMaxWidth())
                        GlassPane(Modifier.fillMaxWidth()) { LinuxControls(track) }
                    }
                }
            } else {
                if (artOnly) GlassPane(Modifier.weight(1f).fillMaxWidth(), pad = false) { LinuxArt(track) { artOnly = false } }
                else tabs(Modifier.weight(1f).fillMaxWidth())
                if (!artOnly) Text(
                    "← " + t("Artwork"), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { artOnly = true }.padding(6.dp),
                )
                GlassPane(Modifier.fillMaxWidth()) { LinuxControls(track) }
            }
        }
    }
}

@Composable
private fun LinuxTop(track: Track, onCollapse: () -> Unit) {
    val graph = AppGraph.instance
    val state by graph.player.state.collectAsState()
    val overlays = LocalOverlays.current
    val more = rememberMore(track)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.KeyboardArrowDown, t("Collapse"), Modifier.clip(CircleShape).clickable(onClick = onCollapse).padding(6.dp).size(26.dp), tint = Color.White)
        Text(
            t("PLAYING FROM").lowercase() + "  " + (state.queueTitle ?: track.album ?: track.source.label) + (statusNote(state)?.let { "  ·  $it" } ?: ""),
            color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        val cast by graph.cast.device.collectAsState()
        if (videoAllowed(track)) {
            val on = graph.settings.state.collectAsState().value.showVideo
            Icon(if (on) app.nocturne.ui.icons.YouTubeIcon else app.nocturne.ui.icons.YouTubeOffIcon, t(if (on) "Show artwork" else "Show video"), Modifier.clip(CircleShape).clickable { graph.settings.update { it.copy(showVideo = !it.showVideo) } }.padding(8.dp).size(22.dp), tint = if (on) LPink else Color.White.copy(alpha = 0.85f))
        }
        Icon(if (cast != null) Icons.Rounded.CastConnected else Icons.Rounded.Devices, t("Connect"), Modifier.clip(CircleShape).clickable { overlays.connect = true }.padding(8.dp).size(22.dp), tint = if (cast != null) LPink else Color.White.copy(alpha = 0.85f))
        Icon(Icons.Rounded.MoreVert, t("More"), Modifier.clip(CircleShape).clickable(onClick = more).padding(8.dp).size(22.dp), tint = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.LinuxTabChip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, maxLines = 1, color = if (on) Color(0xFF1A0710) else Color.White.copy(alpha = 0.75f),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) LPink else Color.Transparent).clickable(onClick = onClick).padding(vertical = 8.dp),
    )
}

@Composable
private fun LinuxArt(track: Track, onTap: () -> Unit = {}) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))) {
        app.nocturne.ui.BlurredArtwork(track.artworkUrl, Modifier.fillMaxSize(), 60.dp, alpha = 0.5f)
        BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight - 90.dp).coerceAtLeast(120.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(side).clip(RoundedCornerShape(22.dp)).swipeTracks().clickable(onClick = onTap)) {
                    ArtOrVideo(track, Modifier.fillMaxSize(), RoundedCornerShape(22.dp))
                }
                Spacer(Modifier.height(18.dp))
                Text(track.title, color = Color.White, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row { app.nocturne.ui.components.ArtistLinks(track, Modifier.weight(1f, fill = false), MaterialTheme.typography.titleMedium, Color.White.copy(alpha = 0.7f)); SourceSwitchLabel(track, " · " + track.source.label, Color.White.copy(alpha = 0.7f), MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun LinuxControls(track: Track) {
    val graph = AppGraph.instance
    val p = graph.player
    val state by p.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val overlays = LocalOverlays.current
    var volume by remember { mutableStateOf(false) }
    LaunchedEffect(volume, settings.volume) { if (volume) { kotlinx.coroutines.delay(3500); volume = false } }
    Column {
        if (app.nocturne.ui.style.material.pickedSeekStyle() != null) app.nocturne.ui.style.material.PickedSeekBar(state.positionMs, state.durationMs) { p.seekTo(it) }
        else Wave(track.key, state.positionMs, state.durationMs) { p.seekTo(it) }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(clock(state.positionMs), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (volume) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp), tint = Color.White)
                    LineMeter(settings.volume, ::setVolume, LPink, Modifier.weight(1f, fill = false).width(220.dp).padding(horizontal = 10.dp))
                    Text("${(settings.volume * 100).toInt()}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.clickable { volume = false })
                } else {
                    val liked = library.liked.any { it.key == track.key }
                    SmallIcon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, t("Like"), if (liked) LPink else Color.White) { graph.toggleLike(track) }
                    if (canComment(track)) SmallIcon(Icons.Rounded.ChatBubbleOutline, t("Comments"), Color.White) { overlays.comments = true }
                    SmallIcon(Icons.Rounded.ThumbDownOffAlt, t("Not interested"), Color.White) { graph.notInterested(track) }
                    if (app.nocturne.data.Feature.EQUALIZER.on()) EqButton(state.isPlaying, if (settings.eqEnabled) LPink else Color.White) { overlays.audio = true }
                    SmallIcon(if (settings.volume <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, t("Volume"), Color.White, Modifier.scrollVolume()) { volume = true }
                }
            }
            Text(clock(state.durationMs), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium)
        }
        PlayerControlsScale(natural = 420.dp) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            ShuffleButton(state, { p.toggleShuffle() })
            Spacer(Modifier.width(26.dp))
            SmallIcon(Icons.Rounded.SkipPrevious, t("Previous"), Color.White, size = 32.dp) { p.previous() }
            Spacer(Modifier.width(26.dp))
            Box(
                Modifier.size(66.dp).clip(CircleShape).background(Brush.linearGradient(listOf(LPink, LViolet))).clickable { p.toggle() },
                contentAlignment = Alignment.Center,
            ) {
                if (state.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.size(30.dp), color = Color.White, strokeWidth = 3.dp)
                else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, t("Play"), Modifier.size(34.dp), tint = Color.White)
            }
            Spacer(Modifier.width(26.dp))
            SmallIcon(Icons.Rounded.SkipNext, t("Next"), Color.White, size = 32.dp) { p.next() }
            Spacer(Modifier.width(26.dp))
            SmallIcon(if (state.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, t("Repeat"), if (state.repeat != RepeatMode.OFF) LPink else Color.White.copy(alpha = 0.7f)) { p.cycleRepeat() }
        }
        }
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, desc: String, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp, onClick: () -> Unit) {
    Icon(icon, desc, modifier.clip(CircleShape).clickable(onClick = onClick).padding(8.dp).size(size), tint = tint)
}

// ---------- Arch: ncmpcpp-style ----------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ArchPlayer(onCollapse: () -> Unit) {
    val graph = AppGraph.instance
    val p = graph.player
    val cs = MaterialTheme.colorScheme
    val state by p.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val track = state.current ?: return
    val overlays = LocalOverlays.current
    val more = rememberMore(track)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 900.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⌄ ", color = cs.onSurface, style = MaterialTheme.typography.titleLarge, modifier = Modifier.clickable(onClick = onCollapse))
                Text("nocturne", color = GGreen, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                if (wide) Text(" :: player  ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) else Text("  ", style = MaterialTheme.typography.bodyMedium)
                Text(if (state.isBuffering) app.nocturne.ui.spinnerFrame() + " " + t("loading…") else if (state.isPlaying) "▶ " + t("playing") else "‖ " + t("paused"), color = GOrange, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                if (wide) Text("   src ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                if (wide) SourceSwitchLabel(track, track.source.label.lowercase(), GOrange, MaterialTheme.typography.bodyMedium)
                if (wide) Text("   " + t("from") + " ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                if (wide) Text((state.queueTitle ?: track.album ?: "—") + (statusNote(state)?.let { "  · $it" } ?: ""), color = cs.secondary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                val cast by graph.cast.device.collectAsState()
                if (videoAllowed(track)) Text("[" + t("video") + (if (settings.showVideo) " ●" else "") + "]", color = if (settings.showVideo) GGreen else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.clickable { graph.settings.update { it.copy(showVideo = !it.showVideo) } }.padding(horizontal = 6.dp))
                Text("[" + (if (cast != null) "● " else "") + t("connect") + "]", color = if (cast != null) GGreen else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.clickable { overlays.connect = true }.padding(horizontal = 6.dp))
                Text("[⋮]", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.clickable(onClick = more).padding(horizontal = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (wide) Column(Modifier.weight(0.42f).fillMaxHeight()) {
                    TuiBox("[1] ${t("cover")}") { ArtOrVideo(track, Modifier.fillMaxWidth().aspectRatio(1f).swipeTracks(), RectangleShape) }
                    if (settings.showLyrics) TuiBox("[4] ${t("lyrics")}", Modifier.weight(1f).fillMaxWidth()) {
                        LyricList(track, state.positionMs, GYellow, cs.onSurface.copy(alpha = 0.6f), cs.onSurfaceVariant, "» ", Modifier.fillMaxSize())
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TuiBox("[2] ${t("now playing")}") {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!wide) { ArtOrVideo(track, Modifier.size(104.dp).swipeTracks(), RectangleShape); Spacer(Modifier.width(12.dp)) }
                                Column(Modifier.weight(1f)) {
                                    Text(track.title, color = GYellow, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Row { app.nocturne.ui.components.ArtistLinks(track, Modifier.weight(1f, fill = false), MaterialTheme.typography.bodyMedium, GAqua); Text(listOfNotNull("", track.album).joinToString(" · "), color = GAqua, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); if (wide) SourceSwitchLabel(track, " · " + track.source.label, GAqua, MaterialTheme.typography.bodyMedium) }
                                    // phones have no top bar "src": the same switch on a line of its own, so the artist keeps the room
                                    if (!wide) Row(Modifier.padding(top = 2.dp)) {
                                        Text("src ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                        SourceSwitchLabel(track, "[" + track.source.label.lowercase() + "]", GOrange, MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(clock(state.positionMs) + " ", style = MaterialTheme.typography.bodyMedium)
                                if (app.nocturne.ui.style.material.pickedSeekStyle() != null) app.nocturne.ui.style.material.PickedSeekBar(state.positionMs, state.durationMs, Modifier.weight(1f)) { p.seekTo(it) }
                                else SeekLine(state.positionMs, state.durationMs, Modifier.weight(1f)) { p.seekTo(it) }
                                Text(" " + clock(state.durationMs), style = MaterialTheme.typography.bodyMedium)
                            }
                            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                ArchKey("⏮") { p.previous() }
                                ArchKey(if (state.isBuffering) app.nocturne.ui.spinnerFrame() else if (state.isPlaying) "❚❚" else "▶", GGreen) { p.toggle() }
                                ArchKey("⏭") { p.next() }
                                Spacer(Modifier.width(14.dp))
                                Text(t("vol") + " ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                BlockMeter(settings.volume, ::setVolume, GYellow, cs.outline.copy(alpha = 0.5f), Modifier.weight(1f, fill = false).width(150.dp), cells = 15)
                                Text(" ${(settings.volume * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                            }
                            val liked = library.liked.any { it.key == track.key }
                            androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                                ArchToggle("z", if (state.smartShuffle) "✦ " + t("smart shuffle") else t("shuffle"), state.shuffle) { p.toggleShuffle() }
                                ArchToggle("r", t("repeat") + when (state.repeat) { RepeatMode.ONE -> ":one"; RepeatMode.OFF -> ":off"; else -> ":all" }, state.repeat != RepeatMode.OFF) { p.cycleRepeat() }
                                ArchToggle("♥\uFE0E", if (liked) t("liked") else t("like"), liked, GRed) { graph.toggleLike(track) }
                                if (app.nocturne.data.Feature.EQUALIZER.on()) Row(Modifier.clickable { overlays.audio = true }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("[", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    EqBars(state.isPlaying, Modifier.size(16.dp), if (settings.eqEnabled) GGreen else cs.onSurfaceVariant)
                                    Text("] " + t("eq") + if (settings.playbackSpeed != 1f) " ${settings.playbackSpeed}x" else "", color = if (settings.eqEnabled) cs.onSurface else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (canComment(track)) ArchToggle("c", t("comments"), false) { overlays.comments = true }
                                ArchToggle("-", t("not interested"), false) { graph.notInterested(track) }
                            }
                        }
                    }
                    var lyricsTab by remember { mutableStateOf(settings.showLyrics) }
                    val narrowLyrics = !wide && settings.showLyrics && lyricsTab
                    if (!wide && settings.showLyrics) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(true to "[4] " + t("lyrics"), false to "[3] " + t("queue") + " — ${state.queue.size}").forEach { (lyr, label) ->
                            val on = lyricsTab == lyr
                            Text(label, color = if (on) cs.background else cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.background(if (on) GYellow else Color.Transparent).clickable { lyricsTab = lyr }.padding(horizontal = 8.dp, vertical = 6.dp))
                        }
                    }
                    if (narrowLyrics) TuiBox("[4] ${t("lyrics")}", Modifier.weight(1f).fillMaxWidth()) {
                        LyricList(track, state.positionMs, GYellow, cs.onSurface.copy(alpha = 0.6f), cs.onSurfaceVariant, "» ", Modifier.fillMaxSize())
                    } else TuiBox("[3] ${t("queue")} — ${state.queue.size}", Modifier.weight(1f).fillMaxWidth()) {
                        val list = rememberLazyListState()
                        LaunchedEffect(Unit) { if (state.index > 2) list.scrollToItem(state.index - 2) }
                        BarLazyColumn(state = list) {
                            items(state.queue.size) { i ->
                                val q = state.queue.getOrNull(i) ?: return@items
                                val on = i == state.index
                                Row(Modifier.fillMaxWidth().background(if (on) cs.surfaceContainerHigh else Color.Transparent).queueRow(q, i).padding(end = 12.dp).padding(vertical = 1.dp)) {
                                    Text((if (on) "▶ " else "  ") + (i + 1).toString().padStart(2, '0') + "  ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    Text(q.title, color = if (on) GYellow else cs.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
                                    Text("  " + q.artistNames, color = GAqua, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("  " + clock(q.durationMs), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            item { QueueFooter(GYellow) }
                        }
                    }
                }
            }
            if (wide) androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf<Triple<String, String, () -> Unit>>(
                    Triple("space", t("pause"), { p.toggle() }),
                    Triple("n", t("next"), { p.next() }),
                    Triple("p", t("prev"), { p.previous() }),
                    Triple("l", t("like"), { graph.toggleLike(track) }),
                    Triple("↑", t("vol") + "+", { setVolume((settings.volume + 0.1f).coerceAtMost(1f)) }),
                    Triple("↓", t("vol") + "−", { setVolume((settings.volume - 0.1f).coerceAtLeast(0f)) }),
                    Triple("esc", t("close"), onCollapse),
                ).forEach { (k, v, a) ->
                    Row(Modifier.clickable(onClick = a), verticalAlignment = Alignment.CenterVertically) {
                        Text(" $k ", color = cs.background, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.background(GYellow))
                        Text(" $v", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchKey(label: String, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    Text(label, color = color, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp))
}

@Composable
private fun ArchToggle(key: String, label: String, on: Boolean, color: Color = GGreen, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.clickable(onClick = onClick).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("[", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(key, color = if (on) color else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text("] ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(label, color = if (on) cs.onSurface else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------- Terminal: btop-style ----------

@Composable
private fun TerminalPlayer(onCollapse: () -> Unit) {
    val graph = AppGraph.instance
    val p = graph.player
    val cs = MaterialTheme.colorScheme
    val state by p.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val track = state.current ?: return
    val overlays = LocalOverlays.current
    val more = rememberMore(track)
    var pane by remember { mutableStateOf(if (settings.showLyrics) "lyrics" else "queue") }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 900.dp
        val art = if (wide) 190.dp else 84.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⌄ ", color = cs.onSurface, style = MaterialTheme.typography.titleLarge, modifier = Modifier.clickable(onClick = onCollapse))
                val who = settings.nickname.trim().lowercase().replace(' ', '_').ifBlank { "user" }
                Text("$who@nocturne", color = TSky, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(" ~ ❯ play ", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                if (wide) Text((state.queueTitle ?: track.album ?: "") + (statusNote(state)?.let { "  · $it" } ?: ""), color = TMauve, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(0.01f))
                val cast by graph.cast.device.collectAsState()
                if (videoAllowed(track)) Text("[" + t("video") + (if (settings.showVideo) " ●" else "") + "]", color = if (settings.showVideo) TGreen else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.clickable { graph.settings.update { it.copy(showVideo = !it.showVideo) } }.padding(horizontal = 6.dp))
                Text("[" + (if (cast != null) "● " else "") + t("connect") + "]", color = if (cast != null) TGreen else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.clickable { overlays.connect = true }.padding(horizontal = 6.dp))
                Text("[⋮]", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false, modifier = Modifier.clickable(onClick = more).padding(horizontal = 6.dp))
            }
            if (!wide) TermBox("¹" + t("now"), TMauve, Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArtOrVideo(track, Modifier.size(art).swipeTracks(), RoundedCornerShape(6.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, color = TPink, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row { app.nocturne.ui.components.ArtistLinks(track, Modifier.weight(1f, fill = false), MaterialTheme.typography.bodyMedium, TBlue); SourceSwitchLabel(track, " · " + track.source.label.lowercase(), TBlue, MaterialTheme.typography.bodyMedium) }
                            Cava(state.isPlaying, Modifier.fillMaxWidth().height(16.dp).padding(top = 4.dp))
                        }
                    }
                    app.nocturne.ui.BlockBar(state.positionMs, state.durationMs, state.isPlaying, onToggle = { p.toggle() }, buffering = state.isBuffering, picked = true) { p.seekTo(it) }
                    val liked = library.liked.any { it.key == track.key }
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        ShuffleButton(state, { p.toggleShuffle() })
                        SmallIcon(Icons.Rounded.SkipPrevious, t("Previous"), cs.onSurface) { p.previous() }
                        if (state.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.padding(8.dp).size(26.dp), color = TGreen, strokeWidth = 2.dp)
                        else Box(Modifier.size(52.dp).clip(CircleShape).background(TGreen.copy(alpha = 0.18f)).clickable { p.toggle() }, contentAlignment = Alignment.Center) {
                            Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, t("Play"), Modifier.size(30.dp), tint = TGreen)
                        }
                        SmallIcon(Icons.Rounded.SkipNext, t("Next"), cs.onSurface) { p.next() }
                        SmallIcon(if (state.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, t("Repeat"), if (state.repeat != RepeatMode.OFF) TGreen else cs.onSurfaceVariant) { p.cycleRepeat() }
                        SmallIcon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, t("Like"), if (liked) TRed else cs.onSurfaceVariant) { graph.toggleLike(track) }
                        if (canComment(track)) SmallIcon(Icons.Rounded.ChatBubbleOutline, t("Comments"), cs.onSurfaceVariant) { overlays.comments = true }
                    }
                }
            }
            if (wide) TermBox("¹" + t("now"), TMauve, Modifier.fillMaxWidth()) {
                Row {
                    ArtOrVideo(track, Modifier.size(art).swipeTracks(), RoundedCornerShape(6.dp))
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f).height(art)) {
                        Text(track.title, color = TPink, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = if (wide) 30.sp else 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row { app.nocturne.ui.components.ArtistLinks(track, Modifier.weight(1f, fill = false), MaterialTheme.typography.bodyMedium, TBlue); SourceSwitchLabel(track, " · " + track.source.label.lowercase(), TBlue, MaterialTheme.typography.bodyMedium) }
                        Spacer(Modifier.weight(1f))
                        app.nocturne.ui.BlockBar(state.positionMs, state.durationMs, state.isPlaying, onToggle = { p.toggle() }, buffering = state.isBuffering, picked = true) { p.seekTo(it) }
                        val liked = library.liked.any { it.key == track.key }
                        PlayerControlsScale(natural = 420.dp) {
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShuffleButton(state, { p.toggleShuffle() })
                            SmallIcon(Icons.Rounded.SkipPrevious, t("Previous"), cs.onSurface) { p.previous() }
                            if (state.isBuffering) androidx.compose.material3.CircularProgressIndicator(Modifier.padding(8.dp).size(22.dp), color = TGreen, strokeWidth = 2.dp)
                            else SmallIcon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, t("Play"), TGreen) { p.toggle() }
                            SmallIcon(Icons.Rounded.SkipNext, t("Next"), cs.onSurface) { p.next() }
                            SmallIcon(if (state.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, t("Repeat"), if (state.repeat != RepeatMode.OFF) TGreen else cs.onSurfaceVariant) { p.cycleRepeat() }
                            Spacer(Modifier.width(10.dp))
                            SmallIcon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, t("Like"), if (liked) TRed else cs.onSurfaceVariant) { graph.toggleLike(track) }
                            if (canComment(track)) SmallIcon(Icons.Rounded.ChatBubbleOutline, t("Comments"), cs.onSurfaceVariant) { overlays.comments = true }
                            if (wide) SmallIcon(Icons.Rounded.ThumbDownOffAlt, t("Not interested"), cs.onSurfaceVariant) { graph.notInterested(track) }
                            if (app.nocturne.data.Feature.EQUALIZER.on()) EqButton(state.isPlaying, if (settings.eqEnabled) TGreen else cs.onSurfaceVariant) { overlays.audio = true }
                        }
                        }
                    }
                }
            }
            if (wide) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TermBox("²cava", TPink, Modifier.weight(1.25f).fillMaxHeight()) { Cava(state.isPlaying, Modifier.fillMaxSize()) }
                TermBox(
                    "³" + t("stream"), TSky, Modifier.weight(1f).fillMaxHeight(),
                    header = {
                        if (app.nocturne.data.Feature.EQUALIZER.on()) Row(Modifier.clickable { overlays.audio = true }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("[", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                            EqBars(state.isPlaying, Modifier.size(14.dp), if (settings.eqEnabled) TGreen else cs.onSurfaceVariant)
                            Text("] " + t("equalizer"), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                        }
                    },
                ) { TermStream() }
            }
            if (wide) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TermBox("⁴" + t("queue"), TMauve, Modifier.weight(1.25f).fillMaxHeight()) { TermQueue() }
                if (settings.showLyrics) TermBox("⁵" + t("lyrics"), TYellow, Modifier.weight(1f).fillMaxHeight()) {
                    LyricList(track, state.positionMs, TPink, cs.onSurfaceVariant, cs.outline, "› ", Modifier.fillMaxSize())
                }
            } else {
                val panes = listOfNotNull("lyrics".takeIf { settings.showLyrics }, "queue", "stream")
                val cur = pane.takeIf { it in panes } ?: panes.first()
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    panes.forEach { k ->
                        val on = k == cur
                        val color = when (k) { "lyrics" -> TYellow; "queue" -> TMauve; else -> TSky }
                        Text(
                            t(k), color = if (on) cs.background else cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (on) color else cs.surfaceContainerHigh).clickable { pane = k }.padding(vertical = 9.dp),
                        )
                    }
                }
                TermBox(
                    when (cur) { "lyrics" -> "⁵" + t("lyrics"); "queue" -> "⁴" + t("queue"); else -> "³" + t("stream") },
                    when (cur) { "lyrics" -> TYellow; "queue" -> TMauve; else -> TSky }, Modifier.weight(1f).fillMaxWidth(),
                ) {
                    when (cur) {
                        "lyrics" -> LyricList(track, state.positionMs, TPink, cs.onSurfaceVariant, cs.outline, "› ", Modifier.fillMaxSize())
                        "queue" -> TermQueue()
                        else -> TermStream()
                    }
                }
            }
        }
    }
}

@Composable
private fun TermStream() {
    val graph = AppGraph.instance
    val p = graph.player
    val cs = MaterialTheme.colorScheme
    val state by p.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val overlays = LocalOverlays.current
    // loudness history from the engine's levels; flat when the engine can't report them
    var history by remember { mutableStateOf(List(60) { 0f }) }
    LaunchedEffect(state.isPlaying) {
        while (true) {
            kotlinx.coroutines.delay(120)
            val lv = if (state.isPlaying) p.levels() else null
            val v = lv?.takeIf { it.isNotEmpty() }?.let { (it.maxOrNull() ?: 0f) * 0.6f + it.average().toFloat() * 0.4f } ?: 0f
            history = (history + v.coerceIn(0f, 1f)).takeLast(60)
        }
    }
    val off = cs.outline.copy(alpha = 0.45f)
    Column {
        MeterRow(t("volume"), "${(settings.volume * 100).toInt()}%") { BlockMeter(settings.volume, ::setVolume, TGreen, off, it, cells = 24) }
        MeterRow(t("speed"), "${settings.playbackSpeed}x", onClick = { if (app.nocturne.data.Feature.EQUALIZER.enabled) overlays.audio = true }) { BlockMeter(((settings.playbackSpeed - 0.5f) / 1.5f).coerceIn(0f, 1f), { if (app.nocturne.data.Feature.EQUALIZER.enabled) overlays.audio = true }, TPeach, off, it, cells = 24) }
        val frac = glide(state.positionMs, state.durationMs).let { if (state.durationMs > 0) it.toFloat() / state.durationMs else 0f }
        MeterRow(t("track"), "${(frac * 100).toInt()}%") { BlockMeter(frac, { f -> if (state.durationMs > 0) p.seekTo((f * state.durationMs).toLong()) }, TMauve, off, it, cells = 24) }
        val q = if (state.queue.size > 1) state.index.toFloat() / (state.queue.size - 1) else 1f
        MeterRow(t("queue"), "${state.index + 1}/${state.queue.size}") { BlockMeter(q, { f -> val i = (f * (state.queue.size - 1)).roundToInt(); if (i != state.index) p.skipTo(i) }, TBlue, off, it, cells = 24) }
        Text(
            listOfNotNull(state.current?.source?.label?.lowercase(), if (settings.eqEnabled) "eq on" else "eq off", if (settings.crossfadeSec > 0) "crossfade ${settings.crossfadeSec}s" else null).joinToString(" · "),
            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp).clickable { if (app.nocturne.data.Feature.EQUALIZER.enabled) overlays.audio = true },
        )
        Canvas(Modifier.fillMaxWidth().weight(1f, fill = false).height(70.dp).padding(top = 8.dp)) {
            val step = size.width / (history.size - 1)
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, size.height)
                history.forEachIndexed { i, v -> lineTo(i * step, size.height - v * size.height * 0.9f) }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, TSky.copy(alpha = 0.2f))
            for (i in 1 until history.size) drawLine(TSky, Offset((i - 1) * step, size.height - history[i - 1] * size.height * 0.9f), Offset(i * step, size.height - history[i] * size.height * 0.9f), 2.dp.toPx())
        }
    }
}

@Composable
private fun MeterRow(label: String, value: String, onClick: (() -> Unit)? = null, meter: @Composable (Modifier) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = cs.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.width(80.dp))
        meter(Modifier.weight(1f))
        Text(value, color = cs.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.width(64.dp).padding(start = 10.dp))
    }
}

@Composable
private fun TermQueue() {
    val p = AppGraph.instance.player
    val cs = MaterialTheme.colorScheme
    val state by p.state.collectAsState()
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (state.index > 1) list.scrollToItem(state.index - 1) }
    BarLazyColumn(state = list) {
        items(state.queue.size) { i ->
            val q = state.queue.getOrNull(i) ?: return@items
            val on = i == state.index
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (on) cs.surfaceContainerHigh else Color.Transparent).queueRow(q, i).padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(q.artworkUrl, Modifier.size(30.dp), RoundedCornerShape(4.dp))
                Spacer(Modifier.width(12.dp))
                Text(q.title, color = if (on) TPink else cs.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(clock(q.durationMs), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item { QueueFooter(TGreen) }
    }
}

/** Queue row: tap plays, right-click or long-press opens the track menu (remove from queue etc.). */
@Composable
internal fun Modifier.queueRow(track: Track, i: Int): Modifier {
    val menu = LocalTrackMenu.current
    val p = AppGraph.instance.player
    return onRightClick { menu(track, TrackMenuContext(queueIndex = i)) }
        .combinedClickable(onClick = { p.skipTo(i) }, onLongClick = { menu(track, TrackMenuContext(queueIndex = i)) })
}

/** Clear queue and the autoplay switch, as text keys. */
@Composable
internal fun QueueFooter(accent: Color) {
    val graph = AppGraph.instance
    val cs = MaterialTheme.colorScheme
    val settings by graph.settings.state.collectAsState()
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("[" + t("Clear queue").lowercase() + "]", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clickable { graph.player.clearQueue() })
        Text(
            "[" + t("Autoplay").lowercase() + ": " + (if (settings.autoplayRadio) "on" else "off") + "]",
            color = if (settings.autoplayRadio) accent else cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.clickable {
                val v = !settings.autoplayRadio
                graph.settings.update { it.copy(autoplayRadio = v) }
                if (v) graph.player.ensureAutoplay()
            },
        )
    }
}

/** Equalizer opener drawn as the moving bars, like in the classic designs. */
@Composable
private fun EqButton(playing: Boolean, tint: Color, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(8.dp), contentAlignment = Alignment.Center) {
        EqBars(playing, Modifier.size(22.dp), tint)
    }
}

@Composable
private fun videoAllowed(track: Track) = app.nocturne.data.Feature.VIDEO.on() && track.source != app.nocturne.model.Source.SOUNDCLOUD && track.source != app.nocturne.model.Source.LOCAL

/** Cover art, or the music video over it while the player is open with nothing on top. */
@Composable
private fun ArtOrVideo(track: Track, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    val state by graph.player.state.collectAsState()
    val overlays = LocalOverlays.current
    val want = settings.showVideo && videoAllowed(track)
    val video by androidx.compose.runtime.produceState<String?>(null, track.key, want) {
        value = null
        value = if (want) runCatching { graph.provider(track.source).videoStream(track) }.getOrNull() else null
    }
    Box(modifier.clip(shape)) {
        Artwork(track.artworkUrl, Modifier.fillMaxSize(), shape)
        video?.takeIf { graph.navigator.playerExpanded && !overlays.any }?.let { url ->
            VideoSurface(url, AppGraph.instance.player.videoMs(state.positionMs), state.isPlaying, settings.playbackSpeed, Modifier.fillMaxSize())
        }
    }
}
