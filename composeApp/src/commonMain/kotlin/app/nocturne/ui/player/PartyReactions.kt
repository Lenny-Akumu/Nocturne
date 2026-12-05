package app.nocturne.ui.player

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.components.scrollWithBar
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Check
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.party.ChatMsg
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.ModalBottomSheet
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.TextButton
import kotlin.math.sin
import kotlin.random.Random

private val Emojis = listOf("🔥", "😍", "👏", "😂", "😭", "🕺", "🤯", "💯")

/** Listen together: a reaction rail, flying emoji from everyone in the session, and the chat. */
@Composable
fun BoxScope.PartyReactions() {
    val party = AppGraph.instance.party
    val code by party.code.collectAsState()
    val joined by party.joined.collectAsState()
    if (code == null && joined == null) return
    val chat by party.chat.collectAsState()
    var chatOpen by remember { mutableStateOf(false) }
    val flying = remember { mutableStateListOf<ChatMsg>() }
    var seen by remember { mutableStateOf(chat.lastOrNull()?.id) }
    LaunchedEffect(chat) {
        val start = chat.indexOfFirst { it.id == seen }
        chat.drop(start + 1).filter { it.reaction }.forEach { flying += it }
        seen = chat.lastOrNull()?.id
    }
    flying.forEach { m -> key(m.id) { FlyingEmoji(m) { flying.remove(m) } } }
    Column(
        Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).clip(pxRound(24.dp))
            .background(Color.Black.copy(alpha = 0.25f)).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Emojis.take(5).forEach { e ->
            Text(e, fontSize = 22.sp, modifier = Modifier.clip(pxCircle).clickable { party.say(e, reaction = true) }.padding(7.dp))
        }
        val members by party.members.collectAsState()
        if (members.size > 1) Text("👥 ${members.size}", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.padding(top = 2.dp, bottom = 2.dp))
        val unread = chat.count { !it.reaction }
        Box(Modifier.clip(pxCircle).clickable { chatOpen = true }.padding(8.dp)) {
            Icon(Icons.Rounded.ChatBubbleOutline, t("Chat"), Modifier.size(22.dp), tint = Color.White)
            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(pxCircle).background(MaterialTheme.colorScheme.primary))
        }
    }
    if (chatOpen) PartyChatSheet { chatOpen = false }
}

/** Invite link to this session (code-based sessions; plain LAN addresses have none). */
@Composable
fun PartyInviteLink(modifier: Modifier = Modifier) {
    val party = AppGraph.instance.party
    val code by party.code.collectAsState()
    val joined by party.joined.collectAsState()
    val room = code ?: joined?.takeIf { ':' !in it } ?: return
    val link = app.nocturne.party.PartyLinks.joinUrl(room)
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1800); copied = false } }
    Row(
        modifier.clip(pxRound(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(link)); copied = true }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.Link, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(t(if (copied) "Invite link copied" else "Copy invite link"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(link, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

/** Everyone in the session: the host first (crown), you marked. */
@Composable
fun PartyMembers(modifier: Modifier = Modifier) {
    val members by AppGraph.instance.party.members.collectAsState()
    if (members.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        members.forEach { m ->
            Row(
                Modifier.clip(pxCircle).background(if (m.me) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(20.dp).clip(pxCircle).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Text(m.name.take(1).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                }
                Text(
                    (if (m.host) "👑 " else "") + m.name + if (m.me) " · " + t("you") else "",
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.FlyingEmoji(m: ChatMsg, done: () -> Unit) {
    val p = remember { Animatable(0f) }
    val lane = remember { Random.nextFloat() }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(2600, easing = FastOutSlowInEasing))
        done()
    }
    Column(
        Modifier.align(Alignment.BottomEnd).padding(end = (24 + lane * 90).dp, bottom = 90.dp)
            .graphicsLayer {
                val v = p.value
                translationY = -v * size.height * 9f
                translationX = sin(v * 9f + lane * 6f) * 18.dp.toPx()
                alpha = if (v < 0.75f) 1f else (1f - v) / 0.25f
                val s = if (v < 0.12f) v / 0.12f * 1.25f else 1.25f - 0.25f * ((v - 0.12f) / 0.88f)
                scaleX = s; scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(m.text, fontSize = 34.sp)
        Text(m.from, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
    }
}

@Composable
fun PartyChatSheet(onDismiss: () -> Unit) {
    val party = AppGraph.instance.party
    val chat by party.chat.collectAsState()
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(chat.size) { if (chat.isNotEmpty()) list.animateScrollToItem(chat.lastIndex) }
    // opened all the way: half-open on a PC hides the message field below the window edge
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Text(t("Chat"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            PartyMembers(Modifier.padding(bottom = 10.dp))
            PartyInviteLink(Modifier.fillMaxWidth().padding(bottom = 10.dp))
            Suggestions()
            BarLazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(chat, key = { it.id }) { m ->
                    Column(Modifier.clip(pxRound(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(m.from, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(m.text, style = if (m.reaction) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Emojis.forEach { e -> Text(e, fontSize = 22.sp, modifier = Modifier.clip(pxCircle).clickable { party.say(e, reaction = true) }.padding(6.dp)) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, placeholder = { Text(t("Message")) }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = { party.say(text); text = "" }, enabled = text.isNotBlank()) { Text(t("Send")) }
            }
        }
    }
}

/** Songs people want next: vote with the thumb, the host queues them (or the majority does). */
@Composable
private fun Suggestions() {
    val party = AppGraph.instance.party
    val list by party.suggestions.collectAsState()
    val hosting by party.hosting.collectAsState()
    val open = list.filter { !it.added }.sortedByDescending { it.voters.size }
    if (open.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    Text(t("Suggested songs"), style = MaterialTheme.typography.titleSmall, color = cs.primary, modifier = Modifier.padding(bottom = 4.dp))
    Column(Modifier.heightIn(max = 200.dp).scrollWithBar(rememberScrollState()).padding(bottom = 8.dp)) {
        open.forEach { s ->
            val mine = party.myVoteName in s.voters
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                app.nocturne.ui.components.Artwork(s.track.artworkUrl, Modifier.size(40.dp), pxRound(8.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.track.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(s.track.artistNames + " · " + s.from, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Text(
                    "👍 ${s.voters.size}", style = MaterialTheme.typography.labelLarge,
                    color = if (mine) cs.onPrimary else cs.onSurface,
                    modifier = Modifier.clip(pxCircle).background(if (mine) cs.primary else cs.surfaceContainerHigh).clickable { party.vote(s.id, !mine) }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
                if (hosting.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = { party.acceptSuggestion(s.id) }) { Text(t("Play next")) }
                }
            }
        }
    }
}
