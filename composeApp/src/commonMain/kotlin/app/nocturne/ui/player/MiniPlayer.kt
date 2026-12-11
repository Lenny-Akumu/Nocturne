package app.nocturne.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import app.nocturne.ui.kit.materialLike

import app.nocturne.ui.components.likePop
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import app.nocturne.data.PlayerBackground
import app.nocturne.ui.theme.NocturneTheme
import app.nocturne.ui.theme.isDark
import app.nocturne.ui.theme.rememberArtworkSeed
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import app.nocturne.ui.components.onRightClick
import app.nocturne.ui.liquidGlass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import app.nocturne.data.on
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.theme.LocalBackdrop

@Composable
fun MiniPlayer(onExpand: () -> Unit, wide: Boolean, modifier: Modifier = Modifier) {
    if (!wide && app.nocturne.ui.kit.LocalDesignStyle.current.materialLike) {
        app.nocturne.ui.style.material.MaterialMiniPlayer(onExpand, modifier)
        return
    }
    val graph = AppGraph.instance
    val state by graph.player.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val track = state.current ?: return
    val backdrop = LocalBackdrop.current
    val seed = if (settings.playerArtworkTint) rememberArtworkSeed(track.artworkUrl) else null
    val dark = settings.playerBackground != PlayerBackground.SOLID || isDark(settings)
    val glass = app.nocturne.ui.LocalGlass.current != null
    val shape = pxRound(if (glass) 26.dp else if (wide) 18.dp else 16.dp)
    val menu = app.nocturne.ui.components.LocalTrackMenu.current
    val scope = rememberCoroutineScope()
    val dx = remember { Animatable(0f) }
    val dy = remember { Animatable(0f) }
    val density = LocalDensity.current
    val swipe = with(density) { 90.dp.toPx() }
    // PC bar in Material / Glass: controls in the middle, the bar itself fills up with the song
    val gf = rememberGlideFraction(state.positionMs, state.durationMs)
    val centered = wide && app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP &&
        (glass || app.nocturne.ui.kit.LocalDesignStyle.current.materialLike)

    NocturneTheme(settings, seedOverride = seed, forceDark = if (glass) null else dark, backdrop = backdrop) {
    val cs = MaterialTheme.colorScheme
    val container = if (backdrop) cs.surfaceContainerHigh.copy(alpha = 0.82f) else cs.surfaceContainerHigh
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .graphicsLayer {
                translationX = dx.value
                translationY = dy.value.coerceAtLeast(0f)
                alpha = 1f - (abs(dx.value) / (swipe * 3)).coerceIn(0f, 0.5f) - (dy.value / (swipe * 1.5f)).coerceIn(0f, 0.8f)
            }
            .then(
                if (glass) Modifier.liquidGlass(shape)
                else Modifier.shadow(6.dp, shape).clip(shape).background(container),
            )
            .drawBehind {
                if (!glass && settings.playerBackground == PlayerBackground.GRADIENT) {
                    drawRect(Brush.horizontalGradient(listOf(cs.primaryContainer.copy(alpha = 0.9f), cs.surfaceContainerHigh.copy(alpha = 0f))))
                }
            }
            .then(if (centered) Modifier.drawWithContent {
                val outline = shape.createOutline(size, layoutDirection, this)
                val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
                clipPath(path) {
                    drawRect(cs.primary.copy(alpha = if (cs.surface.luminance() > 0.5f) 0.18f else if (glass) 0.32f else 0.24f), size = size.copy(width = size.width * gf()))
                }
                drawContent()
            } else Modifier)
            .onRightClick { menu(track, app.nocturne.ui.components.TrackMenuContext()) }
            .combinedClickable(onClick = onExpand, onLongClick = { menu(track, app.nocturne.ui.components.TrackMenuContext()) })
            .pointerInput(Unit) {
                var horizontal: Boolean? = null
                detectDragGestures(
                    onDragStart = { horizontal = null },
                    onDragEnd = {
                        val x = dx.value
                        val y = dy.value
                        scope.launch {
                            when {
                                horizontal == true && x < -swipe -> { graph.player.next(); dx.snapTo(-x); dx.animateTo(0f) }
                                horizontal == true && x > swipe -> { graph.player.previous(); dx.snapTo(-x); dx.animateTo(0f) }
                                horizontal == false && y > swipe * 0.6f -> { dy.animateTo(swipe * 1.5f); graph.player.stop(); dy.snapTo(0f) }
                                horizontal == false && y < -swipe * 0.4f -> { onExpand(); dy.snapTo(0f) }
                                else -> { launch { dx.animateTo(0f) }; dy.animateTo(0f) }
                            }
                        }
                    },
                    onDragCancel = { scope.launch { dx.animateTo(0f) }; scope.launch { dy.animateTo(0f) } },
                ) { change, d ->
                    if (horizontal == null) horizontal = abs(d.x) > abs(d.y)
                    change.consume()
                    scope.launch { if (horizontal == true) dx.snapTo(dx.value + d.x) else dy.snapTo(dy.value + d.y) }
                }
            },
    ) {
        if (!glass && settings.playerBackground.let { it == PlayerBackground.BLUR || it == PlayerBackground.LIVE }) {
            Box(Modifier.matchParentSize()) {
                app.nocturne.ui.BlurredArtwork(track.artworkUrl, Modifier.matchParentSize(), 40.dp)
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.5f)))
            }
        }
        if (!glass && settings.animatedBackground && settings.playerBackground != PlayerBackground.SOLID) {
            app.nocturne.ui.components.FlowingColors(listOf(cs.primary, cs.tertiary, cs.secondary), Modifier.matchParentSize(), 0.28f)
        }
        if (centered) {
            CenteredBar(track, state, settings, library.liked.any { it.key == track.key })
            return@Box
        }
        Column {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artworkUrl, Modifier.size(if (wide) 52.dp else 46.dp), pxRound(10.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (settings.showSourceBadges) { SourceBadge(track.source, size = 12.dp); Spacer(Modifier.width(5.dp)) }
                    app.nocturne.ui.components.PreviewTag(track)
                    // links only in the wide bar; on phones the whole mini player opens the full player
                    app.nocturne.ui.components.ArtistLinks(track, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, enabled = wide)
                }
            }
            if (wide) {
                val liked = library.liked.any { it.key == track.key }
                TransportButton(
                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", { graph.toggleLike(track) },
                    modifier = Modifier.likePop(liked), tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TransportButton(Icons.Rounded.SkipPrevious, "Previous", graph.player::previous, glassIcon = Icons.Rounded.FastRewind)
            }
            PlayPauseButton(state.isPlaying, graph.player::toggle, buffering = state.isBuffering)
            TransportButton(Icons.Rounded.SkipNext, "Next", graph.player::next, glassIcon = Icons.Rounded.FastForward)
            if (wide && app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) {
                EqBarButton(settings)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                var vol by remember(settings.volume) { mutableFloatStateOf(settings.volume) }
                PlayerVolumeSlider(vol, { vol = it; graph.player.setVolume(it) }, Modifier.widthIn(max = 140.dp).width(120.dp))
                Spacer(Modifier.width(8.dp))
            }
        }
        LinearProgressIndicator(
            progress = { gf() },
            modifier = Modifier.fillMaxWidth().height(3.dp).padding(horizontal = 14.dp),
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
        Spacer(Modifier.height(4.dp))
    }
}
}
}

@Composable
private fun CenteredBar(track: app.nocturne.model.Track, state: app.nocturne.player.PlayerState, settings: app.nocturne.data.Settings, liked: Boolean) {
    val graph = AppGraph.instance
    val cs = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    // narrow windows: the clock goes first, then the slider, so the title keeps some room
    val showTime = maxWidth >= 760.dp
    val showSlider = maxWidth >= 600.dp
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artworkUrl, Modifier.size(52.dp), pxRound(10.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (settings.showSourceBadges) { SourceBadge(track.source, size = 12.dp); Spacer(Modifier.width(5.dp)) }
                    app.nocturne.ui.components.PreviewTag(track)
                    app.nocturne.ui.components.ArtistLinks(track, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, enabled = true)
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showTime) Spacer(Modifier.width(48.dp))
            TransportButton(Icons.Rounded.SkipPrevious, "Previous", graph.player::previous, glassIcon = Icons.Rounded.FastRewind)
            PlayPauseButton(state.isPlaying, graph.player::toggle, buffering = state.isBuffering)
            TransportButton(Icons.Rounded.SkipNext, "Next", graph.player::next, glassIcon = Icons.Rounded.FastForward)
            TransportButton(
                if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", { graph.toggleLike(track) },
                modifier = Modifier.likePop(liked), tint = if (liked) cs.primary else cs.onSurfaceVariant,
            )
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (showTime) {
                Text(
                    "${fmtTime(state.positionMs)} / ${fmtTime(state.durationMs)}",
                    style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1,
                )
                Spacer(Modifier.width(14.dp))
            }
            EqBarButton(settings)
            if (showSlider) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
                var vol by remember(settings.volume) { mutableFloatStateOf(settings.volume) }
                PlayerVolumeSlider(vol, { vol = it; graph.player.setVolume(it) }, Modifier.widthIn(max = 140.dp).width(120.dp))
                Spacer(Modifier.width(8.dp))
            }
        }
    }
    }
}

@Composable
private fun EqBarButton(settings: app.nocturne.data.Settings) {
    if (!app.nocturne.data.Feature.EQUALIZER.on()) return
    var open by remember { mutableStateOf(false) }
    val on = settings.eqEnabled || settings.playbackSpeed != 1f
    TransportButton(Icons.Rounded.GraphicEq, "Equalizer and speed", { open = true },
        tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    if (open) AudioPanel { open = false }
}

@Composable
internal fun AudioPanel(onDismiss: () -> Unit) {
    val style = app.nocturne.ui.kit.LocalDesignStyle.current
    if (style.hasOwnPlayer()) StyledAudioPopup(style, onDismiss) else AudioSheet(onDismiss)
}

private fun fmtTime(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
}
