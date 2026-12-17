package app.nocturne.ui.screens

import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.focus.focusRequester
import app.nocturne.data.isCancellation
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Diversity3
import app.nocturne.data.with
import app.nocturne.data.on
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.onRightClick
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Download
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.components.BarLazyVerticalGrid
import androidx.compose.material.icons.rounded.Groups
import app.nocturne.ui.components.rowMotion
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Refresh
import app.nocturne.i18n.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.FilledTonalButton
import app.nocturne.ui.kit.FilterChip
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import app.nocturne.ui.kit.OutlinedTextField
import androidx.compose.material3.Text
import app.nocturne.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import androidx.compose.runtime.produceState
import app.nocturne.model.AccountLibrary
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.Section
import app.nocturne.ui.components.SectionView
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.ui.Screen
import app.nocturne.ui.components.CollectionCard
import app.nocturne.ui.components.MessageBox
import app.nocturne.ui.components.TrackMenuContext
import app.nocturne.ui.components.TrackRow

enum class LibraryTab(val label: String) { ONLINE("Accounts"), SONGS("Liked"), PLAYLISTS("Playlists"), SMART("Smart playlists"), PODCASTS("Podcasts"), RADIO("Radio"), ALBUMS("Albums"), ARTISTS("Artists"), HISTORY("History"), LOCAL("On device"), DOWNLOADS("Downloaded") }

/** Tabs in the user's order (settings keep their names); new tabs keep their usual place at the end. */
fun libraryTabs(order: List<String>): List<LibraryTab> =
    (order.mapNotNull { n -> LibraryTab.entries.firstOrNull { it.name == n } } + LibraryTab.entries).distinct()

/** The tabs Library shows: Podcasts / Radio drop out when they're switched off app-wide. */
fun libraryTabs(s: app.nocturne.data.Settings): List<LibraryTab> = libraryTabs(s.libraryTabs).filterNot {
    (it == LibraryTab.PODCASTS && s.hidePodcasts) || (it == LibraryTab.RADIO && s.hideRadio)
}

val LikedRef = CollectionRef("liked", Source.YOUTUBE_MUSIC, CollectionType.LOCAL, "Liked songs")

@Composable
fun LibraryScreen(contentPadding: PaddingValues) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val tabs = libraryTabs(settings)
    // nothing signed in: open on what's already here instead of an empty Accounts page
    var tab by rememberSaveable { mutableStateOf(tabs.first().let { f -> if (f == LibraryTab.ONLINE && graph.enabledProviders().none { it.isSignedIn }) tabs.firstOrNull { it != LibraryTab.ONLINE } ?: f else f }) }
    var creating by remember { mutableStateOf(false) }
    var blending by remember { mutableStateOf(false) }
    if (blending) BlendDialog { blending = false }
    var joining by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyDownloaded by rememberSaveable { mutableStateOf(false) }
    val q = if (searching) query.trim() else ""
    // the keyboard comes up when the search is opened, not every time Library shows again
    var focusSearch by remember { mutableStateOf(false) }
    app.nocturne.ui.PlatformBackHandler(enabled = searching) { searching = false; query = "" }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { graph.syncLikes() } }

    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Liquid Glass already shows "Library" as the large title above
            if (app.nocturne.ui.kit.LocalDesignStyle.current == app.nocturne.data.DesignStyle.GLASS) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            else Text(t("Library"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            // lit while a search is open, so it's clear the lists below are filtered
            val cs = MaterialTheme.colorScheme
            androidx.compose.material3.IconButton(
                onClick = { searching = !searching; focusSearch = searching; if (!searching) query = "" },
                colors = if (searching) androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
                else androidx.compose.material3.IconButtonDefaults.iconButtonColors(),
            ) { androidx.compose.material3.Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, t("Search your library")) }
            IconButton(onClick = { joining = true }) { Icon(Icons.Rounded.Groups, t("Join a shared playlist")) }
            IconButton(onClick = { blending = true }) { Icon(Icons.Rounded.Diversity3, t("Blend with a friend")) }
            IconButton(onClick = { creating = true }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "New playlist") }
        }
        if (searching) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            androidx.compose.runtime.LaunchedEffect(focusSearch) { if (focusSearch) { runCatching { focus.requestFocus() }; focusSearch = false } }
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
                placeholder = { Text(t("Playlists, albums, artists, songs")) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.primary) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, t("Clear")) } },
                shape = MaterialTheme.shapes.extraLarge,
            )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tabs) { lt -> FilterChip(selected = tab == lt || (tab !in tabs && lt == tabs.first()), onClick = { tab = lt }, label = { Text(t(lt.label)) }) }
        }
        val bottom = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp)
        // the open tab may just have been switched off in Settings
        when (if (tab in tabs) tab else tabs.first()) {
            LibraryTab.ONLINE -> OnlineLibrary(bottom, q)
            LibraryTab.SONGS -> TrackList(library.liked.matching(q), t("Liked songs"), bottom, Icons.Rounded.FavoriteBorder, "No liked songs yet", "Tap the heart in the player to save songs here.", filtered = q.isNotEmpty())
            LibraryTab.HISTORY -> TrackList(library.history.map { it.track }.matching(q), t("History"), bottom, Icons.Rounded.History, "Nothing played yet", null, filtered = q.isNotEmpty(),
                action = { if (library.history.isNotEmpty()) IconButton(onClick = { app.nocturne.ui.Confirm.ask("Clear listening history?", "Stats, Recap and recommendations based on it will start from zero.", "Clear") { graph.library.clearHistory() } }) { Icon(Icons.Rounded.Delete, "Clear history") } })
            LibraryTab.SMART -> SmartPlaylistsView(bottom)
            LibraryTab.PODCASTS -> PodcastsView(bottom)
            LibraryTab.RADIO -> RadioView(bottom)
            LibraryTab.LOCAL -> LocalMusic(bottom)
            LibraryTab.DOWNLOADS -> {
                val dl by graph.downloads.items.collectAsState()
                Column {
                    DownloadedLists(dl.keys, q, listOf(LikedRef.copy(title = t("Liked songs"), artworkUrl = library.liked.firstOrNull()?.artworkUrl) to library.liked) + library.playlists.map { it.ref to it.tracks })
                    TrackList(dl.values.map { it.track }.reversed().matching(q), t("All downloaded songs"), bottom, Icons.Rounded.LibraryMusic, "No downloads yet",
                        "Use “Download” in a song's menu or on an album or playlist to listen offline.", filtered = q.isNotEmpty() && dl.isNotEmpty())
                }
            }
            LibraryTab.PLAYLISTS -> {
                val refs = listOf(LikedRef.copy(title = t("Liked songs"), subtitle = t("%s songs", library.liked.size), artworkUrl = library.liked.firstOrNull()?.artworkUrl)) +
                    library.playlists.map { it.ref } + library.saved.filter { it.type == CollectionType.PLAYLIST }
                val folders = app.nocturne.data.Feature.FOLDERS.on()
                Column {
                    val shown = offlineFilter(refs.distinctBy { it.key }.matchingRefs(q), onlyDownloaded) { onlyDownloaded = it }
                    if (folders && q.isEmpty() && !onlyDownloaded) FolderedGrid(shown, library.folders, bottom)
                    else {
                        if (library.playlists.size + library.saved.size >= 30 && !settings.foldersHintDismissed && q.isEmpty()) FoldersHint()
                        if (shown.isEmpty() && (q.isNotEmpty() || onlyDownloaded)) NothingFound()
                        else CollectionGrid(shown, bottom)
                    }
                }
            }
            LibraryTab.ALBUMS -> {
                val refs = library.saved.filter { it.type == CollectionType.ALBUM }
                if (refs.isEmpty()) MessageBox(Icons.Rounded.LibraryMusic, "No saved albums", "Save albums from their page to find them here.")
                else Column {
                    val shown = offlineFilter(refs.matchingRefs(q), onlyDownloaded) { onlyDownloaded = it }
                    if (shown.isEmpty()) NothingFound() else CollectionGrid(shown, bottom)
                }
            }
            LibraryTab.ARTISTS -> {
                val refs = library.saved.filter { it.type == CollectionType.ARTIST }
                if (refs.isEmpty()) MessageBox(Icons.Rounded.LibraryMusic, "No followed artists", "Follow artists from their page.")
                else refs.matchingRefs(q).let { if (it.isEmpty()) NothingFound() else CollectionGrid(it, bottom) }
            }
        }
    }

    if (joining) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { joining = false },
            icon = { Icon(Icons.Rounded.Groups, null) },
            title = { Text(t("Join a shared playlist")) },
            text = { OutlinedTextField(code, { code = it }, singleLine = true, placeholder = { Text("ABCD-1234") }) },
            confirmButton = {
                TextButton(onClick = {
                    val p = graph.coPlaylists.join(code)
                    joining = false
                    graph.navigator.push(Screen.Collection(p.ref))
                }, enabled = code.count { it.isLetterOrDigit() } >= 8) { Text(t("Join")) }
            },
            dismissButton = { TextButton(onClick = { joining = false }) { Text(t("Cancel")) } },
        )
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(t("New playlist")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(t("Name")) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { graph.library.createPlaylist(name); creating = false; tab = LibraryTab.PLAYLISTS }) { Text(t("Create")) } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(t("Cancel")) } },
        )
    }
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    title: String,
    padding: PaddingValues,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector,
    emptyTitle: String,
    emptyText: String?,
    /** Narrowed by the Library search: empty means no match, not an empty list. */
    filtered: Boolean = false,
    action: @Composable () -> Unit = {},
) {
    val player = AppGraph.instance.player
    if (tracks.isEmpty()) {
        if (filtered) NothingFound() else MessageBox(emptyIcon, emptyTitle, emptyText)
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val playing by player.state.collectAsState()
    val active = playing.current?.key?.let { k -> tracks.indexOfFirst { it.key == k } }?.takeIf { it >= 0 }?.plus(1)
    app.nocturne.ui.components.JumpBox(listState, active, padding.calculateBottomPadding()) {
    BarLazyColumn(state = listState, contentPadding = padding) {
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { player.play(tracks, 0, title) }) {
                    Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(t("Play"))
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { player.play(tracks, tracks.indices.random(), title, shuffle = true) }) {
                    Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text(t("Shuffle"))
                }
                Spacer(Modifier.weight(1f))
                Text("${tracks.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                action()
            }
        }
        val keys = app.nocturne.ui.components.occurrenceKeys(tracks)
        items(tracks.size, key = { keys[it] }) { i ->
            TrackRow(tracks[i], onClick = { player.play(tracks, i, title) }, modifier = rowMotion().padding(horizontal = 4.dp), menuContext = TrackMenuContext())
        }
    }
    }
}

private fun String.hit(q: String) = contains(q, ignoreCase = true)

fun List<Track>.matching(q: String): List<Track> =
    if (q.isEmpty()) this else filter { it.title.hit(q) || it.artistNames.hit(q) || it.album?.hit(q) == true }

fun List<CollectionRef>.matchingRefs(q: String): List<CollectionRef> =
    if (q.isEmpty()) this else filter { it.title.hit(q) || it.subtitle?.hit(q) == true }

@Composable
private fun NothingFound() = MessageBox(Icons.Rounded.Search, "Nothing found", null)

/** "Downloaded" chip over a grid: narrows it to lists with songs on the device, whole ones first. */
@Composable
private fun offlineFilter(refs: List<CollectionRef>, on: Boolean, set: (Boolean) -> Unit): List<CollectionRef> {
    val graph = AppGraph.instance
    val dl by graph.downloads.items.collectAsState()
    if (dl.isEmpty()) {
        // everything was deleted: the chip is gone, so the filter can't stay on
        if (on) androidx.compose.runtime.SideEffect { set(false) }
        return refs
    }
    val lib by graph.library.state.collectAsState()
    var known by remember { mutableStateOf<Map<String, app.nocturne.ui.components.OfflineCount>?>(null) }
    androidx.compose.runtime.LaunchedEffect(refs, dl.size, lib.liked.size, lib.playlists) {
        known = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            refs.mapNotNull { r ->
                val c = when {
                    r.type == CollectionType.LOCAL && r.id == LikedRef.id -> app.nocturne.ui.components.offlineCount(lib.liked, dl.keys)
                    r.type == CollectionType.LOCAL -> lib.playlists.firstOrNull { it.id == r.id }?.let { app.nocturne.ui.components.offlineCount(it.tracks, dl.keys) }
                    else -> app.nocturne.data.OfflinePages.trackKeys(r)?.let { k -> app.nocturne.ui.components.OfflineCount(k.count { it in dl }, k.size) }
                }
                c?.takeIf { it.any }?.let { r.key to it }
            }.toMap()
        }
    }
    val counts = known ?: return refs
    if (counts.isEmpty() && !on) return refs
    Row(Modifier.padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = on, onClick = { set(!on) },
            label = { Text(t("Downloaded") + " · ${counts.size}") },
            leadingIcon = { app.nocturne.ui.components.DownloadedBadge(size = 18.dp) },
        )
    }
    return if (!on) refs else refs.filter { it.key in counts }.sortedByDescending { counts[it.key]?.all == true }
}

@Composable
private fun CollectionGrid(refs: List<CollectionRef>, padding: PaddingValues) {
    val nav = AppGraph.instance.navigator
    BarLazyVerticalGrid(columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = padding.calculateBottomPadding())) {
        items(refs.distinctBy { it.key }, key = { it.key }) { ref -> CollectionCard(ref, onClick = { nav.push(Screen.Collection(ref)) }, width = null) }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
    }
}

// playlists and albums with songs on this device, so downloads open grouped and in order
@Composable
private fun DownloadedLists(downloaded: Set<String>, q: String, mine: List<Pair<CollectionRef, List<Track>>>) {
    if (downloaded.isEmpty()) return
    val saved by app.nocturne.data.OfflinePages.entries.collectAsState()
    var lists by remember { mutableStateOf<List<CollectionRef>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(downloaded, saved, mine) {
        lists = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            fun label(r: CollectionRef, n: Int) = r.copy(subtitle = t("%s downloaded", n))
            val own = mine.mapNotNull { (r, tr) -> tr.count { it.key in downloaded }.takeIf { it > 0 }?.let { label(r, it) } }
            // song keys are cached per list: only the first look reads the pages from disk
            val found = app.nocturne.data.OfflinePages.candidates(saved).mapNotNull { e ->
                app.nocturne.data.OfflinePages.trackKeys(e.ref)?.count { it in downloaded }?.takeIf { it > 0 }?.let { e to it }
            }
            // lists with songs on the device stay in the index for good
            app.nocturne.data.OfflinePages.pin(found.filter { !it.first.pinned }.map { it.first.ref.key })
            (own + found.map { (e, n) -> label(e.ref, n) }).distinctBy { it.key }
        }
    }
    val shown = lists.matchingRefs(q)
    if (shown.isEmpty()) return
    val nav = AppGraph.instance.navigator
    Text(t("Playlists and albums"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 18.dp, top = 4.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(shown.distinctBy { it.key }, key = { it.key }) { ref -> CollectionCard(ref, onClick = { nav.push(Screen.Collection(ref)) }, width = 132.dp) }
    }
}

private val onlineCache = mutableMapOf<Source, AccountLibrary>()

@Composable
private fun OnlineLibrary(padding: PaddingValues, q: String = "") {
    val graph = AppGraph.instance
    val accounts by graph.accounts.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val hidden = settings.accountsHidden
    val providers = graph.enabledProviders().filter { it.isSignedIn && it.source.name !in hidden }
    val nocturne = buildList {
        // an empty Liked card says nothing here (and would hide "No accounts connected")
        if ("nocturne:liked" !in hidden && library.liked.isNotEmpty()) add(LikedRef.copy(title = t("Liked songs"), subtitle = t("%s songs", library.liked.size), artworkUrl = library.liked.firstOrNull()?.artworkUrl))
        if ("nocturne:playlists" !in hidden) addAll(library.playlists.map { it.ref })
    }.distinctBy { it.key }.matchingRefs(q)
    if (providers.isEmpty() && nocturne.isEmpty() && q.isEmpty()) {
        MessageBox(
            Icons.Rounded.LibraryMusic,
            "No accounts connected",
            "Sign in to YouTube Music, Spotify or SoundCloud to see your playlists and liked songs here.",
            actionLabel = "Connect accounts",
            onAction = { graph.navigator.push(Screen.SettingsPage(SettingsCategory.ACCOUNTS)) },
        )
        return
    }
    // each account loads on its own: a failing one shows its error instead of hiding or stalling the rest
    var retry by remember { mutableStateOf(0) }
    val errors = remember { androidx.compose.runtime.mutableStateMapOf<Source, String>() }
    val libs = remember { androidx.compose.runtime.mutableStateMapOf<Source, AccountLibrary>().apply { providers.forEach { p -> onlineCache[p.source]?.let { put(p.source, it) } } } }
    val sources = providers.map { it.source }
    // reload on sign-in changes only: the account record also changes when session cookies are refreshed
    val who = listOf(accounts.youtubeSignedIn, accounts.spotifySignedIn, accounts.soundcloudUserId)
    var refreshing by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(who, retry, sources) {
        // pull or Retry reads again; opening the tab takes a recent copy
        val fresh = retry > 0
        refreshing = fresh
        providers.map { p ->
            launch {
                errors.remove(p.source)
                // the first page of each list shows at once, the rest adds on
                runCatching { p.library(fresh) { part -> libs[p.source] = part } }
                    .onSuccess { lib -> if (lib != null) { onlineCache[p.source] = lib; libs[p.source] = lib } else errors[p.source] = t("Sign in again to see this library") }
                    .onFailure { e -> if (e.isCancellation()) throw e else if (p.source !in libs) errors[p.source] = app.nocturne.data.NetErrors.message(e) }
            }
        }.forEach { it.join() }
        refreshing = false
    }
    // a search that matches nothing anywhere (still loading isn't nothing)
    val nothing = q.isNotEmpty() && nocturne.isEmpty() && sources.all { src ->
        libs[src]?.let { (listOfNotNull(it.liked) + it.playlists + it.albums + it.artists).matchingRefs(q).isEmpty() } ?: (src in errors)
    }
    if (nothing) { NothingFound(); return }
    app.nocturne.ui.components.RefreshBox(isRefreshing = refreshing, onRefresh = { retry++ }, modifier = Modifier.fillMaxSize()) {
    BarLazyColumn(contentPadding = padding) {
        val own: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            if (nocturne.isNotEmpty()) item(key = "nocturne") {
                SectionView(Section("Nocturne • ${t("Playlists")}", nocturne.map { MediaEntry.Collection(it) }), icon = { app.nocturne.ui.NocturneLogo(Modifier.size(18.dp)) }) { _, _ -> }
            }
        }
        if (settings.nocturneFirst) own()
        if (providers.isEmpty() && q.isEmpty()) item(key = "connect") {
            TextButton(onClick = { graph.navigator.push(Screen.SettingsPage(SettingsCategory.ACCOUNTS)) }, modifier = Modifier.padding(horizontal = 10.dp)) { Text(t("Connect accounts")) }
        }
        sources.forEach { src ->
            val lib = libs[src]
            val err = errors[src]
            when {
                lib == null && err != null -> item(key = "err:${src.name}") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            app.nocturne.ui.components.SourceBadge(src, size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(src.label, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
                        TextButton(onClick = { retry++ }) { Text(t("Retry")) }
                    }
                }
                lib == null -> item(key = "load:${src.name}") { app.nocturne.ui.components.LoadingBox() }
                else -> {
                    val top = (listOfNotNull(lib.liked) + lib.playlists).matchingRefs(q)
                    if (top.isNotEmpty()) item(key = "pl:${src.name}") {
                        // Spotify keeps its own mixes from other apps: say so once, quietly
                        val hint = if (src == Source.SPOTIFY) "Spotify's own mixes (Discover Weekly, Daily Mix) aren't available to other apps" else null
                        SectionView(Section("${lib.source.label} • ${t("Playlists")}", top.map { MediaEntry.Collection(it) }, source = lib.source), subtitle = hint) { _, _ -> }
                    }
                    val albums = lib.albums.matchingRefs(q)
                    val artists = lib.artists.matchingRefs(q)
                    if (albums.isNotEmpty()) item(key = "al:${src.name}") {
                        SectionView(Section("${lib.source.label} • ${t("Albums")}", albums.map { MediaEntry.Collection(it) }, source = lib.source)) { _, _ -> }
                    }
                    if (artists.isNotEmpty()) item(key = "ar:${src.name}") {
                        SectionView(Section("${lib.source.label} • ${t("Artists")}", artists.map { MediaEntry.Collection(it) }, source = lib.source)) { _, _ -> }
                    }
                }
            }
        }
        if (!settings.nocturneFirst) own()
        val loaded = sources.all { it in libs || it in errors }
        val anyHit = nocturne.isNotEmpty() || sources.any { s -> libs[s]?.let { (listOfNotNull(it.liked) + it.playlists + it.albums + it.artists).matchingRefs(q).isNotEmpty() } == true }
        if (q.isNotEmpty() && loaded && !anyHit) item(key = "none") { NothingFound() }
    }
    }
}

@Composable
private fun LocalMusic(padding: PaddingValues) {
    val graph = AppGraph.instance
    val tracks by graph.local.tracks.collectAsState()
    var allowed by remember { mutableStateOf(app.nocturne.source.hasLocalAudioAccess()) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(allowed) { if (allowed && tracks == null) graph.local.rescan() }
    when {
        !allowed -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            MessageBox(Icons.Rounded.LibraryMusic, "Music on this device", "Allow access to play the songs stored on your phone.")
            FilledTonalButton(onClick = { app.nocturne.source.requestLocalAudioAccess { ok -> allowed = ok } }) { Text(t("Allow access")) }
        }
        tracks == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { app.nocturne.ui.kit.CircularProgressIndicator() }
        else -> TrackList(tracks.orEmpty(), t("On device"), padding, Icons.Rounded.LibraryMusic, "No music found",
            if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) "Put music into your Music folder or add a folder in Settings → Storage." else "Songs you download or copy to your phone will show up here.",
            action = { IconButton(onClick = { scope.launch { graph.local.rescan() } }) { Icon(Icons.Rounded.Refresh, "Rescan") } })
    }
}

@Composable
fun HistoryButton() {
    val nav = AppGraph.instance.navigator
    IconButton(onClick = { nav.push(app.nocturne.ui.Screen.History) }) {
        Icon(Icons.Rounded.History, t("History"), tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun HistoryScreen(contentPadding: PaddingValues) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(top = contentPadding.calculateTopPadding()).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { graph.navigator.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text(t("History"), style = MaterialTheme.typography.headlineSmall)
        }
        TrackList(library.history.map { it.track }, t("History"), PaddingValues(bottom = contentPadding.calculateBottomPadding()), Icons.Rounded.History, "Nothing played yet", null,
            action = { if (library.history.isNotEmpty()) IconButton(onClick = { app.nocturne.ui.Confirm.ask("Clear listening history?", "Stats, Recap and recommendations based on it will start from zero.", "Clear") { graph.library.clearHistory() } }) { Icon(Icons.Rounded.Delete, "Clear history") } })
    }
}

@Composable
private fun FoldersHint() {
    val graph = AppGraph.instance
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(pxRound(20.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Spacer(Modifier.width(12.dp))
        Text(t("Lots of playlists? Group them into folders."), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { graph.settings.update { it.with(app.nocturne.data.Feature.FOLDERS, true) } }) { Text(t("Turn on")) }
        IconButton(onClick = { graph.settings.update { it.copy(foldersHintDismissed = true) } }) { Icon(Icons.Rounded.Close, t("Close")) }
    }
}

@Composable
private fun FolderedGrid(refs: List<CollectionRef>, folders: Map<String, List<String>>, padding: PaddingValues) {
    val graph = AppGraph.instance
    val nav = graph.navigator
    var open by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<CollectionRef?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val byKey = refs.associateBy { it.key }
    val filed = folders.values.flatten().toSet()
    open?.takeIf { it !in folders }?.let { open = null }
    app.nocturne.ui.PlatformBackHandler(enabled = open != null) { open = null }
    BarLazyVerticalGrid(columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = padding.calculateBottomPadding())) {
        val inside = open
        if (inside != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    Text(inside, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { editing = inside }) { Icon(Icons.Rounded.Edit, t("Rename")) }
                }
            }
            val list = folders[inside].orEmpty().mapNotNull { byKey[it] }.distinctBy { it.key }
            if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(t("Empty folder. Hold a playlist to move it here."), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            items(list, key = { it.key }) { ref -> CollectionCard(ref, onClick = { nav.push(Screen.Collection(ref)) }, width = null, onLongClick = { moving = ref }) }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Hold a playlist to move it into a folder"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { creating = true }) { Icon(Icons.Rounded.CreateNewFolder, null); Spacer(Modifier.width(6.dp)); Text(t("New folder")) }
                }
            }
            items(folders.keys.toList(), key = { "folder:$it" }) { name ->
                FolderCard(name, folders[name].orEmpty().mapNotNull { byKey[it] }, onClick = { open = name }, onLongClick = { editing = name })
            }
            items(refs.filter { it.key !in filed }.distinctBy { it.key }, key = { it.key }) { ref ->
                CollectionCard(ref, onClick = { nav.push(Screen.Collection(ref)) }, width = null, onLongClick = { moving = ref })
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
    }
    moving?.let { ref ->
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text(t("Move “%s”", ref.title)) },
            text = {
                Column {
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { app.nocturne.data.downloadForOffline(ref); moving = null }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Download, null)
                        Spacer(Modifier.width(12.dp))
                        Text(t("Download for offline"), modifier = Modifier.weight(1f))
                    }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    (listOf<String?>(null) + folders.keys).forEach { f ->
                        val here = if (f == null) ref.key !in filed else folders[f].orEmpty().contains(ref.key)
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { graph.library.moveToFolder(ref.key, f); moving = null }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (f == null) Icons.Rounded.FolderOff else Icons.Rounded.Folder, null)
                            Spacer(Modifier.width(12.dp))
                            Text(f ?: t("No folder"), modifier = Modifier.weight(1f))
                            if (here) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moving = null; creating = true }) { Text(t("New folder")) } },
            dismissButton = { TextButton(onClick = { moving = null }) { Text(t("Cancel")) } },
        )
    }
    if (creating) NameDialog(t("New folder"), "") { name ->
        creating = false
        if (name != null) graph.library.createFolder(name)
    }
    editing?.let { folder ->
        NameDialog(t("Rename folder"), folder, onDelete = { graph.library.deleteFolder(folder); editing = null }) { name ->
            editing = null
            if (name != null) { graph.library.renameFolder(folder, name); if (open == folder) open = name.trim() }
        }
    }
}

@Composable
private fun FolderCard(name: String, refs: List<CollectionRef>, onClick: () -> Unit, onLongClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).onRightClick(onLongClick)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(cs.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            val arts = refs.mapNotNull { it.artworkUrl }.take(4)
            if (arts.size >= 4) Column(Modifier.fillMaxSize()) {
                arts.chunked(2).forEach { row -> Row(Modifier.weight(1f)) { row.forEach { Artwork(it, Modifier.weight(1f).fillMaxHeight(), pxRound(0.dp)) } } }
            } else Icon(Icons.Rounded.Folder, null, Modifier.size(56.dp), tint = cs.primary)
        }
        Spacer(Modifier.height(8.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(t("%s playlists", refs.size), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDelete: (() -> Unit)? = null, onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (onDelete != null) TextButton(onClick = onDelete) { Text(t("Delete folder"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text(t("Save")) } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text(t("Cancel")) } },
    )
}

@Composable
private fun BlendDialog(onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var code by remember { mutableStateOf<String?>(null) }
    var joinCode by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Diversity3, null) },
        title = { Text(t("Blend with a friend")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("One playlist from both of your favourites. It keeps updating as you two listen."), style = MaterialTheme.typography.bodyMedium)
                val c = code
                if (c == null) {
                    FilledTonalButton(onClick = { code = graph.blend.create() }, modifier = Modifier.fillMaxWidth()) { Text(t("Start a Blend")) }
                    Text(t("or join with your friend's code"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(joinCode, { joinCode = it.uppercase().take(12) }, singleLine = true, placeholder = { Text("ABCD2345") }, modifier = Modifier.fillMaxWidth())
                } else {
                    Text(t("Send this code to your friend:"), style = MaterialTheme.typography.bodyMedium)
                    Text(c, style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, letterSpacing = 3.sp)
                    TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(c)); graph.toast(t("Code copied")) }) { Text(t("Copy code")) }
                }
            }
        },
        confirmButton = {
            if (code == null) TextButton(enabled = joinCode.count { it.isLetterOrDigit() } >= 6, onClick = { graph.blend.join(joinCode); graph.toast(t("Joined the Blend")); onDismiss() }) { Text(t("Join")) }
            else TextButton(onClick = onDismiss) { Text(t("Done")) }
        },
        dismissButton = { if (code == null) TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}
