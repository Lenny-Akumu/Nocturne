package app.nocturne.ui.components

import app.nocturne.model.isOnline
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import app.nocturne.ui.kit.FilledTonalButton
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Track
import app.nocturne.ui.screens.LikedRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Rows that aren't on the device fade back in a list that mostly is. */
val LocalOfflineDim = compositionLocalOf { false }

data class OfflineCount(val done: Int, val total: Int) {
    val all get() = total > 0 && done >= total
    val any get() = done > 0
    /** Most of it is here: the missing ones are the exception worth pointing out. */
    val mostly get() = done > 0 && done * 2 >= total
}

fun offlineCount(tracks: List<Track>, downloaded: Set<String>): OfflineCount {
    val online = tracks.filter { it.source.isOnline }.distinctBy { it.key }
    return OfflineCount(online.count { it.key in downloaded }, online.size)
}

/** How much of [ref] is downloaded; null until known or when nothing of it is saved. */
@Composable
fun rememberOffline(ref: CollectionRef): OfflineCount? {
    val graph = AppGraph.instance
    val dl by graph.downloads.items.collectAsState()
    if (dl.isEmpty() || ref.type == CollectionType.ARTIST) return null
    if (ref.type == CollectionType.LOCAL) {
        val lib by graph.library.state.collectAsState()
        val tracks = if (ref.id == LikedRef.id) lib.liked else lib.playlists.firstOrNull { it.id == ref.id }?.tracks ?: return null
        return remember(tracks, dl) { offlineCount(tracks, dl.keys) }.takeIf { it.any }
    }
    // the index loads late and pages get saved while the card is on screen
    val saved by app.nocturne.data.OfflinePages.entries.collectAsState()
    val kept = saved.any { it.ref.key == ref.key }
    var count by remember(ref.key) { mutableStateOf<OfflineCount?>(null) }
    LaunchedEffect(ref.key, dl.size, kept) {
        count = withContext(Dispatchers.Default) {
            app.nocturne.data.OfflinePages.trackKeys(ref)?.let { keys -> OfflineCount(keys.count { it in dl }, keys.size) }
        }
    }
    return count?.takeIf { it.any }
}

/** The "on this device" mark: a filled disc so it reads at a glance, ringed to stand off the artwork. */
@Composable
fun DownloadedBadge(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.size(size).clip(CircleShape).background(cs.primary).border(1.5.dp, cs.surface, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.DownloadDone, t("Downloaded"), Modifier.size(size * 0.62f), tint = cs.onPrimary) }
}

/** Not all here yet: a disc that fills round as songs land. */
@Composable
fun DownloadRing(progress: Float, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.size(size).clip(CircleShape).background(cs.surface).border(1.5.dp, cs.surface, CircleShape), contentAlignment = Alignment.Center) {
        app.nocturne.ui.kit.CircularProgressIndicator(
            progress = { progress }, modifier = Modifier.size(size * 0.78f), strokeWidth = size * 0.12f,
            color = cs.primary, trackColor = cs.onSurface.copy(alpha = 0.18f),
        )
    }
}

/** Over a card's artwork: the badge when all of it is here, a filling ring while part of it is. */
@Composable
fun OfflineMark(count: OfflineCount, modifier: Modifier = Modifier) {
    if (count.all) DownloadedBadge(modifier.padding(6.dp), 22.dp)
    else DownloadRing(count.done / count.total.toFloat(), modifier.padding(6.dp), 22.dp)
}

/** A playlist's download button: ringed with how much is here, the details in a popup. */
@Composable
fun OfflineButton(count: OfflineCount?, downloading: Int, enabled: Boolean, onDownload: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val started = count != null && (count.any || downloading > 0)
    Box(contentAlignment = Alignment.Center) {
        if (started && count?.all != true) app.nocturne.ui.kit.CircularProgressIndicator(
            progress = { count!!.done / count.total.toFloat() }, modifier = Modifier.matchParentSize(), strokeWidth = 3.dp,
            color = cs.primary, trackColor = cs.onSurface.copy(alpha = 0.15f),
        )
        app.nocturne.ui.kit.FilledTonalIconButton(
            onClick = { if (started) open = true else onDownload?.invoke() },
            enabled = enabled,
            modifier = if (started) Modifier.padding(4.dp) else Modifier,
        ) {
            if (count?.all == true) Icon(Icons.Rounded.DownloadDone, t("Downloaded"), tint = cs.primary)
            else Icon(Icons.Rounded.Download, t("Download"), tint = if (started) cs.primary else androidx.compose.material3.LocalContentColor.current)
        }
        if (open && count != null) androidx.compose.material3.DropdownMenu(expanded = true, onDismissRequest = { open = false }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).width(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (count.all) t("Downloaded") else t("%s of %s downloaded", count.done, count.total),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                )
                if (count.all) Text(t("Plays without internet"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                else {
                    LinearProgressIndicator(
                        progress = { count.done / count.total.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        drawStopIndicator = {},
                    )
                    if (downloading > 0) Text(t("%s downloading", downloading), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    else if (onDownload != null) {
                        Spacer(Modifier.height(2.dp))
                        FilledTonalButton(onClick = { open = false; onDownload() }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(t("Get the rest")) }
                    }
                }
            }
        }
    }
}
