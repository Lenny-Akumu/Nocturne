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

/** Over a card's artwork: the badge when all of it is here, a thin bar while part of it is. */
@Composable
fun OfflineMark(count: OfflineCount, modifier: Modifier = Modifier) {
    if (count.all) DownloadedBadge(modifier.padding(6.dp), 22.dp)
    else LinearProgressIndicator(
        progress = { count.done / count.total.toFloat() },
        modifier = modifier.fillMaxWidth().padding(start = 8.dp, end = 34.dp, top = 7.dp, bottom = 14.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        drawStopIndicator = {},
    )
}

/** Under a playlist's buttons: how much is on the device, and a way to get the rest. */
@Composable
fun OfflineStatus(count: OfflineCount, downloading: Int, onDownload: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(MaterialTheme.shapes.large)
            .background(cs.primaryContainer.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (count.all) DownloadedBadge(size = 26.dp)
        else Box(Modifier.size(26.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Download, null, Modifier.size(17.dp), tint = cs.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (count.all) t("Downloaded") else t("%s of %s downloaded", count.done, count.total),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer,
            )
            if (!count.all) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { count.done / count.total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                    drawStopIndicator = {},
                )
                if (downloading > 0) Text(t("%s downloading", downloading), style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer.copy(alpha = 0.75f), modifier = Modifier.padding(top = 4.dp))
            } else Text(t("Plays without internet"), style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.75f))
        }
        if (!count.all && downloading == 0 && onDownload != null) {
            Spacer(Modifier.width(2.dp))
            // tight padding: the default one squeezed "4 of 6 downloaded" onto two lines on phones
            FilledTonalButton(onClick = onDownload, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(t("Get the rest")) }
        }
    }
}
