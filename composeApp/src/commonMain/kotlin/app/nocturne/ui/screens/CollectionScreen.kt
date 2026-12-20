package app.nocturne.ui.screens

import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.DownloadDone
import app.nocturne.data.isCancellation
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import app.nocturne.model.Track
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.components.scrollWithBar
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Search
import app.nocturne.ui.components.rowMotion
import androidx.compose.material.icons.rounded.Download
import app.nocturne.i18n.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import app.nocturne.ui.kit.FilledTonalIconButton
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.nocturne.ui.kit.OutlinedTextField
import androidx.compose.material3.Text
import app.nocturne.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionType
import app.nocturne.model.CollectionRef
import app.nocturne.ui.components.AddToPlaylistDialog
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.LoadingBox
import app.nocturne.ui.components.MessageBox
import app.nocturne.ui.components.SectionView
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.components.TrackMenuContext
import app.nocturne.ui.components.TrackRow
import app.nocturne.ui.components.displayTitle
import app.nocturne.ui.components.fallbackIcon
import app.nocturne.ui.components.shape

private val pageCache = app.nocturne.data.Lru<String, CollectionPage>(20)
// lists whose last fetch failed: their cached copy is shown as offline
private val staleLists = mutableSetOf<String>()

@Composable
fun CollectionScreen(ref: CollectionRef, contentPadding: PaddingValues) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    var page by remember(ref.key) { mutableStateOf(pageCache[ref.key]) }
    var error by remember(ref.key) { mutableStateOf<String?>(null) }
    val netOffline by app.nocturne.data.NetState.offline.collectAsState()
    // a cached copy while there's no network (or its last fetch failed) is a saved copy, not the live list
    var offline by remember(ref.key) { mutableStateOf(page != null && (netOffline || ref.key in staleLists)) }
    var attempt by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addAll by remember { mutableStateOf(false) }
    var transfer by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var covering by remember { mutableStateOf(false) }
    var showAll by remember(ref.key) { mutableStateOf(false) }
    val foldScope = rememberCoroutineScope()

    val local = ref.type == CollectionType.LOCAL
    val localPage = if (!local) null
    else if (ref.id == LikedRef.id) CollectionPage(LikedRef.copy(subtitle = t("%s songs", library.liked.size), artworkUrl = library.liked.firstOrNull()?.artworkUrl), library.liked)
    else library.playlists.firstOrNull { it.id == ref.id }?.let { CollectionPage(it.ref, it.tracks) }
    val remoteRev = graph.remotePlaylists.revisions.collectAsState().value[ref.key] ?: 0
    val remoteLists by graph.remotePlaylists.state.collectAsState()
    val editable = !local && ref.type == CollectionType.PLAYLIST && remoteLists.lists[ref.source]?.any { it.id.removePrefix("VL") == ref.id.removePrefix("VL") } == true
    if (!local && ref.type == CollectionType.PLAYLIST) LaunchedEffect(ref.key) { graph.remotePlaylists.refresh() }
    var loadedRev by remember(ref.key) { mutableIntStateOf(0) }
    if (!local) {
        // the connection dropped while the list is open
        LaunchedEffect(ref.key, netOffline) { if (netOffline && page != null) offline = true }
        LaunchedEffect(ref.key, attempt, remoteRev) {
            // an offline copy always tries again (Retry, or coming back to it)
            if (page != null && loadedRev == remoteRev && !offline) return@LaunchedEffect
            loadedRev = remoteRev
            error = null
            runCatching { graph.provider(ref.source).collection(ref) }
                .onSuccess { fresh ->
                    page = fresh; pageCache[ref.key] = fresh; offline = false; staleLists -= ref.key
                    if (app.nocturne.data.OfflinePages.keeps(ref)) graph.scope.launch(kotlinx.coroutines.Dispatchers.Default) { app.nocturne.data.OfflinePages.save(fresh, ref) }
                }
                .onFailure { e ->
                    if (e.isCancellation()) throw e
                    val saved = page ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.nocturne.data.OfflinePages.load(ref) }
                    if (saved != null) { page = saved; offline = true; staleLists += ref.key }
                    else error = app.nocturne.data.NetErrors.message(e)
                }
        }
    }

    val settings by graph.settings.state.collectAsState()
    val sortable = ref.type != CollectionType.ARTIST
    val sortMode = if (sortable) settings.playlistSort[ref.key] ?: "custom" else "custom"
    val downloaded by graph.downloads.items.collectAsState()
    val removedHere = graph.remotePlaylists.hidden.collectAsState().value[ref.key]
    val full = localPage ?: page?.let { pg -> if (removedHere.isNullOrEmpty()) pg else pg.copy(tracks = pg.tracks.filter { it.key !in removedHere }) }
    val raw = full?.let { pg ->
        // no connection: play what's on the device, in the playlist's own order
        if (!offline) pg else pg.tracks.filter { it.key in downloaded }.takeIf { it.isNotEmpty() }?.let { pg.copy(tracks = it) } ?: pg
    }
    val p = remember(raw, sortMode) { raw?.let { if (sortMode == "custom") it else it.copy(tracks = sortTracks(it.tracks, sortMode)) } }
    val header = p?.ref ?: ref
    // counted on the whole list: offline it only shows the downloaded songs
    val allTracks = full?.tracks.takeIf { header.type != CollectionType.ARTIST }
    val offlineNow = remember(allTracks, downloaded) { allTracks?.let { app.nocturne.ui.components.offlineCount(it, downloaded.keys) } }
    // progress ticks many times a second: only the count reaches the screen
    val dlProgress = graph.downloads.progress.collectAsState()
    val gettingHere by remember(allTracks) {
        val keys = allTracks?.mapTo(HashSet()) { it.key }.orEmpty()
        androidx.compose.runtime.derivedStateOf { dlProgress.value.keys.count { it in keys } }
    }
    val dimHere = offlineNow?.let { it.mostly && !it.all } == true
    fun getRest() { if (local) app.nocturne.data.downloadForOffline(ref) else (page ?: p)?.let { app.nocturne.data.downloadPage(it, ref) } }
    val canReorder = local && ref.id != LikedRef.id
    var reorder by remember(ref.key) { mutableStateOf(false) }
    var selected by remember(ref.key) { mutableStateOf<Set<String>?>(null) }
    app.nocturne.ui.PlatformBackHandler(enabled = selected != null || reorder) { selected = null; reorder = false }
    val pick: (Track) -> Unit = { tr -> val s = (selected ?: emptySet()).let { if (tr.key in it) it - tr.key else it + tr.key }; selected = s.takeIf { it.isNotEmpty() } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val playing by graph.player.state.collectAsState()
    val active = p?.let { pg -> playing.current?.key?.let { k -> pg.tracks.indexOfFirst { it.key == k } } }?.takeIf { it >= 0 }
        ?.plus(listOf(true, true, local, offline, sortable && (p?.tracks?.size ?: 0) > 1, header.type == CollectionType.ARTIST).count { it })
    LaunchedEffect(header.key, playing.queueTitle, active != null, p?.tracks?.size) {
        if (p != null && active != null && playing.queueTitle == header.displayTitle()) app.nocturne.data.RecentLists.played(header, p.tracks.size)
    }
    val topBar: @Composable () -> Unit = {
            Row(Modifier.padding(top = contentPadding.calculateTopPadding()).padding(horizontal = 4.dp)) {
                IconButton(onClick = { graph.navigator.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Spacer(Modifier.weight(1f))
                if (local && ref.id != LikedRef.id) {
                    IconButton(onClick = { covering = true }) { Icon(Icons.Rounded.Palette, t("Cover")) }
                    IconButton(onClick = { sharing = true }) { Icon(androidx.compose.material.icons.Icons.Rounded.Groups, t("Edit together")) }
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Rounded.Edit, "Rename") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Delete") }
                }
            }
    }
    val headerInfo: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                app.nocturne.ui.components.CollectionArtwork(header, Modifier.size(220.dp), header.type.shape())
                Spacer(Modifier.height(18.dp))
                val country by androidx.compose.runtime.produceState<String?>(null, header.key, p != null) {
                    if (header.type == CollectionType.ARTIST && !local && p != null) {
                        value = app.nocturne.data.ArtistCountry.of(header.copy(title = header.displayTitle()), p.tracks.take(30).map { it.title })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(header.displayTitle(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    if (!local) { SourceBadge(header.source, size = 16.dp); Spacer(Modifier.width(6.dp)) }
                    val songs = p?.tracks?.size?.takeIf { it > 0 && !local }?.let { t("%s songs", it) }
                    val sub = MaterialTheme.typography.bodyMedium
                    val subColor = if (app.nocturne.ui.theme.LocalBackdrop.current) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    // the follower count shows once, from the page's own stats
                    val subtitle = header.subtitle?.takeUnless { p?.stats?.isNotEmpty() == true && it.any(Char::isDigit) }
                        ?: header.subtitle?.let { if (header.type == CollectionType.ARTIST) t("Artist") else it }
                    if (country != null) {
                        subtitle?.let { Text(it, style = sub, color = subColor, maxLines = 1); Spacer(Modifier.width(6.dp)) }
                        app.nocturne.ui.components.Flag(country!!, width = 20.dp)
                        songs?.let { Text(" • $it", style = sub, color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    } else Text(
                        listOfNotNull(subtitle, songs).joinToString(" • "),
                        style = sub,
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                p?.stats?.takeIf { it.isNotEmpty() }?.let { st ->
                    Text(st.joinToString("  •  "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                }
                p?.description?.let {
                    var open by remember(header.key) { mutableStateOf(false) }
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (open) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp).widthIn(max = 520.dp).clip(MaterialTheme.shapes.small).clickable { open = !open }.animateContentSize())
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!local) {
                        val saved = library.saved.any { it.key == header.key }
                        FilledTonalIconButton(onClick = { graph.library.toggleSaved(header) }) {
                            Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (saved) "Remove from library" else "Save to library")
                        }
                    }
                    val tracks = p?.tracks.orEmpty()
                    Button(onClick = { graph.player.play(tracks, 0, header.displayTitle()) }, enabled = tracks.isNotEmpty(), modifier = Modifier.height(52.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(t("Play"))
                    }
                    FilledTonalIconButton(onClick = { graph.player.play(tracks, tracks.indices.random(), header.displayTitle(), shuffle = true) }, enabled = tracks.isNotEmpty()) {
                        Icon(Icons.Rounded.Shuffle, "Shuffle")
                    }
                    if (header.source != app.nocturne.model.Source.LOCAL) {
                        app.nocturne.ui.components.OfflineButton(offlineNow, gettingHere, tracks.isNotEmpty(), if (offline) null else ({ getRest() }))
                    }
                    FilledTonalIconButton(onClick = { val had = graph.player.state.value.current != null; if (graph.player.addToQueue(tracks) && had) graph.toast(app.nocturne.i18n.t("Added to queue")) }, enabled = tracks.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue")
                    }
                    if (!local) {
                        FilledTonalIconButton(onClick = { addAll = true }, enabled = tracks.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist")
                        }
                    }
                    app.nocturne.data.NocturneLinks.of(ref)?.let { link ->
                        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                        FilledTonalIconButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(link)); graph.toast(t("Link copied")) }) {
                            Icon(androidx.compose.material.icons.Icons.Rounded.Link, t("Copy Nocturne link"))
                        }
                    }
                    if (header.type != CollectionType.ARTIST) FilledTonalIconButton(onClick = { transfer = true }, enabled = tracks.isNotEmpty()) {
                        Icon(Icons.Rounded.SwapHoriz, t("Copy to another service"))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
    }
    val splitStyle = app.nocturne.ui.kit.LocalDesignStyle.current.let { it == app.nocturne.data.DesignStyle.LINUX || it == app.nocturne.data.DesignStyle.TERMINAL }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // over a busy wallpaper, a calm layer so titles, rows and buttons don't melt into it
    if (app.nocturne.ui.theme.LocalBackdrop.current) {
        val bg = MaterialTheme.colorScheme.background
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(bg.copy(alpha = 0.3f), bg.copy(alpha = 0.42f), bg.copy(alpha = 0.5f)))))
    }
    if (splitStyle && maxWidth >= 900.dp) SplitCollection(p, header, error, local, editable, ref, contentPadding, topBar, headerInfo) { attempt++ }
    else {
    app.nocturne.ui.components.JumpBox(listState, active, contentPadding.calculateBottomPadding()) {
    BarLazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp)) {
        item { topBar() }
        item { headerInfo() }
        if (local) item(key = "linked") { LinkedBar(ref.id) }
        if (offline) item(key = "offline") { OfflineBar(page?.tracks.orEmpty().count { it.key in downloaded }) { attempt++ } }
        if (sortable && (p?.tracks?.size ?: 0) > 1) item(key = "tools") {
            ListTools(ref.key, sortMode, canReorder, reorder, { on -> if (on && sortMode != "custom") graph.settings.update { it.copy(playlistSort = it.playlistSort - ref.key) }; reorder = on; selected = null }) { selected = if (selected == null) emptySet() else null }
        }
        when {
            p == null && error != null -> item {
                MessageBox(Icons.Rounded.ErrorOutline, "Couldn't load", error, actionLabel = "Retry", onAction = { attempt++ })
            }
            p == null -> item { LoadingBox() }
            p.tracks.isEmpty() && p.sections.isEmpty() -> item { MessageBox(Icons.Rounded.MusicOff, "No songs here yet") }
            else -> {
                if (header.type == CollectionType.ARTIST && p.tracks.isNotEmpty()) {
                    item { Text(t("Popular"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp)) }
                }
                val keys = app.nocturne.ui.components.occurrenceKeys(p.tracks)
                val folds = header.type == CollectionType.ARTIST && p.tracks.size > ARTIST_PREVIEW
                if (reorder && canReorder && sortMode == "custom") reorderItems(ref.id, p.tracks)
                else items(if (folds && !showAll) ARTIST_PREVIEW else p.tracks.size, key = { keys[it] }) { i ->
                    androidx.compose.runtime.CompositionLocalProvider(app.nocturne.ui.components.LocalOfflineDim provides dimHere) {
                    Box(rowMotion().padding(horizontal = 4.dp)) {
                        TrackRow(
                            p.tracks[i],
                            onClick = { graph.player.play(p.tracks, i, header.displayTitle()) },
                            index = if (header.type == CollectionType.ALBUM) i + 1 else null,
                            plays = p.plays[p.tracks[i].key],
                            menuContext = TrackMenuContext(playlistId = if (local && ref.id != LikedRef.id) ref.id else null, remotePlaylist = if (editable) ref.copy(title = header.title) else null, inLiked = local && ref.id == LikedRef.id),
                            selection = selected?.let { p.tracks[i].key in it },
                            onSelect = if (sortable) ({ pick(p.tracks[i]) }) else null,
                        )
                    }
                    }
                }
                if (folds) item(key = "fold") {
                    TextButton(
                        onClick = {
                            showAll = !showAll
                            if (!showAll) foldScope.launch { listState.animateScrollToItem(2) }
                        },
                        modifier = Modifier.padding(start = 10.dp),
                    ) {
                        Text(if (showAll) t("Collapse") else t("Show all") + " (${p.tracks.size})")
                        Icon(if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                }
                suggestionItems(p.suggestions, if (editable) ref.copy(title = header.title) else null)
                p.sections.forEach { section ->
                    item { SectionView(section) { list, i -> graph.player.play(list, i) } }
                }
            }
        }
    }
    }
    }
    selected?.let { sel ->
        val tracks = p?.tracks.orEmpty()
        SelectionBar(
            tracks.filter { it.key in sel }, tracks,
            TrackMenuContext(playlistId = if (local && ref.id != LikedRef.id) ref.id else null, remotePlaylist = if (editable) ref.copy(title = header.title) else null, inLiked = local && ref.id == LikedRef.id),
            Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding() + 22.dp),
            onSelectAll = { selected = tracks.map { it.key }.toSet() },
        ) { selected = null }
    }
    }

    if (sharing) CoEditDialog(ref.id) { sharing = false }
    if (covering) CoverDialog(ref.id) { covering = false }
    if (renaming) {
        var name by remember { mutableStateOf(header.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(t("Rename playlist")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { graph.library.renamePlaylist(ref.id, name); renaming = false }) { Text(t("Save")) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(t("Cancel")) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("Delete “%s”?", header.title)) },
            text = { Text(t("This playlist will be removed from your library.")) },
            confirmButton = { TextButton(onClick = { graph.library.deletePlaylist(ref.id); confirmDelete = false; graph.navigator.back() }) { Text(t("Delete")) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("Cancel")) } },
        )
    }
    if (addAll) {
        AddToPlaylistDialog(p?.tracks.orEmpty(), onDismiss = { addAll = false })
    }
    if (transfer) TransferDialog(header, p?.tracks.orEmpty(), local) { transfer = false }
}

@Composable
private fun SplitCollection(
    p: CollectionPage?, header: CollectionRef, error: String?, local: Boolean, editable: Boolean, ref: CollectionRef,
    contentPadding: PaddingValues, topBar: @Composable () -> Unit, headerInfo: @Composable () -> Unit, retry: () -> Unit,
) {
    val graph = AppGraph.instance
    var filter by remember(ref.key) { mutableStateOf("") }
    Row(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.width(340.dp).fillMaxHeight().scrollWithBar(rememberScrollState()).padding(bottom = contentPadding.calculateBottomPadding() + 16.dp)) {
            topBar()
            headerInfo()
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            val all = p?.tracks.orEmpty()
            if (all.size > 8) OutlinedTextField(
                filter, { filter = it }, singleLine = true, placeholder = { Text(t("Find in playlist")) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(end = 12.dp, top = 8.dp, bottom = 6.dp),
            )
            val q = filter.trim()
            val shown = if (q.isEmpty()) all.indices.toList() else all.indices.filter { all[it].title.contains(q, true) || all[it].artistNames.contains(q, true) }
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val playing by graph.player.state.collectAsState()
            val active = playing.current?.key?.let { k -> shown.indexOfFirst { all[it].key == k } }?.takeIf { it >= 0 }
            when {
                p == null && error != null -> MessageBox(Icons.Rounded.ErrorOutline, "Couldn't load", error, actionLabel = "Retry", onAction = retry)
                p == null -> LoadingBox()
                all.isEmpty() && p.sections.isEmpty() -> MessageBox(Icons.Rounded.MusicOff, "No songs here yet")
                else -> app.nocturne.ui.components.JumpBox(listState, active, contentPadding.calculateBottomPadding()) {
                    val keys = app.nocturne.ui.components.occurrenceKeys(all)
                    BarLazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp)) {
                        items(shown.size, key = { keys[shown[it]] }) { n ->
                            val i = shown[n]
                            TrackRow(
                                all[i],
                                onClick = { graph.player.play(all, i, header.displayTitle()) },
                                index = if (header.type == CollectionType.ALBUM) i + 1 else null,
                                plays = p.plays[all[i].key],
                                menuContext = TrackMenuContext(playlistId = if (local && ref.id != LikedRef.id) ref.id else null, remotePlaylist = if (editable) ref.copy(title = header.title) else null, inLiked = local && ref.id == LikedRef.id),
                            )
                        }
                        if (q.isEmpty()) suggestionItems(p.suggestions, if (editable) ref.copy(title = header.title) else null)
                        if (q.isEmpty()) p.sections.forEach { section ->
                            item { SectionView(section) { list, i -> graph.player.play(list, i) } }
                        }
                    }
                }
            }
        }
    }
}

/** Makes a cover from the songs or a gradient with the playlist's name. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CoverDialog(playlistId: String, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val p = library.playlists.firstOrNull { it.id == playlistId } ?: return
    var seed by remember { mutableStateOf(kotlin.random.Random.nextInt(0, 1000)) }
    val options = remember(p.name, p.tracks.size, seed) {
        val r = kotlin.random.Random(seed)
        listOfNotNull(app.nocturne.ui.components.mosaicCover(p.tracks.map { it.artworkUrl })) +
            (0 until 24).shuffled(r).take(5).map { app.nocturne.ui.components.gradientCover(it, p.name) }
    }
    val pick = app.nocturne.ui.rememberImagePicker { graph.library.setPlaylistCover(playlistId, app.nocturne.ui.components.imageCover(it)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Palette, null) },
        title = { Text(t("Playlist cover")) },
        text = {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                (listOfNotNull(p.cover?.takeIf { app.nocturne.ui.components.isImageCover(it) }) + options).forEach { spec ->
                    val on = p.cover == spec
                    app.nocturne.ui.components.Artwork(
                        spec,
                        Modifier.size(96.dp)
                            .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium) else Modifier)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { graph.library.setPlaylistCover(playlistId, spec) },
                        MaterialTheme.shapes.medium,
                    )
                }
                androidx.compose.foundation.layout.Box(
                    Modifier.size(96.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { pick() },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null)
                        Text(t("Your photo"), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Done")) } },
        dismissButton = {
            Row {
                if (p.cover != null) TextButton(onClick = { graph.library.setPlaylistCover(playlistId, null) }) { Text(t("First song")) }
                TextButton(onClick = { seed++ }) { Text(t("More")) }
            }
        },
    )
}

/** Share a playlist for editing together: the code, and a way to stop. */
@Composable
private fun CoEditDialog(playlistId: String, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val code = library.playlists.firstOrNull { it.id == playlistId }?.shareCode
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(androidx.compose.material.icons.Icons.Rounded.Groups, null) },
        title = { Text(t("Edit together")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (code == null) Text(t("Friends with the code see this playlist and can add or remove songs. Changes show up for everyone right away."))
                else {
                    Text(t("Share this code. Whoever joins with it edits the same playlist."))
                    Text(
                        code.chunked(4).joinToString("-"), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(code)); graph.toast(t("Code copied")) },
                    )
                }
            }
        },
        confirmButton = {
            if (code == null) TextButton(onClick = { graph.coPlaylists.share(playlistId) }) { Text(t("Share")) }
            else TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(code)); graph.toast(t("Code copied")) }) { Text(t("Copy code")) }
        },
        dismissButton = {
            if (code != null) TextButton(onClick = { graph.coPlaylists.stopSharing(playlistId); onDismiss() }) { Text(t("Stop sharing")) }
            else TextButton(onClick = onDismiss) { Text(t("Close")) }
        },
    )
}

private const val ARTIST_PREVIEW = 5

private fun androidx.compose.foundation.lazy.LazyListScope.suggestionItems(tracks: List<app.nocturne.model.Track>, editRef: CollectionRef?) {
    if (tracks.isEmpty()) return
    item(key = "suggestions") {
        Column(Modifier.padding(top = 20.dp)) {
            androidx.compose.material3.HorizontalDivider(Modifier.padding(bottom = 16.dp))
            Text(t("Suggestions"), style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, bottom = 6.dp))
        }
    }
    val sgKeys = app.nocturne.ui.components.occurrenceKeys(tracks)
    items(tracks.size, key = { "sg-" + sgKeys[it] }) { i ->
        val graph = AppGraph.instance
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { TrackRow(tracks[i], onClick = { graph.player.play(tracks, i, t("Suggestions")) }) }
            if (editRef != null) IconButton(onClick = { graph.remotePlaylists.add(editRef, listOf(tracks[i])) }) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, t("Add to playlist"))
            }
        }
    }
}

private val SORTS = listOf("custom", "recent", "title", "artist", "album", "duration")

private fun sortLabel(m: String) = when (m) {
    "recent" -> "Recently added"; "title" -> "Title"; "artist" -> "Artist"; "album" -> "Album"; "duration" -> "Duration"; else -> "Custom order"
}

internal fun sortTracks(tracks: List<app.nocturne.model.Track>, mode: String): List<app.nocturne.model.Track> = when (mode) {
    "recent" -> tracks.asReversed().toList()
    "title" -> tracks.sortedBy { it.title.lowercase() }
    "artist" -> tracks.sortedWith(compareBy({ it.artistNames.lowercase() }, { it.album?.lowercase() ?: "" }))
    "album" -> tracks.sortedWith(compareBy({ it.album?.lowercase() ?: "\uFFFF" }, { it.title.lowercase() }))
    "duration" -> tracks.sortedBy { it.durationMs }
    else -> tracks
}

@Composable
private fun ListTools(key: String, mode: String, canReorder: Boolean, reorder: Boolean, onReorder: (Boolean) -> Unit, onSelect: () -> Unit) {
    val graph = AppGraph.instance
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        // the sort label gives way first, Select always stays
        Box(Modifier.weight(1f, fill = false)) {
            TextButton(onClick = { open = true }) {
                Icon(Icons.AutoMirrored.Rounded.Sort, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t(sortLabel(mode)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }) {
                SORTS.forEach { m ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(t(sortLabel(m))) },
                        leadingIcon = { if (m == mode) Icon(Icons.Rounded.Check, null) },
                        onClick = {
                            open = false
                            if (m != "custom") onReorder(false)
                            graph.settings.update { it.copy(playlistSort = if (m == "custom") it.playlistSort - key else it.playlistSort + (key to m)) }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.weight(0.001f))
        if (canReorder) TextButton(onClick = { onReorder(!reorder) }) {
            Icon(if (reorder) Icons.Rounded.Check else Icons.Rounded.DragHandle, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(t(if (reorder) "Done" else "Edit order"), maxLines = 1, softWrap = false)
        }
        IconButton(onClick = onSelect) { Icon(Icons.Rounded.Checklist, t("Select")) }
    }
}

// Drag the handle to move a song; the order is saved when you let go.
private fun androidx.compose.foundation.lazy.LazyListScope.reorderItems(id: String, source: List<app.nocturne.model.Track>) {
    item(key = "reorder") {
        val graph = AppGraph.instance
        var order by remember(source) { mutableStateOf(source.zip(app.nocturne.ui.components.occurrenceKeys(source))) }
        var dragging by remember { mutableStateOf<String?>(null) }
        var dy by remember { mutableStateOf(0f) }
        var rowH by remember { mutableStateOf(1f) }
        Column {
            order.forEach { (tr, k) ->
                androidx.compose.runtime.key(k) {
                    val me = dragging == k
                    Row(
                        Modifier.fillMaxWidth()
                            .onSizeChanged { rowH = it.height.toFloat().coerceAtLeast(1f) }
                            .zIndex(if (me) 1f else 0f)
                            .graphicsLayer { if (me) { translationY = dy; shadowElevation = 12f } }
                            .background(if (me) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent, MaterialTheme.shapes.medium)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { TrackRow(tr, onClick = {}) }
                        Icon(
                            Icons.Rounded.DragHandle, t("Move"),
                            Modifier.padding(end = 8.dp).size(40.dp).padding(8.dp).pointerInput(k) {
                                detectDragGestures(
                                    onDragStart = { dragging = k; dy = 0f },
                                    onDragEnd = { dragging = null; dy = 0f; graph.library.reorderPlaylist(id, order.map { it.first }) },
                                    onDragCancel = { dragging = null; dy = 0f },
                                ) { change, drag ->
                                    change.consume()
                                    dy += drag.y
                                    val i = order.indexOfFirst { it.second == k }
                                    if (dy > rowH / 2 && i < order.lastIndex) { order = order.toMutableList().apply { add(i + 1, removeAt(i)) }; dy -= rowH }
                                    else if (dy < -rowH / 2 && i > 0) { order = order.toMutableList().apply { add(i - 1, removeAt(i)) }; dy += rowH }
                                }
                            },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(
    picked: List<app.nocturne.model.Track>, all: List<app.nocturne.model.Track>, ctx: TrackMenuContext,
    modifier: Modifier, onSelectAll: () -> Unit, onClose: () -> Unit,
) {
    val graph = AppGraph.instance
    var adding by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val none = picked.isEmpty()
    Row(
        modifier.padding(horizontal = 12.dp).fillMaxWidth().shadow(10.dp, pxRound(28.dp))
            .background(cs.secondaryContainer, pxRound(28.dp)).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, t("Cancel")) }
        Text(t("%s selected", picked.size), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = onSelectAll, enabled = picked.size < all.size) { Icon(Icons.Rounded.SelectAll, t("Select all")) }
        IconButton(onClick = { graph.player.playNext(picked); graph.toast(t("Will play next")); onClose() }, enabled = !none) { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, t("Play next")) }
        IconButton(onClick = { graph.player.addToQueue(picked); graph.toast(t("Added to queue")); onClose() }, enabled = !none) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, t("Add to queue")) }
        IconButton(onClick = { adding = true }, enabled = !none) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, t("Add to playlist")) }
        IconButton(onClick = {
            graph.scope.launch { graph.toast(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.nocturne.data.queueOffline(graph.downloads, picked) }) }
            onClose()
        }, enabled = !none) { Icon(Icons.Rounded.Download, t("Download")) }
        if (ctx.playlistId != null || ctx.remotePlaylist != null || ctx.inLiked) IconButton(onClick = { removeMany(picked, ctx); onClose() }, enabled = !none) {
            Icon(Icons.Rounded.Delete, t("Remove"), tint = cs.error)
        }
        }
    }
    if (adding) AddToPlaylistDialog(picked, onDismiss = { adding = false; onClose() })
}

private fun removeMany(tracks: List<app.nocturne.model.Track>, ctx: TrackMenuContext) {
    val g = AppGraph.instance
    when {
        ctx.playlistId != null -> {
            val before = g.library.playlist(ctx.playlistId)?.tracks.orEmpty()
            tracks.forEach { g.library.removeFromPlaylist(ctx.playlistId, it) }
            g.toast(t("Removed %s songs", tracks.size)) { g.library.reorderPlaylist(ctx.playlistId, before) }
        }
        ctx.remotePlaylist != null -> {
            if (tracks.mapNotNull { g.remotePlaylists.remove(ctx.remotePlaylist, it) }.isEmpty()) return
            g.toast(t("Removed %s songs", tracks.size)) { g.remotePlaylists.add(ctx.remotePlaylist, tracks) }
        }
        ctx.inLiked -> {
            tracks.forEach { g.toggleLike(it) }
            g.toast(t("Removed %s songs", tracks.size)) { tracks.forEach { g.toggleLike(it) } }
        }
    }
}

// Same playlist rebuilt on another service (songs matched one by one), or saved into the Nocturne library.
@Composable
private fun TransferDialog(header: CollectionRef, tracks: List<Track>, local: Boolean, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val targets = remember { graph.remotePlaylists.services().filter { local || it != header.source } }
    var name by remember { mutableStateOf(header.displayTitle()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.SwapHoriz, null) },
        title = { Text(t("Copy to another service")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(t("Name")) }, modifier = Modifier.fillMaxWidth())
                if (targets.isEmpty() && local) Text(t("Sign in to YouTube Music, Spotify or SoundCloud in Accounts to copy playlists there."), style = MaterialTheme.typography.bodySmall)
                targets.forEach { src ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable {
                            graph.remotePlaylists.create(src, name, tracks)
                            graph.toast(t("Copying %s songs to %s…", tracks.size, src.label))
                            onDismiss()
                        }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SourceBadge(src, size = 24.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(src.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (!local) Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable {
                        graph.library.createPlaylist(name.trim().ifBlank { header.displayTitle() }, tracks)
                        graph.toast(t("Saved “%s” to your library", name.trim()))
                        onDismiss()
                    }.padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.nocturne.ui.NocturneLogo(Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(t("Nocturne library"), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun LinkedBar(id: String) {
    val graph = AppGraph.instance
    val lib by graph.library.state.collectAsState()
    val p = lib.playlists.firstOrNull { it.id == id } ?: return
    val origin = p.origin ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val src = app.nocturne.data.LinkedPlaylists.sourceOf(origin)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(pxRound(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        app.nocturne.ui.components.SourceBadge(src, size = 18.dp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(t("Synced with %s", src.label), style = MaterialTheme.typography.labelLarge)
            Text(t("Updates by itself. Your own changes here are replaced."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (busy) app.nocturne.ui.kit.CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
        else IconButton(onClick = {
            busy = true
            scope.launch {
                val ok = app.nocturne.data.LinkedPlaylists.syncNow(graph, id)
                busy = false
                graph.toast(t(if (ok) "Up to date" else "Couldn't reach the original"))
            }
        }) { Icon(Icons.Rounded.Sync, t("Sync now")) }
        IconButton(onClick = { graph.library.linkPlaylist(id, null); graph.toast(t("Won't sync any more")) }) { Icon(Icons.Rounded.LinkOff, t("Stop syncing")) }
    }
}

@Composable
private fun OfflineBar(onDevice: Int, retry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CloudOff, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            if (onDevice > 0) t("Offline · %s downloaded songs", onDevice) else t("Offline · saved copy, songs need a connection"),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = retry) { Text(t("Retry")) }
    }
}
