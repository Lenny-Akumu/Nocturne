package app.nocturne.ui.screens

import app.nocturne.data.userMessage
import app.nocturne.data.isCancellation
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.nowMillis
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import app.nocturne.ui.kit.Card
import app.nocturne.ui.kit.CircularProgressIndicator
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.OutlinedButton
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Nocturne account: sign in once, get the library, settings, history and logins on every device. */
@Composable
fun CloudAccountCard() {
    val graph = AppGraph.instance
    val st by graph.cloud.state.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var vault by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }

    fun run(block: suspend () -> Unit) {
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (e.isCancellation()) throw e; error = e.userMessage() ?: t("Sign-in failed") } finally { busy = false }
        }
    }

    Card(shape = pxRound(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(18.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val s = st.session
            if (s == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Nocturne account"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(t("Sign in once and your library, settings, history and service logins follow you to every device."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                    Text(t("Finish signing in in the browser"), style = MaterialTheme.typography.bodySmall)
                }
                ProviderButton("Continue with Google", Color.White, Color(0xFF1F1F1F), mark = "G") { run { graph.cloud.signInGoogle() } }
                OutlinedButton(onClick = { email = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Mail, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Sign in with email"))
                }
                Text(t("Optional. Nocturne works the same without an account."), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val p = st.profile
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val avatar = p?.avatar ?: s.avatar
                    if (avatar != null) Artwork(avatar, Modifier.size(52.dp).clip(pxCircle))
                    else Box(Modifier.size(52.dp).clip(pxCircle).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text((p?.displayName ?: s.name ?: s.email ?: "?").take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p?.displayName ?: s.name ?: s.email ?: t("Nocturne account"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        p?.username?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        s.email?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    IconButton(onClick = { edit = true }) { Icon(Icons.Rounded.Edit, t("Edit profile")) }
                }
                SyncLine(st.syncing, st.lastSync, st.error) { graph.cloud.syncNowAsync() }
                Text(t("Library, playlists, settings and listening history sync automatically."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().clip(pxRound(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (st.vaultOn) Icons.Rounded.Lock else Icons.Rounded.Key, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Service logins"), style = MaterialTheme.typography.titleSmall)
                        Text(t(when {
                            st.vaultOn -> "Encrypted with your passphrase and synced"
                            st.vaultLocked -> "Saved in your account. Enter the passphrase to use them here."
                            else -> "Off. Turn on to sign in to YouTube Music, Spotify and SoundCloud once for all devices."
                        }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vault = true }) { Text(t(when { st.vaultOn -> "Manage"; st.vaultLocked -> "Unlock"; else -> "Turn on" })) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { run { graph.cloud.signOut() } }) { Text(t("Sign out")) }
                    TextButton(onClick = { delete = true }) { Text(t("Delete account"), color = MaterialTheme.colorScheme.error) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }

    if (email) EmailSignInDialog { email = false }
    if (edit) st.profile?.let { ProfileDialog(it.username, it.displayName ?: st.session?.name.orEmpty()) { edit = false } }
    if (vault) VaultDialog(st.vaultOn, st.vaultLocked) { vault = false }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false },
        title = { Text(t("Delete your account?")) },
        text = { Text(t("Your profile, friends, shares and everything synced to the cloud will be deleted for good. What's on this device stays.")) },
        confirmButton = { Button(onClick = { delete = false; run { graph.cloud.deleteAccount() } }) { Text(t("Delete")) } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text(t("Cancel")) } },
    )
}

@Composable
private fun SyncLine(syncing: Boolean, last: Long, error: String?, onSync: () -> Unit) {
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = nowMillis() } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(if (error == null) Icons.Rounded.CloudDone else Icons.Rounded.Cloud, null, Modifier.size(18.dp),
            tint = if (error == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(8.dp))
        val mins = ((now - last) / 60_000).coerceAtLeast(0)
        Text(
            when {
                syncing -> t("Syncing…")
                error != null -> error
                last == 0L -> t("Not synced yet")
                mins < 1 -> t("Synced just now")
                mins < 60 -> t("Synced %s min ago", mins.toString())
                else -> t("Synced %s h ago", (mins / 60).toString())
            },
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(onClick = onSync, enabled = !syncing) { Icon(Icons.Rounded.Sync, t("Sync now")) }
    }
}

@Composable
private fun EmailSignInDialog(onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val validEmail = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(address.trim())
    val digits = code.filter { it.isDigit() }

    fun go(block: suspend () -> Unit) {
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (e.isCancellation()) throw e; error = e.userMessage() } finally { busy = false }
        }
    }
    fun verify() = go { graph.cloud.verifyCode(address, digits); onDismiss() }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Mail, null) },
        title = { Text(t("Sign in with email")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!sent) {
                    Text(t("We'll send a code to your email. No password needed."), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(address, { address = it.trim() }, label = { Text(t("Email")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                } else {
                    Text(t("Enter the code from the email sent to %s", address), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        code, { v -> code = v.filter { it.isDigit() }.take(8); if (code.length == 8) verify() },
                        label = { Text(t("Code")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = MaterialTheme.typography.headlineSmall.letterSpacing),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        trailingIcon = {
                            IconButton(onClick = { clipboard.getText()?.text?.filter { it.isDigit() }?.take(8)?.let { code = it; if (it.length >= 6) verify() } }) {
                                Icon(Icons.Rounded.ContentPaste, t("Paste"))
                            }
                        },
                    )
                    Text(t("Didn't get it? Check Spam, or wait a minute and send again."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { go { graph.cloud.sendCode(address) } }, enabled = !busy) { Text(t("Send again")) }
                }
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (!sent) Button(enabled = validEmail && !busy, onClick = { go { graph.cloud.sendCode(address); sent = true } }) { Text(t("Send code")) }
            else Button(enabled = digits.length >= 6 && !busy, onClick = { verify() }) { Text(t("Sign in")) }
        },
        dismissButton = {
            if (sent) TextButton(onClick = { sent = false; code = ""; error = null }) { Text(t("Back")) }
            else TextButton(onClick = onDismiss) { Text(t("Cancel")) }
        },
    )
}

@Composable
private fun ProfileDialog(username: String, displayName: String, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(username) }
    var name by remember { mutableStateOf(displayName) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Edit profile")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text(t("Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(user, { user = it.filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' }.take(24) },
                    label = { Text(t("Username")) }, prefix = { Text("@") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text(t("Friends find you by it. 3–24 letters, digits, _ or .")) })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = !busy && user.length >= 3, onClick = {
                busy = true
                scope.launch { error = graph.cloud.updateProfile(user, name); busy = false; if (error == null) onDismiss() }
            }) { Text(t("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun VaultDialog(on: Boolean, locked: Boolean, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val fresh = !on && !locked
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text(t(if (on) "Service logins" else if (locked) "Unlock service logins" else "Sync service logins")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (on) {
                    Text(t("Your YouTube Music, Spotify, SoundCloud and Last.fm logins are encrypted on this device with your passphrase before they go to the cloud. Nobody else can read them, including us."), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(t(if (locked) "Enter the passphrase you chose on your other device." else "Pick a passphrase. Logins are encrypted with it on your device, so nobody else can read them, including us."), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(pass, { pass = it }, label = { Text(t("Passphrase")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    if (fresh) {
                        OutlinedTextField(again, { again = it }, label = { Text(t("Repeat passphrase")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Text(t("If you forget it, the saved logins can't be recovered. You'd just sign in to the services again."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (on) TextButton(onClick = { scope.launch { graph.cloud.vaultOff(removeFromCloud = true); onDismiss() } }) {
                Text(t("Turn off and remove from cloud"), color = MaterialTheme.colorScheme.error)
            } else Button(enabled = !busy && pass.length >= 8 && (!fresh || pass == again), onClick = {
                busy = true; error = null
                scope.launch { error = graph.cloud.setPassphrase(pass); busy = false; if (error == null) onDismiss() }
            }) { Text(t(if (locked) "Unlock" else "Turn on")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t(if (on) "Close" else "Cancel")) } },
    )
}
