package app.nocturne.ui.components

import app.nocturne.ui.kit.windowHeightCap
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.HowToVote
import androidx.compose.material.icons.rounded.SaveAlt
import app.nocturne.data.isPodcast
import app.nocturne.data.on
import app.nocturne.ui.player.hasOwnPlayer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import app.nocturne.i18n.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import app.nocturne.ui.kit.CircularProgressIndicator
import app.nocturne.ui.kit.FilterChip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import app.nocturne.ui.kit.AlertDialog
import androidx.compose.material3.HorizontalDivider
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import app.nocturne.ui.kit.ModalBottomSheet
import app.nocturne.ui.kit.OutlinedTextField
import androidx.compose.material3.Text
import app.nocturne.ui.kit.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.ui.Screen
import app.nocturne.data.DesignStyle
import app.nocturne.ui.kit.LocalDesignStyle
import app.nocturne.ui.style.glass.GlassMenuGap
import app.nocturne.ui.style.glass.GlassMenuOverlay
import app.nocturne.ui.style.glass.GlassMenuRow
import app.nocturne.ui.style.glass.GlassTouch
import app.nocturne.ui.style.glass.glassTouchTracker

data class TrackMenuContext(
    val playlistId: String? = null,
    val queueIndex: Int? = null,
    val remotePlaylist: CollectionRef? = null,
    val inLiked: Boolean = false,
    val extras: List<MenuExtra> = emptyList(),
)

/** Caller-specific menu entry (e.g. the full player's sleep timer); [label] is shown as given. */
class MenuExtra(val icon: ImageVector, val label: String, val onClick: () -> Unit)

val LocalTrackMenu = staticCompositionLocalOf<(Track, TrackMenuContext) -> Unit> { { _, _ -> } }

/** Tap runs [onClick]; right-click or long-press opens the track menu for [track] (inert while null). */
@Composable
fun Modifier.trackMenuClick(track: Track?, ctx: TrackMenuContext = TrackMenuContext(), onClick: () -> Unit): Modifier {
    if (track == null) return this
    val menu = LocalTrackMenu.current
    return onRightClick { menu(track, ctx) }
        .combinedClickable(onClick = onClick, onLongClick = { menu(track, ctx) })
}

/**
 * Asks the main window's menu host to open the menu for a track. For the desktop pill
 * and lyrics widget, which live in their own windows outside the host.
 */
object TrackMenuRequest {
    var pending by mutableStateOf<Track?>(null)
}

// True while the track menu sheet is up (the full player hides its video under sheets).
var trackMenuOpen by mutableStateOf(false)
    private set

fun Track.shareUrl(): String = url ?: when (source) {
    Source.YOUTUBE_MUSIC -> "https://music.youtube.com/watch?v=$id"
    Source.SPOTIFY -> "https://open.spotify.com/track/$id"
    Source.SOUNDCLOUD -> id
    Source.APPLE_MUSIC -> "https://music.apple.com/song/$id"
    Source.DEEZER -> "https://www.deezer.com/track/$id"
    Source.LOCAL -> id
}

@Suppress("DEPRECATION")
@Composable
fun TrackMenuHost(content: @Composable () -> Unit) {
    var target by remember { mutableStateOf<Pair<Track, TrackMenuContext>?>(null) }
    var playlistPicker by remember { mutableStateOf<List<Track>?>(null) }
    var info by remember { mutableStateOf<Track?>(null) }
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val clipboard = LocalClipboardManager.current

    // Liquid Glass: iOS context menu growing out of the touch point instead of a bottom sheet.
    val glass = LocalDesignStyle.current == DesignStyle.GLASS
    val menuStyle = LocalDesignStyle.current
    val own = menuStyle.hasOwnPlayer()
    var closing by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalTrackMenu provides { t, c -> target = t to c; closing = false }) {
        Box(Modifier.glassTouchTracker()) { content() }
    }
    LaunchedEffect(target != null) { trackMenuOpen = target != null }
    TrackMenuRequest.pending?.let { asked ->
        LaunchedEffect(asked) {
            TrackMenuRequest.pending = null
            GlassTouch.last = null // no touch point in this window: centre the Glass menu
            target = asked to TrackMenuContext(); closing = false
        }
    }

    target?.let { (track, ctx) ->
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val close: () -> Unit = { if (glass) { closing = true } else { target = null } }
        val anchor = remember(track, ctx) { GlassTouch.last }
        val quickMenu = app.nocturne.data.Feature.QUICK_MENU.on()
        val body: @Composable () -> Unit = {
            Column(if (glass || own) Modifier else Modifier.windowHeightCap(0.9f).scrollWithBar(androidx.compose.foundation.rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
                val liked = library.liked.any { it.key == track.key }
                val like = MenuAction(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Remove from liked" else "Like") {
                    graph.toggleLike(track); close()
                }
                val notInterested = MenuAction(Icons.Rounded.ThumbDownOffAlt, "Not interested") { graph.notInterested(track); close() }
                // Actions call into AppGraph-scoped objects only: the sheet's own scope dies with it.
                val playNext = MenuAction(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play next") {
                    close()
                    val wasEmpty = graph.player.state.value.current == null
                    if (graph.player.playNext(listOf(track))) { if (!wasEmpty) graph.toast(t("Will play next")) }
                    else graph.toast(t("Already playing"))
                }
                val addToQueue = MenuAction(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue") {
                    close()
                    val wasEmpty = graph.player.state.value.current == null
                    if (graph.player.addToQueue(listOf(track))) { if (!wasEmpty) graph.toast(t("Added to queue")) }
                    else graph.toast(t("Already playing"))
                }
                val startRadio: () -> Unit = { close(); graph.player.startRadio(track) }
                // a podcast episode has nothing to build a radio from
                val radioOk = !track.isPodcast
                val suggest = if (graph.party.chatAvailable) MenuAction(Icons.Rounded.HowToVote, "Suggest to the session") { close(); graph.party.suggest(track); graph.toast(t("Suggested to the session")) } else null
                val addToPlaylist = MenuAction(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist") { playlistPicker = listOf(track); close() }
                val extras = ctx.extras.map { e -> MenuAction(e.icon, e.label) { close(); e.onClick() } }
                val artists = track.artists.filter { it.id != null }.take(4)
                val goArtist: (app.nocturne.model.ArtistRef) -> Unit = { artist ->
                    close()
                    graph.navigator.push(Screen.Collection(CollectionRef(artist.id!!, track.source, CollectionType.ARTIST, artist.name)))
                }
                val album = if (track.albumId != null && track.album != null) MenuAction(Icons.Rounded.Album, "Go to album") {
                    close()
                    graph.navigator.push(Screen.Collection(CollectionRef(track.albumId, track.source, CollectionType.ALBUM, track.album, track.artistNames, track.artworkUrl)))
                } else null
                val download = if (track.source != app.nocturne.model.Source.LOCAL) {
                    val downloads by graph.downloads.items.collectAsState()
                    if (downloads.containsKey(track.key)) MenuAction(Icons.Rounded.DeleteOutline, "Remove download", destructive = true) { close(); graph.downloads.remove(track) }
                    else MenuAction(Icons.Rounded.Download, "Download") { close(); graph.downloads.enqueue(listOf(track)); graph.toast(t("Downloading “%s”", track.title)) }
                } else null
                val export = if (track.source != app.nocturne.model.Source.LOCAL || track.isPodcast) {
                    MenuAction(Icons.Rounded.SaveAlt, app.nocturne.data.exportLabel) { close(); graph.downloads.export(track) { msg -> graph.toast(msg) } }
                } else null
                val songInfo = MenuAction(Icons.Rounded.Info, "Song info") { info = track; close() }
                val nocturneLink = app.nocturne.data.NocturneLinks.of(track)?.let { link ->
                    MenuAction(Icons.Rounded.Link, "Copy Nocturne link") { clipboard.setText(AnnotatedString(link)); close(); graph.toast(t("Link copied")) }
                }
                val copyLink = MenuAction(Icons.Rounded.ContentCopy, "Copy link") { clipboard.setText(AnnotatedString(track.shareUrl())); close(); graph.toast(t("Link copied")) }
                val sendFriend = if (graph.cloud.signedIn) MenuAction(Icons.AutoMirrored.Rounded.Send, "Send to a friend") { close(); app.nocturne.ui.screens.SocialUi.sendTrack = track } else null
                val removals = listOfNotNull(
                    if (ctx.playlistId != null || ctx.remotePlaylist != null) MenuAction(Icons.Rounded.Delete, "Remove from playlist", destructive = true) { close(); removeInContext(track, ctx) } else null,
                    if (ctx.queueIndex != null) MenuAction(Icons.Rounded.Delete, "Remove from queue", destructive = true) { close(); removeInContext(track, ctx) } else null,
                )
                if (quickMenu) {
                    QuickTrackMenu(
                        track, liked, like.onClick,
                        quick = listOfNotNull(playNext, addToQueue, addToPlaylist, if (radioOk) MenuAction(Icons.Rounded.Radio, "Radio", onClick = startRadio) else null),
                        rows = extras + listOfNotNull(suggest) + artists.map { a -> MenuAction(Icons.Rounded.Person, t("Go to %s", a.name), raw = true) { goArtist(a) } } +
                            listOfNotNull(album, download, export, songInfo, nocturneLink, copyLink, sendFriend) + removals,
                        notInterested = notInterested,
                    )
                } else {
                    if (own) app.nocturne.ui.player.StyledMenuHeader(menuStyle, track)
                    else Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(track.artworkUrl, Modifier.size(56.dp), pxRound(10.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SourceBadge(track.source, size = 14.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(track.artistNames, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    if (glass) GlassMenuGap() else if (!own) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    val list = listOfNotNull(like, notInterested, playNext, addToQueue, if (radioOk) MenuAction(Icons.Rounded.Radio, "Start radio", onClick = startRadio) else null) +
                        listOfNotNull(suggest, addToPlaylist) + extras +
                        artists.map { a -> MenuAction(Icons.Rounded.Person, t("Go to %s", a.name)) { goArtist(a) } } +
                        listOfNotNull(album, download, export, songInfo, nocturneLink, copyLink, sendFriend) + removals
                    list.forEach { a -> MenuItem(a.icon, a.label, a.destructive, a.onClick) }
                }
            }
        }
        if (glass) GlassMenuOverlay(visible = !closing, anchor = anchor, onDismiss = close, onGone = { target = null; closing = false }, width = if (quickMenu) 320.dp else 260.dp) { body() }
        else if (own) app.nocturne.ui.player.StyledMenuFrame(menuStyle, close) { body() }
        else ModalBottomSheet(onDismissRequest = close, sheetState = sheet) { body() }
    }

    playlistPicker?.let { tracks ->
        AddToPlaylistDialog(tracks, onDismiss = { playlistPicker = null })
    }
    info?.let { TrackInfoDialog(it) { info = null } }
    app.nocturne.ui.screens.SendToFriendHost()
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    if (LocalDesignStyle.current == DesignStyle.GLASS) return GlassMenuRow(icon, t(label), destructive, onClick = onClick)
    LocalDesignStyle.current.takeIf { it.hasOwnPlayer() }?.let { return app.nocturne.ui.player.StyledMenuRow(it, icon, t(label), destructive, onClick) }
    ListItem(
        headlineContent = { Text(t(label)) },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp),
    )
}

@Composable
private fun GroupHeader(source: Source?, label: String) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (source != null) { SourceBadge(source, size = 16.dp); Spacer(Modifier.width(8.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun AddToPlaylistDialog(tracks: List<Track>, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val remote by graph.remotePlaylists.state.collectAsState()
    val services = remember { graph.remotePlaylists.services() }
    LaunchedEffect(Unit) { graph.remotePlaylists.refresh() }
    var creating by remember { mutableStateOf(library.playlists.isEmpty() && services.isEmpty()) }
    var target by remember { mutableStateOf(Source.LOCAL) }
    var name by remember { mutableStateOf("") }
    var dupes by remember { mutableStateOf<app.nocturne.data.LocalPlaylist?>(null) }
    dupes?.let { p ->
        val n = tracks.count { tr -> p.tracks.any { it.key == tr.key } }
        AlertDialog(
            onDismissRequest = { dupes = null },
            title = { Text(t("Already in %s", p.name)) },
            text = { Text(if (tracks.size == 1) t("This song is already in the playlist. Add it again?") else t("%s of these songs are already in the playlist. Add them again?", n)) },
            confirmButton = { TextButton(onClick = { graph.library.addToPlaylist(p.id, tracks, again = true); graph.toast(t("Added to %s", p.name)); onDismiss() }) { Text(t("Yes")) } },
            dismissButton = {
                TextButton(onClick = {
                    if (n < tracks.size) { graph.library.addToPlaylist(p.id, tracks); graph.toast(t("Added to %s", p.name)) }
                    onDismiss()
                }) { Text(t("No")) }
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        // the cap has to come first: after fillMaxWidth the width is already fixed
        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(0.94f),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(t(if (creating) "New playlist" else "Add to playlist")) },
        text = {
            if (creating) {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text(t("Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (services.isNotEmpty()) {
                        Text(t("Save to"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf(Source.LOCAL) + services).forEach { s ->
                                FilterChip(
                                    selected = target == s,
                                    onClick = { target = s },
                                    label = { Text(if (s == Source.LOCAL) "Nocturne" else s.label) },
                                    leadingIcon = if (s == Source.LOCAL) null else ({ SourceBadge(s, size = 16.dp) }),
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn {
                    item {
                        ListItem(
                            headlineContent = { Text(t("New playlist")) },
                            leadingContent = { Icon(Icons.Rounded.Add, null) },
                            modifier = Modifier.clickable { creating = true },
                        )
                    }
                    if (services.isNotEmpty()) item(key = "h:local") { GroupHeader(null, "Nocturne") }
                    items(library.playlists, key = { "local:" + it.id }) { p ->
                        ListItem(
                            headlineContent = { Text(p.name) },
                            supportingContent = { Text(t("%s songs", p.tracks.size)) },
                            leadingContent = { Artwork(p.ref.artworkUrl, Modifier.size(44.dp)) },
                            modifier = Modifier.clickable {
                                if (tracks.any { tr -> p.tracks.any { it.key == tr.key } }) dupes = p
                                else { graph.library.addToPlaylist(p.id, tracks); graph.toast(t("Added to %s", p.name)); onDismiss() }
                            },
                        )
                    }
                    services.forEach { s ->
                        item(key = "h:${s.name}") { GroupHeader(s, s.label) }
                        val lists = remote.lists[s]
                        when {
                            lists == null && s in remote.loading -> item(key = "l:${s.name}") {
                                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                            lists.isNullOrEmpty() -> item(key = "e:${s.name}") {
                                Text(
                                    remote.errors[s] ?: t("No editable playlists"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (remote.errors[s] != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            else -> items(lists.orEmpty().distinctBy { it.key }, key = { it.key }) { ref ->
                                ListItem(
                                    headlineContent = { Text(ref.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(ref.subtitle ?: ref.source.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingContent = { Artwork(ref.artworkUrl, Modifier.size(44.dp)) },
                                    modifier = Modifier.clickable { graph.remotePlaylists.add(ref, tracks); onDismiss() },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) TextButton(onClick = {
                if (target == Source.LOCAL) graph.library.createPlaylist(name, tracks) else graph.remotePlaylists.create(target, name, tracks)
                onDismiss()
            }) { Text(t("Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}
