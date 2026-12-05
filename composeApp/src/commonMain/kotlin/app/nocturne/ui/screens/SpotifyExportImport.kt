package app.nocturne.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.data.SpotifyExport
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.OutlinedButton
import app.nocturne.ui.kit.TextButton
import app.nocturne.ui.rememberFilePicker
import app.nocturne.ui.unzip

/** Move playlists and liked songs from Spotify's own data archive, without signing in. */
@Composable
fun SpotifyExportDialog(onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val uri = LocalUriHandler.current
    var data by remember { mutableStateOf<SpotifyExport.Result?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var liked by remember { mutableStateOf(true) }
    var skipped by remember { mutableStateOf(setOf<String>()) }
    var done by remember { mutableStateOf<String?>(null) }
    val pick = rememberFilePicker(setOf("zip", "json"), multiple = true) { files ->
        error = null
        data = try {
            SpotifyExport.read(files) { unzip(it) }.also { if (it == null) error = t("No playlists or liked songs in these files. Choose the zip from Spotify, or Playlist1.json and YourLibrary.json from it.") }
        } catch (e: SpotifyExport.ZipUnsupported) {
            error = t("Open the zip in the Files app to unpack it, then choose Playlist1.json and YourLibrary.json from the folder."); null
        }
    }

    fun import(d: SpotifyExport.Result) {
        val lib = graph.library
        var lists = 0
        var songs = 0
        d.playlists.filter { it.first !in skipped }.forEach { (name, tracks) ->
            val same = lib.state.value.playlists.firstOrNull { it.name == name }
            if (same != null) lib.addToPlaylist(same.id, tracks) else lib.createPlaylist(name, tracks)
            lists++; songs += tracks.size
        }
        val before = lib.state.value.liked.size
        if (liked && d.liked.isNotEmpty()) lib.mergeLiked(d.liked)
        val added = lib.state.value.liked.size - before
        done = t("Imported %s playlists (%s songs) and %s liked songs", lists, songs, added)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { SourceBadge(Source.SPOTIFY, size = 32.dp) },
        title = { Text(t("Move from Spotify without signing in")) },
        text = {
            Column(Modifier.scrollWithBar(rememberScrollState()).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val d = data
                when {
                    done != null -> Text(done!!, style = MaterialTheme.typography.bodyLarge)
                    d == null -> {
                        Text(t("Spotify can send you a copy of your account data. Nocturne reads your playlists and liked songs from it in seconds."), style = MaterialTheme.typography.bodyMedium)
                        Line(1, "Open Spotify's privacy page and sign in.")
                        OutlinedButton(onClick = { uri.openUri("https://www.spotify.com/account/privacy/") }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Box(Modifier.width(8.dp)); Text(t("Open Spotify privacy page"))
                        }
                        Line(2, "Under “Download your data” tick “Account data” and press Request data. Confirm in the email Spotify sends.")
                        Line(3, "In a few days (up to 5) Spotify emails a link to the archive. Download it.")
                        Line(4, "Press the button below and choose the zip. On iPhone unpack it in Files first and choose Playlist1.json and YourLibrary.json.")
                        Text(t("Songs play through YouTube Music, like other Spotify songs without an account."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                    else -> {
                        Text(t("Found in the archive:"), style = MaterialTheme.typography.titleSmall)
                        if (d.liked.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(liked, { liked = it })
                            Text(t("Liked songs") + " · ${d.liked.size}", style = MaterialTheme.typography.bodyMedium)
                        }
                        d.playlists.forEach { (name, tracks) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(name !in skipped, { on -> skipped = if (on) skipped - name else skipped + name })
                                Text("$name · ${tracks.size}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val d = data
            when {
                done != null -> TextButton(onClick = onDismiss) { Text(t("Done")) }
                d == null -> Button(onClick = pick) { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)); Box(Modifier.width(8.dp)); Text(t("Choose archive")) }
                else -> Button(enabled = liked || skipped.size < d.playlists.size, onClick = { import(d) }) { Text(t("Import")) }
            }
        },
        dismissButton = { if (done == null) TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun Line(n: Int, text: String) {
    Row {
        Text("$n.", modifier = Modifier.width(20.dp), style = MaterialTheme.typography.bodyMedium)
        Text(t(text), style = MaterialTheme.typography.bodyMedium)
    }
}
