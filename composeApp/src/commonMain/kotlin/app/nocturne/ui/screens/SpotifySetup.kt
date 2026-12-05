package app.nocturne.ui.screens

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.BuildInfo
import app.nocturne.i18n.t
import app.nocturne.model.Source
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import app.nocturne.ui.kit.OutlinedButton
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.TextButton

internal val SPOTIFY_REDIRECTS = listOf("nocturne://spotify-callback", "http://127.0.0.1:43821/callback")

private val ClientIdShape = Regex("^[0-9a-fA-F]{32}$")

/** Step-by-step: make your own Spotify app, paste its Client ID, sign in. */
@Composable
fun SpotifySetupDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val graph = AppGraph.instance
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var step by remember { mutableIntStateOf(0) }
    var clientId by remember { mutableStateOf(graph.settings.state.value.spotifyClientId) }
    var copied by remember { mutableStateOf<String?>(null) }
    val valid = ClientIdShape.matches(clientId)
    val last = 4
    fun copy(s: String) { clipboard.setText(AnnotatedString(s)); copied = s }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { SourceBadge(Source.SPOTIFY, size = 32.dp) },
        title = { Text(t("Connect Spotify")) },
        text = {
            Column(Modifier.scrollWithBar(rememberScrollState()).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Dots(step, last + 1)
                when (step) {
                    0 -> {
                        Text(t("Why is there a setup?"), style = MaterialTheme.typography.titleSmall)
                        Text(t("Spotify only lets small apps sign in people their owner has added by hand, at most a few accounts. So instead of one shared app that would be full after a few people, you make your own free one. It takes 2–3 minutes and you do it once."), style = MaterialTheme.typography.bodyMedium)
                        Hint("You need: a Spotify account and a browser. Spotify may ask for Premium on the account that owns the app.")
                        Hint("No passwords or secrets go into Nocturne: you sign in on Spotify's own page.")
                        Hint("Don't want to bother? Playlists and albums can be imported by link without signing in.")
                    }
                    1 -> {
                        Title(1, "Create the app")
                        Text(t("Open the dashboard, sign in with your Spotify account and accept the terms if asked. Then fill in the form:"), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { uri.openUri("https://developer.spotify.com/dashboard/create") }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Box(Modifier.width(8.dp)); Text(t("Open Spotify dashboard"))
                        }
                        Field("App name", "Nocturne", ::copy, copied)
                        Field("App description", "My music player", ::copy, copied)
                        Text(t("Website: leave empty."), style = MaterialTheme.typography.bodySmall)
                    }
                    2 -> {
                        Title(2, "Redirect URIs")
                        Text(t("In the same form, paste each address into “Redirect URIs” and press Add after each one:"), style = MaterialTheme.typography.bodyMedium)
                        SPOTIFY_REDIRECTS.forEach { Field(null, it, ::copy, copied) }
                        Text(t("Then under “Which API/SDKs are you planning to use?” tick Web API, tick the terms box and press Save."), style = MaterialTheme.typography.bodyMedium)
                        Hint("Must match exactly: no space or slash at the end. Spotify does not allow “localhost”, so it's 127.0.0.1.")
                    }
                    3 -> {
                        Title(3, "Let your account in")
                        Text(t("On the app page open Settings → User Management. Enter any name and the email of your Spotify account, then press Add user."), style = MaterialTheme.typography.bodyMedium)
                        Hint("Your Spotify email: spotify.com → Account → Edit profile. If you sign in with Google or Apple, it's that email.")
                        Hint("Friends can use the same app: add their emails here too (Spotify allows only a few).")
                    }
                    else -> {
                        Title(4, "Paste the Client ID")
                        Text(t("On the app page open Settings → Basic Information and copy the Client ID. The Client secret is not needed."), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            clientId, { clientId = it.trim() },
                            label = { Text(t("Client ID")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            isError = clientId.isNotEmpty() && !valid,
                            supportingText = {
                                Text(t(when {
                                    clientId.isEmpty() -> "32 letters and digits"
                                    valid -> "Looks right"
                                    else -> "A Client ID is 32 letters and digits. Make sure it's not the Client secret."
                                }))
                            },
                            trailingIcon = {
                                if (valid) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                else IconButton(onClick = { clipboard.getText()?.text?.trim()?.let { clientId = it } }) { Icon(Icons.Rounded.ContentPaste, t("Paste")) }
                            },
                        )
                        Text(t("If something goes wrong"), style = MaterialTheme.typography.titleSmall)
                        Hint("“INVALID_CLIENT: Invalid redirect URI”: go back to step 2, check both addresses and press Save.")
                        Hint("“Invalid client”: the Client ID was copied with a mistake.")
                        Hint("Signed in, but Spotify sections are empty or “403”: your email isn't in User Management (step 3).")
                    }
                }
            }
        },
        confirmButton = {
            if (step < last) Button(onClick = { step++ }) { Text(t(if (step == 0) "Start" else "Next")) }
            else Button(enabled = valid || (clientId.isEmpty() && BuildInfo.SPOTIFY_CLIENT_ID.isNotBlank()), onClick = {
                graph.settings.update { it.copy(spotifyClientId = clientId) }
                onDone()
            }) { Text(t("Continue with Spotify")) }
        },
        dismissButton = {
            if (step > 0) TextButton(onClick = { step-- }) { Text(t("Back")) }
            else TextButton(onClick = onDismiss) { Text(t("Cancel")) }
        },
    )
}

@Composable
private fun Dots(step: Int, count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 2.dp)) {
        repeat(count) { i ->
            val cs = MaterialTheme.colorScheme
            Box(Modifier.height(4.dp).width(if (i == step) 22.dp else 10.dp).clip(pxCircle).background(if (i <= step) cs.primary else cs.outlineVariant))
        }
    }
}

@Composable
private fun Title(n: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(pxCircle).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Text("$n", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.width(10.dp))
        Text(t(text), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Hint(text: String) {
    Row {
        Text("•", modifier = Modifier.width(14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(t(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Field(label: String?, value: String, copy: (String) -> Unit, copied: String?) {
    Column {
        label?.let { Text(t(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Row(
            Modifier.fillMaxWidth().clip(pxRound(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { copy(value) }) {
                Icon(if (copied == value) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy, t("Copy"), tint = if (copied == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
