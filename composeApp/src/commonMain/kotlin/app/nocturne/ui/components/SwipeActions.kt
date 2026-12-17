package app.nocturne.ui.components

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.PlatformKind
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.platformKind
import app.nocturne.ui.kit.Icon
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class SwipeAction(val id: String, val label: String, val icon: ImageVector, val color: Long) {
    OFF("off", "Off", Icons.Rounded.Delete, 0xFF000000),
    PLAY_NEXT("play_next", "Play next", Icons.AutoMirrored.Rounded.PlaylistPlay, 0xFF3B82F6),
    QUEUE("queue", "Add to queue", Icons.AutoMirrored.Rounded.QueueMusic, 0xFF14B8A6),
    LIKE("like", "Like", Icons.Rounded.Favorite, 0xFFEC4899),
    REMOVE("remove", "Remove", Icons.Rounded.Delete, 0xFFE5484D),
    NOT_INTERESTED("not_interested", "Not interested", Icons.Rounded.ThumbDownOffAlt, 0xFFF59E0B),
    DOWNLOAD("download", "Download", Icons.Rounded.Download, 0xFF22C55E),
    RADIO("radio", "Start radio", Icons.Rounded.Radio, 0xFF8B5CF6);

    // the row leaves the list, so it slides away instead of springing back
    val dismisses get() = this == REMOVE || this == NOT_INTERESTED

    fun availableIn(ctx: TrackMenuContext) = when (this) {
        OFF -> false
        REMOVE -> ctx.playlistId != null || ctx.remotePlaylist != null || ctx.queueIndex != null || ctx.inLiked
        else -> true
    }

    fun run(track: Track, ctx: TrackMenuContext) {
        val g = AppGraph.instance
        when (this) {
            OFF -> Unit
            PLAY_NEXT -> if (g.player.playNext(listOf(track))) g.toast(t("Will play next")) else g.toast(t("Already playing"))
            QUEUE -> if (g.player.addToQueue(listOf(track))) g.toast(t("Added to queue")) else g.toast(t("Already playing"))
            LIKE -> {
                val had = g.library.state.value.liked.any { it.key == track.key }
                g.toggleLike(track)
                g.toast(t(if (had) "Removed from liked" else "Added to liked"))
            }
            REMOVE -> removeInContext(track, ctx)
            NOT_INTERESTED -> g.notInterested(track)
            DOWNLOAD -> { g.downloads.enqueue(listOf(track)); g.toast(t("Downloading “%s”", track.title)) }
            RADIO -> g.player.startRadio(track)
        }
    }

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/** Swipe a song row: right reveals [start], left reveals [end]. Touch screens only. */
@Composable
fun SwipeActions(track: Track, ctx: TrackMenuContext, enabled: Boolean = true, content: @Composable () -> Unit) {
    val settings by AppGraph.instance.settings.state.collectAsState()
    val start = SwipeAction.of(settings.swipeRight).takeIf { it.availableIn(ctx) }
    val end = SwipeAction.of(settings.swipeLeft).takeIf { it.availableIn(ctx) }
    if (!enabled || platformKind == PlatformKind.DESKTOP || (start == null && end == null)) { content(); return }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(false) }
    val x = offset.value
    val action = if (x > 0) start else if (x < 0) end else null
    Swiped(x, action, armed, Modifier.onSizeChanged { width = it.width }, Modifier.pointerInput(start, end) {
        detectHorizontalDragGestures(
            onDragEnd = {
                val v = offset.value
                val limit = width * 0.3f
                val hit = if (v > limit) start else if (v < -limit) end else null
                armed = false
                scope.launch {
                    if (hit != null && hit.dismisses) {
                        offset.animateTo(if (v > 0) width.toFloat() else -width.toFloat())
                        hit.run(track, ctx)
                        offset.snapTo(0f)
                    } else {
                        hit?.run(track, ctx)
                        offset.animateTo(0f)
                    }
                }
            },
            onDragCancel = { armed = false; scope.launch { offset.animateTo(0f) } },
        ) { change, dx ->
            val next = (offset.value + dx).let { if ((it > 0 && start == null) || (it < 0 && end == null)) 0f else it }
            change.consume()
            scope.launch { offset.snapTo(next) }
            val now = abs(next) > width * 0.3f
            if (now != armed) {
                armed = now
                if (now) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
    }, content)
}

/**
 * The row moved [x] px sideways with [action] under it. Drag deltas are physical pixels, so
 * offsets and sides are absolute too: in RTL a right swipe still moves the row right.
 */
@Composable
internal fun Swiped(x: Float, action: SwipeAction?, armed: Boolean, modifier: Modifier = Modifier, rowModifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val pop by animateFloatAsState(if (armed) 1.2f else 1f, label = "swipe-pop")
    Box(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .drawBehind {
                if (action == null) return@drawBehind
                val c = Color(action.color).copy(alpha = if (armed) 1f else 0.55f)
                if (x > 0) drawRect(c, size = Size(x, size.height))
                else drawRect(c, topLeft = Offset(size.width + x, 0f), size = Size(-x, size.height))
            },
    ) {
        // the icon lives under the row: only the strip the row has uncovered shows it
        if (action != null) Box(
            Modifier.matchParentSize()
                .drawWithContent { clipRect(left = if (x > 0) 0f else size.width + x, right = if (x > 0) x else size.width) { this@drawWithContent.drawContent() } }
                .padding(horizontal = 24.dp),
            contentAlignment = if (x > 0) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
        ) {
            Icon(action.icon, null, Modifier.size(24.dp).scale(pop), tint = Color.White)
        }
        Box(Modifier.absoluteOffset { IntOffset(x.roundToInt(), 0) }.then(rowModifier)) { content() }
    }
}

/** Removes [track] from wherever the row lives (queue, playlist, Liked), with an Undo on the snackbar. */
fun removeInContext(track: Track, ctx: TrackMenuContext) {
    val g = AppGraph.instance
    when {
        ctx.queueIndex != null -> {
            val at = g.player.state.value.queue.indexOfFirst { it.key == track.key }
            g.player.removeFromQueue(ctx.queueIndex, track)
            g.toast(t("Removed from queue")) {
                if (g.player.addToQueue(listOf(track)) && at >= 0) g.player.move(g.player.state.value.queue.lastIndex, at)
            }
        }
        ctx.playlistId != null -> {
            val pid = ctx.playlistId
            val at = g.library.playlist(pid)?.tracks?.indexOfFirst { it.key == track.key } ?: -1
            g.library.removeFromPlaylist(pid, track)
            g.toast(t("Removed from playlist")) { g.library.insertIntoPlaylist(pid, track, if (at < 0) Int.MAX_VALUE else at) }
        }
        ctx.remotePlaylist != null -> {
            val ref = ctx.remotePlaylist
            // already on its way out (a second swipe before the list reloads)
            if (g.remotePlaylists.remove(ref, track) == null) return
            g.toast(t("Removed from %s", ref.title)) { g.remotePlaylists.add(ref, listOf(track)) }
        }
        ctx.inLiked -> {
            g.toggleLike(track)
            g.toast(t("Removed from liked")) { g.toggleLike(track) }
        }
    }
}
