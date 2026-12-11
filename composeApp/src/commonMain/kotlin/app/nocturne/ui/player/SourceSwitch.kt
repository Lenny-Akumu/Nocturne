package app.nocturne.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.model.isOnline
import app.nocturne.player.PlayerController
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.CircularProgressIndicator
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.ListItem
import app.nocturne.ui.kit.LocalDesignStyle
import app.nocturne.ui.kit.TextButton
import kotlinx.coroutines.launch

// Services the current song can move to: the enabled online ones, plus its own so it shows as current.
private fun switchTargets(track: Track): List<Source> {
    val enabled = AppGraph.instance.enabledProviders().map { it.source }.filter { it.isOnline }
    return (if (track.source.isOnline && track.source !in enabled) listOf(track.source) + enabled else enabled).distinct()
}

private fun canSwitch(track: Track) = switchTargets(track).any { it != track.source }

/** The service badge in the player; a tap offers the same song from another service. */
@Composable
fun SourceSwitchBadge(track: Track, size: Dp, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val tap = if (canSwitch(track)) Modifier.clip(CircleShape).clickable(onClickLabel = t("Play from")) { open = true } else Modifier
    SourceBadge(track.source, modifier.then(tap), size)
    if (open) SourceSwitchPicker(track) { open = false }
}

/** The service name as text (Linux, Arch, Terminal players), tappable the same way. */
@Composable
fun SourceSwitchLabel(track: Track, text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val tap = if (canSwitch(track)) Modifier.clickable(onClickLabel = t("Play from")) { open = true } else Modifier
    Text(text, modifier.then(tap), color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (open) SourceSwitchPicker(track) { open = false }
}

@Composable
fun SourceSwitchPicker(track: Track, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<Source?>(null) }
    // services that can't take the song, with why
    var missed by remember { mutableStateOf(emptyMap<Source, String>()) }
    val targets = remember(track.key) { switchTargets(track) }
    val pick: (Source) -> Unit = pick@{ s ->
        if (busy != null) return@pick
        if (s == track.source) { onDismiss(); return@pick }
        busy = s
        scope.launch {
            // closing the picker cancels the lookup: that's not a miss
            val result = try {
                graph.player.switchSource(s)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlayerController.Switch.NOT_FOUND
            }
            busy = null
            val why = when (result) {
                PlayerController.Switch.DONE -> { onDismiss(); return@launch }
                PlayerController.Switch.PREVIEW_ONLY -> t("Only a 30-second preview is available on %s", s.label)
                PlayerController.Switch.NOT_FOUND -> t("Not found on %s", s.label)
            }
            // the toast sits under the full player: say it in the picker too
            missed = missed + (s to why)
            graph.toast(why)
        }
    }
    val style = LocalDesignStyle.current
    if (style.hasOwnPlayer()) {
        StyledMenuFrame(style, onDismiss) {
            StyledMenuHeader(style, track)
            targets.forEach { s ->
                val icon = when { s == track.source -> Icons.Rounded.Check; s == busy -> Icons.Rounded.HourglassTop; else -> Icons.Rounded.SwapHoriz }
                val label = when { s == busy -> s.label + " …"; s in missed -> missed.getValue(s); else -> s.label }
                StyledMenuRow(style, icon, label, s in missed) { pick(s) }
            }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Play from")) },
        text = {
            Column {
                targets.forEach { s ->
                    ListItem(
                        headlineContent = { Text(s.label) },
                        supportingContent = missed[s]?.let { why -> { Text(why, color = MaterialTheme.colorScheme.error) } },
                        leadingContent = { SourceBadge(s, size = 24.dp) },
                        trailingContent = when {
                            s == busy -> ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
                            s == track.source -> ({ Icon(Icons.Rounded.Check, t("Current"), Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) })
                            else -> null
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = busy == null) { pick(s) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}
