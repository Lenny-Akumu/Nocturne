package app.nocturne.ui.screens

import app.nocturne.ui.components.onRightClick
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Diversity3
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.AppForeground
import app.nocturne.data.ChatLinks
import app.nocturne.data.ChatMessage
import app.nocturne.data.Outgoing
import app.nocturne.data.ChatTimeline
import app.nocturne.data.Dna
import app.nocturne.data.Friend
import app.nocturne.data.MusicDna
import app.nocturne.data.SocialState
import app.nocturne.data.SocialStatus
import app.nocturne.data.SocialUser
import app.nocturne.data.playableForFriend
import app.nocturne.data.summary
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.ui.Screen
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.LoadingBox
import app.nocturne.ui.components.LocalTrackMenu
import app.nocturne.ui.components.MessageBox
import app.nocturne.ui.components.TrackMenuContext
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import app.nocturne.ui.kit.Card
import app.nocturne.ui.kit.FilledTonalButton
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.Switch
import app.nocturne.ui.kit.TextButton
import app.nocturne.ui.style.pixel.pxCircle
import app.nocturne.ui.style.pixel.pxRound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared bits for the friends pages. */
object SocialUi {
    /** A song waiting for "Send to a friend". */
    var sendTrack by mutableStateOf<Track?>(null)

    fun play(track: Track) {
        val g = AppGraph.instance
        if (!track.playableForFriend) g.toast(t("This song is only on their device"))
        else g.player.playTrack(track)
    }
}

fun ago(at: Long, now: Long = nowMillis()): String {
    val m = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> t("just now")
        m < 60 -> t("%s min ago", m)
        m < 60 * 24 -> t("%s h ago", m / 60)
        else -> t("%s d ago", m / 1440)
    }
}

@Composable
private fun PageTop(title: String, actions: @Composable () -> Unit = {}) {
    val nav = AppGraph.instance.navigator
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (nav.canGoBack) IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("Back")) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun FriendAvatar(user: SocialUser, size: Dp, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    if (user.avatar != null) Artwork(user.avatar, modifier.size(size).clip(pxCircle), pxCircle)
    else Box(modifier.size(size).clip(pxCircle).background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))), contentAlignment = Alignment.Center) {
        Text(user.label.take(1).uppercase(), color = cs.onPrimary, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

@Composable
fun CountBadge(n: Int, modifier: Modifier = Modifier) {
    if (n <= 0) return
    val cs = MaterialTheme.colorScheme
    Box(modifier.defaultMinSize(20.dp, 20.dp).clip(pxCircle).background(cs.error).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(if (n > 99) "99+" else "$n", color = cs.onError, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

/** Red dot on the profile picture while a friend request waits. */
@Composable
fun RequestDot(content: @Composable () -> Unit) {
    val st by AppGraph.instance.social.state.collectAsState()
    Box {
        content()
        if (st.pendingIn > 0) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(pxCircle).background(MaterialTheme.colorScheme.surface).padding(2.dp)) {
            Box(Modifier.fillMaxSize().clip(pxCircle).background(Color(0xFFFF3B30)))
        }
    }
}

/** Shows up next to the profile while there are unread messages. */
@Composable
fun UnreadChatsButton() {
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    if (st.unreadTotal <= 0) return
    Box {
        IconButton(onClick = { graph.navigator.push(Screen.Chats) }) { Icon(Icons.AutoMirrored.Rounded.Chat, t("Chats"), tint = MaterialTheme.colorScheme.onSurface) }
        CountBadge(st.unreadTotal, Modifier.align(Alignment.TopEnd))
    }
}

/** Signed out, not set up, loading or offline; null when the page can show itself. */
@Composable
private fun StatusBox(st: SocialState): Boolean {
    val graph = AppGraph.instance
    when (st.status) {
        SocialStatus.SIGNED_OUT -> MessageBox(Icons.Rounded.Group, "Sign in to add friends", "Friends, chat and Music DNA use your Nocturne account.", actionLabel = "Sign in") {
            graph.navigator.push(Screen.SettingsPage(SettingsCategory.ACCOUNTS))
        }
        SocialStatus.NOT_SET_UP -> MessageBox(Icons.Rounded.Schedule, "Friends are coming soon", "Your account is ready. Friends and chat switch on here as soon as they're live.")
        SocialStatus.OFFLINE -> MessageBox(Icons.Rounded.Refresh, "Couldn't load friends", "Check the connection and try again.", actionLabel = "Try again") { graph.social.refreshAsync() }
        SocialStatus.LOADING -> LoadingBox(Modifier.fillMaxWidth().height(240.dp))
        SocialStatus.READY -> return false
    }
    return true
}

// --- Friends ---

@Composable
fun FriendsScreen(padding: PaddingValues) {
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    var remove by remember { mutableStateOf<SocialUser?>(null) }
    var block by remember { mutableStateOf<SocialUser?>(null) }
    DisposableEffect(Unit) { val stop = graph.social.watch(); onDispose { stop() } }
    BarLazyColumn(contentPadding = padding) {
        item { PageTop(t("Friends")) { IconButton(onClick = { graph.navigator.push(Screen.Chats) }) { Icon(Icons.AutoMirrored.Rounded.Chat, t("Chats")) } } }
        if (st.status != SocialStatus.READY) { item { StatusBox(st) }; return@BarLazyColumn }
        item { AddFriendCard(st) }
        val incoming = st.requests.filter { it.incoming }
        val outgoing = st.requests.filter { !it.incoming }
        if (incoming.isNotEmpty()) {
            item { SectionTitle(t("Friend requests"), incoming.size) }
            items(incoming, key = { "in" + it.user.id }) { r -> RequestRow(r.user, true) { block = r.user } }
        }
        item { SectionTitle(t("Friends"), 0) }
        if (st.friends.isEmpty()) item {
            Text(t("No friends yet. Share your code or find them by @name."), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        items(st.friends, key = { "f" + it.user.id }) { f -> FriendRow(f, st.unread[f.user.id] ?: 0, onRemove = { remove = f.user }, onBlock = { block = f.user }) }
        if (outgoing.isNotEmpty()) {
            item { SectionTitle(t("Waiting for an answer"), 0) }
            items(outgoing, key = { "out" + it.user.id }) { r -> RequestRow(r.user, false) { block = r.user } }
        }
        item {
            val paused = settings.pauseHistory
            Row(Modifier.padding(16.dp).fillMaxWidth().clip(pxRound(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Visibility, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("Share what I'm listening to"), style = MaterialTheme.typography.titleSmall)
                    Text(t(if (paused) "Off while listening history is paused" else "Friends see what you play and your Music DNA"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(settings.shareListening && !paused, { v -> graph.settings.update { it.copy(shareListening = v) } }, enabled = !paused)
            }
        }
        if (st.blocked.isNotEmpty()) {
            item { SectionTitle(t("Blocked"), 0) }
            items(st.blocked, key = { "b" + it.id }) { u -> BlockedRow(u) }
        }
    }
    remove?.let { u ->
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text(t("Remove %s from friends?", u.label)) },
            text = { Text(t("You'll stop seeing each other's music. Your chat stays.")) },
            confirmButton = { Button(onClick = { remove = null; scope.launch { graph.social.remove(u.id)?.let { graph.toast(it) } } }) { Text(t("Remove")) } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(t("Cancel")) } },
        )
    }
    block?.let { u ->
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { block = null },
            title = { Text(t("Block %s?", u.label)) },
            text = { Text(t("They won't be able to send you requests or messages, and you'll stop being friends. You can unblock them at the bottom of this page.")) },
            confirmButton = { Button(onClick = { block = null; scope.launch { graph.social.block(u)?.let { graph.toast(it) } } }) { Text(t("Block")) } },
            dismissButton = { TextButton(onClick = { block = null }) { Text(t("Cancel")) } },
        )
    }
}

@Composable
private fun BlockedRow(user: SocialUser) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        FriendAvatar(user, 40.dp)
        Spacer(Modifier.width(12.dp))
        Text(user.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TextButton(onClick = { scope.launch { graph.social.unblock(user)?.let { graph.toast(it) } } }) { Text(t("Unblock")) }
    }
}

@Composable
private fun SectionTitle(text: String, count: Int) {
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (count > 0) { Spacer(Modifier.width(8.dp)); CountBadge(count) }
    }
}

@Composable
private fun AddFriendCard(st: SocialState) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val found = remember { mutableStateListOf<SocialUser>() }
    fun search() {
        busy = true; error = null
        scope.launch {
            val (list, err) = graph.social.find(query)
            found.clear(); found.addAll(list); error = err; busy = false
        }
    }
    Card(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), shape = pxRound(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Your friend code"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(st.code ?: "········", style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                    st.me?.handle?.takeIf { it.isNotBlank() }?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                st.code?.let { code ->
                    FilledTonalButton(onClick = { clipboard.setText(AnnotatedString(code)); graph.toast(t("Code copied")) }) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Copy"))
                    }
                }
            }
            OutlinedTextField(
                query, { query = it.take(40) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(t("Friend code or @name")) },
                leadingIcon = { Icon(Icons.Rounded.PersonAdd, null) },
                trailingIcon = { IconButton(onClick = { search() }, enabled = !busy && query.trim().length >= 3) { Icon(Icons.Rounded.Search, t("Find")) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (query.trim().length >= 3) search() }),
            )
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            found.forEach { u ->
                val known = st.friends.any { it.user.id == u.id } || st.requests.any { it.user.id == u.id }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FriendAvatar(u, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(u.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (u.handle.isNotBlank()) Text("@${u.handle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (known) Text(t("Added"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Button(onClick = { scope.launch { graph.social.request(u.id)?.let { error = it } ?: run { found.remove(u); query = "" } } }) { Text(t("Add")) }
                }
            }
        }
    }
}

@Composable
private fun RequestRow(user: SocialUser, incoming: Boolean, onBlock: () -> Unit) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        FriendAvatar(user, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(user.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (incoming) t("Wants to be friends") else t("Request sent"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (incoming) {
            IconButton(onClick = { scope.launch { graph.social.respond(user.id, false)?.let { graph.toast(it) } } }) { Icon(Icons.Rounded.Close, t("Decline")) }
            Button(onClick = { scope.launch { graph.social.respond(user.id, true)?.let { graph.toast(it) } } }) {
                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(t("Accept"))
            }
        } else TextButton(onClick = { scope.launch { graph.social.remove(user.id)?.let { graph.toast(it) } } }) { Text(t("Cancel")) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, t("More")) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(t("Block")) }, leadingIcon = { Icon(Icons.Rounded.Block, null) }, onClick = { menu = false; onBlock() })
            }
        }
    }
}

@Composable
private fun FriendRow(f: Friend, unread: Int, onRemove: () -> Unit, onBlock: () -> Unit) {
    val graph = AppGraph.instance
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(pxRound(18.dp))
            .clickable { graph.navigator.push(Screen.Chat(f.user.id)) }.padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                FriendAvatar(f.user, 48.dp)
                if (f.now?.live() == true) Box(Modifier.align(Alignment.BottomEnd).size(16.dp).clip(pxCircle).background(MaterialTheme.colorScheme.surface).padding(2.dp)) {
                    Box(Modifier.fillMaxSize().clip(pxCircle).background(Color(0xFF34C759)))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.user.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (f.user.handle.isNotBlank()) Text("@${f.user.handle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Box {
                IconButton(onClick = { graph.navigator.push(Screen.Chat(f.user.id)) }) { Icon(Icons.AutoMirrored.Rounded.Chat, t("Chat")) }
                CountBadge(unread, Modifier.align(Alignment.TopEnd))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, t("More")) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(t("Taste match")) }, leadingIcon = { Icon(Icons.Rounded.Fingerprint, null) }, onClick = { menu = false; graph.navigator.push(Screen.MusicDna(f.user.id)) })
                    DropdownMenuItem(text = { Text(t("Remove friend")) }, leadingIcon = { Icon(Icons.Rounded.PersonRemove, null) }, onClick = { menu = false; onRemove() })
                    DropdownMenuItem(text = { Text(t("Block")) }, leadingIcon = { Icon(Icons.Rounded.Block, null) }, onClick = { menu = false; onBlock() })
                }
            }
        }
        f.now?.let { np ->
            Spacer(Modifier.height(6.dp))
            NowPlayingChip(np.track, if (np.live()) t("Listening now") else t("Last played %s", ago(np.at)), np.live())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingChip(track: Track, label: String, live: Boolean) {
    val cs = MaterialTheme.colorScheme
    val menu = LocalTrackMenu.current
    Row(
        Modifier.padding(start = 60.dp).fillMaxWidth().clip(pxRound(14.dp))
            .background(if (live) cs.primaryContainer else cs.surfaceContainerHigh)
            .onRightClick { if (track.playableForFriend) menu(track, TrackMenuContext()) }
            .combinedClickable(onClick = { SocialUi.play(track) }, onLongClick = { if (track.playableForFriend) menu(track, TrackMenuContext()) })
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track.artworkUrl, Modifier.size(40.dp), pxRound(8.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (live) { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(14.dp), tint = cs.primary); Spacer(Modifier.width(4.dp)) }
                Text(label, style = MaterialTheme.typography.labelSmall, color = if (live) cs.onPrimaryContainer else cs.onSurfaceVariant, maxLines = 1)
            }
            Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (live) cs.onPrimaryContainer else cs.onSurface)
            Text(track.artistNames, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = (if (live) cs.onPrimaryContainer else cs.onSurfaceVariant).copy(alpha = 0.8f))
        }
    }
}

// --- Chats ---

@Composable
fun ChatsScreen(padding: PaddingValues) {
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    DisposableEffect(Unit) { val stop = graph.social.watch(); onDispose { stop() } }
    BarLazyColumn(contentPadding = padding) {
        item { PageTop(t("Chats")) { IconButton(onClick = { graph.navigator.push(Screen.Friends) }) { Icon(Icons.Rounded.PersonAdd, t("Friends")) } } }
        if (st.status != SocialStatus.READY) { item { StatusBox(st) }; return@BarLazyColumn }
        if (st.friends.isEmpty()) { item { MessageBox(Icons.AutoMirrored.Rounded.Chat, "No chats yet", "Add a friend to talk and send songs.", actionLabel = "Find friends") { graph.navigator.push(Screen.Friends) } }; return@BarLazyColumn }
        val sorted = st.friends.sortedByDescending { st.last[it.user.id]?.id ?: 0 }
        items(sorted, key = { it.user.id }) { f ->
            val last = st.last[f.user.id]
            val unread = st.unread[f.user.id] ?: 0
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(pxRound(18.dp))
                    .clickable { graph.navigator.push(Screen.Chat(f.user.id)) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FriendAvatar(f.user, 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.user.label, style = MaterialTheme.typography.titleMedium, fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        last?.let { Text(ago(it.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(last?.let { preview(it, graph.cloud.state.value.session?.userId) } ?: t("Say hi"), style = MaterialTheme.typography.bodyMedium,
                            color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        CountBadge(unread)
                    }
                }
            }
        }
    }
}

private fun preview(m: ChatMessage, me: String?): String {
    val text = m.summary()
    return if (m.from == me) t("You: %s", text) else text
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(friendId: String, padding: PaddingValues) {
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    val me = graph.cloud.state.collectAsState().value.session?.userId
    val friend = st.user(friendId) ?: SocialUser(friendId)
    val timeline = remember(friendId) { ChatTimeline() }
    var messages by remember(friendId) { mutableStateOf(emptyList<ChatMessage>()) }
    var loaded by remember(friendId) { mutableStateOf(false) }
    var unseen by remember(friendId) { mutableStateOf(false) }
    var draft by remember(friendId) { mutableStateOf("") }
    val list = rememberLazyListState()

    DisposableEffect(friendId) {
        graph.social.openChat = friendId
        onDispose { if (graph.social.openChat == friendId) graph.social.openChat = null }
    }
    val ready = st.status == SocialStatus.READY
    LaunchedEffect(friendId, ready) {
        if (!ready) return@LaunchedEffect
        // new messages every few seconds while the chat is open and on screen
        while (true) {
            AppForeground.awaitVisible()
            graph.social.messages(friendId, timeline.nextAfter(me))?.let { fresh ->
                val added = timeline.addPolled(fresh)
                messages = timeline.messages
                if (added.isNotEmpty()) list.animateScrollToItem(0)
                if (added.any { it.from == friendId }) {
                    if (app.nocturne.ui.Perf.focused) graph.social.markRead(friendId, freshIncoming = true) else unseen = true
                }
            }
            if (!loaded) { loaded = true; if (app.nocturne.ui.Perf.focused) graph.social.markRead(friendId) else unseen = true }
            delay(timeline.pollDelayMs())
        }
    }
    // came in while another window was in front: read once this one is looked at
    val focused = app.nocturne.ui.Perf.focused
    LaunchedEffect(focused, unseen) { if (focused && unseen) { unseen = false; graph.scope.launch { graph.social.markRead(friendId, freshIncoming = true) } } }
    val outgoing = graph.social.outbox.items.collectAsState().value.filter { it.to == friendId }
    LaunchedEffect(friendId) {
        graph.social.outbox.delivered.collect { (to, m) ->
            if (to == friendId) { timeline.addSent(m); messages = timeline.messages }
        }
    }
    LaunchedEffect(outgoing.lastOrNull()?.id) { if (outgoing.isNotEmpty()) list.animateScrollToItem(0) }
    fun sendText() {
        val text = draft.trim()
        if (text.isEmpty()) return
        draft = ""
        graph.social.outbox.post(friendId, text)
    }

    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (graph.navigator.canGoBack) IconButton(onClick = { graph.navigator.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("Back")) }
            FriendAvatar(friend, 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(friend.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                st.friends.firstOrNull { it.user.id == friendId }?.now?.takeIf { it.live() }?.let {
                    Text("♪ ${it.track.title}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = { graph.navigator.push(Screen.MusicDna(friendId)) }) { Icon(Icons.Rounded.Fingerprint, t("Taste match")) }
        }
        if (st.status != SocialStatus.READY) { StatusBox(st); return@Column }
        BarLazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true, contentPadding = PaddingValues(12.dp)) {
            items(outgoing.asReversed(), key = { "out${it.id}" }) { OutgoingBubble(it, me.orEmpty()) }
            if (loaded && messages.isEmpty() && outgoing.isEmpty()) item {
                Text(t("Send a message or a song to start"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            }
            items(messages.asReversed(), key = { it.id }) { m -> Bubble(m, m.from == me) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val playing = graph.player.state.collectAsState().value.current
            if (playing != null) IconButton(onClick = {
                graph.social.outbox.post(friendId, track = playing)
            }) { Icon(Icons.Rounded.MusicNote, t("Send the song that's playing")) }
            OutlinedTextField(
                draft, { draft = it.take(2000) }, modifier = Modifier.weight(1f), maxLines = 4,
                placeholder = { Text(t("Message")) }, shape = pxRound(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendText() }),
            )
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = { sendText() }, enabled = draft.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, t("Send"), tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(m: ChatMessage, mine: Boolean, note: String? = null) {
    val cs = MaterialTheme.colorScheme
    val graph = AppGraph.instance
    val menu = LocalTrackMenu.current
    val bg = if (mine) cs.primary else cs.surfaceContainerHighest
    val fg = if (mine) cs.onPrimary else cs.onSurface
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(pxRound(18.dp)).background(bg).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            val link = remember(m.body, m.kind) { if (m.kind == "text") ChatLinks.find(m.body) else null }
            LaunchedEffect(link) { if (link != null) ChatLinks.resolve(link) }
            val linked = link?.let { ChatLinks.cached(it) }
            when (if (linked != null) "track" else m.kind) {
                "track" -> (linked ?: m.track)?.let { tr ->
                    val body = if (link != null) ChatLinks.without(m.body, link) else m.body
                    Row(
                        Modifier.clip(pxRound(12.dp)).onRightClick { if (tr.playableForFriend) menu(tr, TrackMenuContext()) }.combinedClickable(onClick = { SocialUi.play(tr) }, onLongClick = { if (tr.playableForFriend) menu(tr, TrackMenuContext()) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(tr.artworkUrl, Modifier.size(52.dp), pxRound(10.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.widthIn(max = 200.dp)) {
                            Text(tr.title, color = fg, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(tr.artistNames, color = fg.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t("Tap to play"), color = fg.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (body.isNotBlank()) Text(body, color = fg, modifier = Modifier.padding(top = 6.dp))
                }
                "blend" -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Diversity3, null, tint = fg)
                        Spacer(Modifier.width(8.dp))
                        Text(if (mine) t("You started a Blend") else t("Let's make a Blend together"), color = fg, fontWeight = FontWeight.SemiBold)
                    }
                    if (!mine) FilledTonalButton(onClick = { graph.blend.join(m.body); graph.toast(t("Joined the Blend")) }, modifier = Modifier.padding(top = 6.dp)) { Text(t("Join the Blend")) }
                }
                else -> Text(m.body, color = fg, style = MaterialTheme.typography.bodyLarge)
            }
            Text(note ?: (ago(m.at) + if (mine && m.read) " · " + t("Seen") else ""), color = fg.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Mine, not on the server yet. */
@Composable
private fun OutgoingBubble(o: Outgoing, me: String) {
    val box = AppGraph.instance.social.outbox
    Column(horizontalAlignment = Alignment.End) {
        Bubble(ChatMessage(-o.id, me, o.to, if (o.track != null) "track" else "text", o.text, o.track, 0, false), mine = true, note = t(if (o.failed) "Not sent" else "Sending…"))
        if (o.failed) Row {
            TextButton(onClick = { box.discard(o.id) }) { Text(t("Delete")) }
            TextButton(onClick = { box.retry(o.id) }) { Text(t("Retry")) }
        }
    }
}

// --- Send to a friend ---

@Composable
fun SendToFriendHost() {
    val track = SocialUi.sendTrack ?: return
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    LaunchedEffect(track) { graph.social.refreshAsync() }
    val close = { SocialUi.sendTrack = null }
    AlertDialog(
        onDismissRequest = close,
        icon = { Icon(Icons.AutoMirrored.Rounded.Send, null) },
        title = { Text(t("Send to a friend")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).scrollWithBar(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${track.title} · ${track.artistNames}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                when {
                    st.status == SocialStatus.SIGNED_OUT -> Text(t("Sign in to your Nocturne account to send songs to friends."))
                    st.status == SocialStatus.NOT_SET_UP -> Text(t("Friends are coming soon"))
                    st.status != SocialStatus.READY -> LoadingBox(Modifier.fillMaxWidth().height(80.dp))
                    st.friends.isEmpty() -> Text(t("No friends yet. Add them in Profile → Friends."))
                    else -> st.friends.forEach { f ->
                        Row(
                            Modifier.fillMaxWidth().clip(pxRound(14.dp)).clickable { graph.social.sendAsync(f.user.id, track); close() }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FriendAvatar(f.user, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(f.user.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.AutoMirrored.Rounded.Send, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (st.status == SocialStatus.SIGNED_OUT) TextButton(onClick = { close(); graph.navigator.push(Screen.SettingsPage(SettingsCategory.ACCOUNTS)) }) { Text(t("Sign in")) }
        },
        dismissButton = { TextButton(onClick = close) { Text(t("Cancel")) } },
    )
}

// --- Profile entry ---

/** Two big buttons under the profile header: Friends and Chats, with their badges. */
@Composable
fun SocialEntry() {
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val friendsSub = when {
                st.pendingIn > 0 -> t("New requests: %s", st.pendingIn)
                st.status == SocialStatus.READY -> if (st.friends.size == 1) t("1 friend") else t("%s friends", st.friends.size)
                else -> t("Add friends")
            }
            val chatSub = when {
                st.unreadTotal > 0 -> t("Unread: %s", st.unreadTotal)
                else -> t("Messages and songs")
            }
            BigButton(Icons.Rounded.Group, t("Friends"), friendsSub, st.pendingIn, cs.primaryContainer, cs.onPrimaryContainer, Modifier.weight(1f)) { graph.navigator.push(Screen.Friends) }
            BigButton(Icons.AutoMirrored.Rounded.Chat, t("Chats"), chatSub, st.unreadTotal, cs.secondaryContainer, cs.onSecondaryContainer, Modifier.weight(1f)) { graph.navigator.push(Screen.Chats) }
        }
        val live = st.friends.filter { it.now?.live() == true }
        Row(
            Modifier.fillMaxWidth().clip(pxRound(18.dp)).background(cs.surfaceContainerHigh).clickable { graph.navigator.push(Screen.MusicDna(null)) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(pxCircle).background(Brush.linearGradient(listOf(cs.tertiary, cs.primary))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Fingerprint, null, tint = cs.onPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t("Music DNA"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(if (live.isNotEmpty()) t("Listening now: %s", live.joinToString(", ") { it.user.label }) else t("Your taste in one card. Compare with friends."),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BigButton(icon: ImageVector, title: String, sub: String, badge: Int, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier.height(100.dp), shape = pxRound(22.dp), colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg)) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxHeight().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Icon(icon, null, Modifier.size(28.dp), tint = fg)
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            CountBadge(badge, Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    }
}

// --- Music DNA ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MusicDnaScreen(friendId: String?, padding: PaddingValues) {
    val graph = AppGraph.instance
    val st by graph.social.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val mine = remember(library.plays.size, library.liked.size) { graph.social.myDna() }
    val friend = friendId?.let { id -> st.friends.firstOrNull { it.user.id == id } }
    BarLazyColumn(contentPadding = padding) {
        item { PageTop(if (friend != null) t("You and %s", friend.user.label) else t("Music DNA")) }
        if (friendId == null) {
            item { DnaCard(t("Your Music DNA"), mine) }
            if (mine.artists.isEmpty()) item { MessageBox(Icons.Rounded.Fingerprint, "Not enough listening yet", "Play some music and your DNA fills in.") }
            item {
                val sharing = app.nocturne.data.DnaRule.sharing(graph.settings.state.collectAsState().value)
                Text(t(when {
                    st.status != SocialStatus.READY -> "Made on your device from what you play and like."
                    sharing -> "Friends see this card. It's made on your device from what you play and like."
                    else -> "Sharing is off, so friends don't see this card."
                }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            if (st.status == SocialStatus.READY && st.friends.isNotEmpty()) {
                item { SectionTitle(t("Compare with a friend"), 0) }
                items(st.friends, key = { it.user.id }) { f ->
                    val m = f.dna?.let { Dna.compare(mine, it) }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(pxRound(16.dp))
                            .clickable { graph.navigator.push(Screen.MusicDna(f.user.id)) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FriendAvatar(f.user, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(f.user.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(m?.let { "${it.percent}%" } ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            return@BarLazyColumn
        }
        if (st.status != SocialStatus.READY) { item { StatusBox(st) }; return@BarLazyColumn }
        val theirs = friend?.dna
        if (friend == null || theirs == null) {
            item { MessageBox(Icons.Rounded.Fingerprint, "No Music DNA yet", "It shows up once your friend has listened a bit with the app open.") }
            return@BarLazyColumn
        }
        val match = Dna.compare(mine, theirs)
        item { MatchHeader(friend.user, match.percent) }
        if (match.sharedArtists.isNotEmpty() || match.sharedGenres.isNotEmpty()) item {
            DnaBlock(t("You both like")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (match.sharedGenres + match.sharedArtists).forEach { Chip(it) }
                }
            }
        }
        if (match.forMe.isNotEmpty()) item {
            DnaBlock(t("For you, from %s", friend.user.label)) { match.forMe.take(6).forEach { SongLine(it, null) } }
        }
        if (match.forThem.isNotEmpty()) item {
            DnaBlock(t("For %s, from you", friend.user.label)) { match.forThem.take(6).forEach { SongLine(it) { graph.social.sendAsync(friend.user.id, it) } } }
        }
        item {
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FilledTonalButton(onClick = {
                    scope.launch { if (graph.social.sendBlend(friend.user.id)) { graph.toast(t("Blend sent")); graph.navigator.push(Screen.Chat(friend.user.id)) } }
                }) { Icon(Icons.Rounded.Diversity3, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Start a Blend together")) }
            }
        }
        item { DnaCard(t("%s's Music DNA", friend.user.label), theirs) }
    }
}

@Composable
private fun MatchHeader(user: SocialUser, percent: Int) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(16.dp).fillMaxWidth().clip(pxRound(24.dp)).background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer))).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            app.nocturne.ui.components.ProfileAvatar(56.dp)
            Text("+", style = MaterialTheme.typography.headlineSmall, color = cs.onPrimaryContainer, modifier = Modifier.padding(horizontal = 10.dp))
            FriendAvatar(user, 56.dp)
        }
        Spacer(Modifier.height(10.dp))
        Text("$percent%", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black, color = cs.onPrimaryContainer)
        Text(t(when {
            percent >= 80 -> "Taste twins"
            percent >= 60 -> "Very close taste"
            percent >= 40 -> "Plenty in common"
            percent >= 20 -> "A few things in common"
            else -> "Different worlds, lots to discover"
        }), style = MaterialTheme.typography.titleSmall, color = cs.onPrimaryContainer)
    }
}

@Composable
private fun DnaBlock(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(pxRound(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Chip(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1,
        modifier = Modifier.clip(pxRound(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 10.dp, vertical = 6.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongLine(track: Track, onSend: (() -> Unit)?) {
    val menu = LocalTrackMenu.current
    Row(
        Modifier.fillMaxWidth().clip(pxRound(12.dp))
            .onRightClick { if (track.playableForFriend) menu(track, TrackMenuContext()) }
            .combinedClickable(onClick = { SocialUi.play(track) }, onLongClick = { if (track.playableForFriend) menu(track, TrackMenuContext()) }).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track.artworkUrl, Modifier.size(44.dp), pxRound(8.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artistNames, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onSend != null) IconButton(onClick = onSend) { Icon(Icons.AutoMirrored.Rounded.Send, t("Send"), tint = MaterialTheme.colorScheme.primary) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DnaCard(title: String, dna: MusicDna) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(pxRound(24.dp))
            .background(Brush.linearGradient(listOf(cs.surfaceContainerHigh, cs.primaryContainer.copy(alpha = 0.55f)))).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Fingerprint, null, tint = cs.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (dna.genres.isNotEmpty()) {
            Label(t("Top genres"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { dna.genres.forEach { Chip(it) } }
        }
        if (dna.artists.isNotEmpty()) {
            Label(t("Top artists"))
            dna.artists.take(5).forEachIndexed { i, a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = cs.primary, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                    Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
        dna.energy?.let { Meter(t("Energy"), t("Calm"), t("Intense"), it) }
        Meter(t("Taste"), t("Mainstream"), t("Niche"), dna.niche)
        if (dna.plays > 0) Meter(t("When"), t("Daytime"), t("Night owl"), (dna.night * 2.5f).coerceIn(0f, 1f))
        if (dna.decades.isNotEmpty()) {
            Label(t("Decades"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                dna.decades.entries.sortedByDescending { it.value }.take(4).forEach { (d, s) -> Chip("$d · ${(s * 100).toInt()}%") }
            }
        }
        if (dna.plays > 0) Text(t("%s plays · %s artists", dna.plays, dna.artists.size.let { if (it >= 25) "25+" else "$it" }),
            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Meter(title: String, left: String, right: String, value: Float) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(title)
        Box(Modifier.fillMaxWidth().height(10.dp).clip(pxRound(5.dp)).background(cs.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(value.coerceIn(0.04f, 1f)).fillMaxHeight().clip(pxRound(5.dp)).background(Brush.horizontalGradient(listOf(cs.tertiary, cs.primary))))
        }
        Row {
            Text(left, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(right, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
    }
}
