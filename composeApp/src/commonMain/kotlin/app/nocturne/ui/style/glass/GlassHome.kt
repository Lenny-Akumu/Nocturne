package app.nocturne.ui.style.glass

import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.coroutineScope
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import kotlinx.coroutines.launch
import androidx.compose.ui.zIndex
import app.nocturne.ui.components.BarLazyColumn
import app.nocturne.ui.seasonalStop
import app.nocturne.ui.demo
import app.nocturne.ui.components.EdgeArrows
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PlayArrow
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.model.CollectionType
import app.nocturne.model.MediaEntry
import app.nocturne.model.Section
import app.nocturne.model.SectionLayout
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.ui.Screen
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.components.CollectionArtwork
import app.nocturne.ui.components.LoadingBox
import app.nocturne.ui.components.LocalTrackMenu
import app.nocturne.ui.components.MessageBox
import app.nocturne.ui.components.SourceBadge
import app.nocturne.ui.components.TrackMenuContext
import app.nocturne.ui.components.displayTitle
import app.nocturne.ui.components.onRightClick
import app.nocturne.ui.kit.TextButton
import app.nocturne.ui.player.EqBars
import app.nocturne.ui.player.pressAmount

private class Mix(val title: String, val kicker: String, val tracks: List<Track>)

// Home for DesignStyle.GLASS (iPhone "Tinted glass"): large title, mix hero carousel, grouped 2-column list, shelves.
@Composable
fun GlassHome(
    contentPadding: PaddingValues,
    listState: LazyListState,
    sections: List<Section>?,
    recommended: List<Track>,
    errors: List<String>,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    play: (List<Track>, Int, String?) -> Unit,
    extras: @Composable () -> Unit = {},
) {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val greeting = greeting()
    // no inline bar on Home: the greeting just scrolls away
    LaunchedEffect(Unit) { GlassChrome.inlineTitle = null }

    val recs = remember(recommended, library.notInterested) { recommended.filterNot { graph.library.isBlocked(it) } }
    val mostPlayed = graph.library.mostPlayed(16)
    val mixes = rememberMixes().ifEmpty {
        listOfNotNull(
            Mix(t("Recommended for you"), t("Recommended for you"), recs).takeIf { recs.size >= 4 },
            Mix(t("Your top tracks"), t("Your top tracks"), mostPlayed).takeIf { mostPlayed.size >= 4 },
        )
    }

    val ptr = rememberPullToRefreshState()
    app.nocturne.ui.components.RefreshBox(
        isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize(), state = ptr,
        // Below the status bar: the glass home has no top bar above it.
        indicator = { PullToRefreshDefaults.Indicator(state = ptr, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter).padding(top = contentPadding.calculateTopPadding())) },
    ) {
        BarLazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = contentPadding) {
            item(key = "title") {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // shrinks rather than cutting "Good afternoon" short on phones
                    val big = MaterialTheme.typography.headlineMedium
                    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                        val full = remember(greeting, big) { measurer.measure(greeting, big, maxLines = 1, softWrap = false).size.width }
                        val room = constraints.maxWidth
                        val style = if (full > room && room > 0) big.copy(fontSize = maxOf(20f, big.fontSize.value * room / full * 0.97f).sp) else big
                        Text(greeting, style = style, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // other styles already have the avatar in the top bar
                    if (app.nocturne.ui.christian.Christian.active) app.nocturne.ui.christian.SinlessBadge(graph.settings.value.christianSince)
                    if (app.nocturne.ui.kit.LocalDesignStyle.current == app.nocturne.data.DesignStyle.GLASS) app.nocturne.ui.screens.HistoryButton()
                    if (app.nocturne.ui.kit.LocalDesignStyle.current == app.nocturne.data.DesignStyle.GLASS) app.nocturne.ui.screens.UnreadChatsButton()
                    if (app.nocturne.ui.kit.LocalDesignStyle.current == app.nocturne.data.DesignStyle.GLASS) GlassAvatar({ graph.navigator.push(Screen.Profile) })
                }
            }
            if (app.nocturne.ui.christian.Christian.active) item(key = "verse") {
                app.nocturne.ui.christian.VerseCard(Modifier.padding(start = 20.dp, end = 14.dp, top = 14.dp, bottom = 4.dp))
            }
            val hid = graph.settings.state.value.homeHidden
            if (mixes.isNotEmpty() && "mixes" !in hid) item(key = "mixes") { MixCarousel(mixes) { m -> play(m.tracks, 0, m.title) } }
            if ("moods" !in hid) item(key = "moods") { app.nocturne.ui.components.MoodRow() }
            if ("recap" !in hid) item(key = "recap") { app.nocturne.ui.screens.RecapReadyCard() }
            if ("recap" !in hid) item(key = "capsule") { app.nocturne.ui.components.TimeCapsuleCard() }
            if (recs.isNotEmpty()) item(key = "recs") {
                androidx.compose.foundation.layout.Column(Modifier.seasonalStop()) { GroupedGrid(recs.take(24), t("Recommended for you")) { i -> play(recs, i, t("Recommended for you")) } }
            }
            if (mostPlayed.size >= 4 && "top" !in hid) item(key = "top") {
                ShelfHeader(t("Your top tracks"))
                Shelf(mostPlayed.map { MediaEntry.Song(it) }) { i -> play(mostPlayed, i, t("Your top tracks")) }
            }
            if (library.saved.isNotEmpty() && "library" !in hid) item(key = "saved") {
                ShelfHeader(t("From your library"))
                Shelf(library.saved.take(20).map { MediaEntry.Collection(it) }) { _ -> }
            }
            item(key = "audio") { app.nocturne.ui.components.RadioPodcastRows() }
            item(key = "extras") { extras() }
            val s = sections
            when {
                s == null -> item(key = "loading") { LoadingBox() }
                s.isEmpty() && library.history.isEmpty() -> item(key = "empty") {
                    MessageBox(
                        Icons.Rounded.CloudOff, "Nothing here yet",
                        errors.joinToString("\n").ifBlank { "Search for something you love to get started." },
                        actionLabel = "Retry", onAction = onRefresh,
                    )
                }
                else -> s.forEachIndexed { idx, raw ->
                    val section = raw.copy(items = library.notInterested.let { raw.items.filterNot { it is MediaEntry.Song && graph.library.isBlocked(it.track) } })
                    if (section.items.isNotEmpty()) item(key = "s$idx:${section.title}") {
                        val songs = section.items.filterIsInstance<MediaEntry.Song>().map { it.track }
                        ShelfHeader(t(section.title), source = section.source)
                        if (section.layout == SectionLayout.QUICK_PICKS && songs.size >= 2) {
                            GroupedGrid(songs.take(8)) { i -> play(songs, i, t(section.title)) }
                        } else Shelf(section.items) { i ->
                            val e = section.items[i]
                            if (e is MediaEntry.Song) play(songs, songs.indexOfFirst { it.key == e.track.key }.coerceAtLeast(0), t(section.title))
                        }
                    }
                }
            }
            if (library.history.isNotEmpty() && "again" !in hid) item(key = "again") {
                val again = library.history.take(20).map { it.track }
                ShelfHeader(t("Listen again"))
                Shelf(again.map { MediaEntry.Song(it) }) { i -> play(again, i, t("Listen again")) }
            }
            if (errors.isNotEmpty() && sections != null && !(sections.isEmpty() && library.history.isEmpty())) item(key = "errors") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    errors.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
                    TextButton(onClick = onRefresh) { Text(t("Retry")) }
                }
            }
            item(key = "end") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun greeting(): String {
    val hour = remember { app.nocturne.currentHour() }
    return when (hour) {
        in 5..11 -> t("Good morning")
        in 12..17 -> t("Good afternoon")
        in 18..22 -> t("Good evening")
        else -> t("Good night")
    }
}

// Same smart mixes as the Material home (StatsScreen.SmartMixes).
@Composable
private fun rememberMixes(): List<Mix> {
    val graph = AppGraph.instance
    val library by graph.library.state.collectAsState()
    val month = nowMillis() - 30L * 86_400_000L
    val onRepeat = remember(library.plays.size) {
        library.plays.filter { it.t >= month }.groupingBy { it.k }.eachCount().entries
            .sortedByDescending { it.value }.filter { it.value >= 2 }.take(40).mapNotNull { graph.library.trackFor(it.key) }
    }
    val forgotten = remember(library.history.size) {
        library.history.filter { it.playedAt < month && (library.playCounts[it.track.key] ?: 0) >= 3 }
            .sortedByDescending { library.playCounts[it.track.key] ?: 0 }.take(40).map { it.track }
    }
    val likedMix = remember(library.liked.size) { library.liked.shuffled().take(50) }
    val night = remember(library.history.size, library.history.firstOrNull()?.playedAt) {
        val off = app.nocturne.ui.screens.tzOffsetMin()
        library.history.filter { val h = app.nocturne.ui.screens.localHour(it.playedAt, off); h >= 21 || h <= 4 }.map { it.track }.distinctBy { it.key }.take(40)
    }
    val k = t("Your mixes")
    val daily by graph.dailyMixes.state.collectAsState()
    LaunchedEffect(Unit) { graph.dailyMixes.refresh() }
    return daily.map { Mix(it.title, it.artists.joinToString(", "), it.tracks) } + listOfNotNull(
        Mix(t("On repeat"), k, onRepeat).takeIf { onRepeat.size >= 4 },
        Mix(t("Long time no listen"), k, forgotten).takeIf { forgotten.size >= 4 },
        Mix(t("Liked mix"), k, likedMix).takeIf { likedMix.size >= 4 },
        Mix(t("Late night"), k, night).takeIf { night.size >= 6 },
    )
}

/** The same mix carousel for every design. */
@Composable
fun SharedMixCarousel(mixes: List<Pair<String, List<Track>>>, onPlay: (List<Track>, String) -> Unit) {
    if (mixes.isEmpty()) return
    val k = t("Your mixes")
    val list = mixes.map { (title, tracks) -> Mix(t(title), k, tracks) }
    MixCarousel(list) { m -> onPlay(m.tracks, m.title) }
}

@Composable
private fun MixCarousel(mixes: List<Mix>, onPlay: (Mix) -> Unit) {
    val deck = app.nocturne.AppGraph.instance.settings.state.collectAsState().value.mixDeck
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth > 760.dp
        if (wide && !deck) Box(Modifier.padding(top = 14.dp)) {
            // plain row of fixed cards
            val rowState = rememberLazyListState()
            LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(mixes.size, key = { i -> mixes[i].title + "#" + i }) { i -> Box(Modifier.width(420.dp).height(196.dp)) { MixCard(mixes[i], onPlay) } }
            }
            EdgeArrows(rowState)
        } else if (wide) MixDeck(mixes, onPlay, cardW = 380.dp, cardH = 300.dp, overlap = 110.dp, turn = 42f)
        else if (deck) MixDeck(mixes, onPlay, cardW = 230.dp, cardH = 300.dp, overlap = 34.dp, turn = 38f)
        else MixDeck(mixes, onPlay, cardW = maxWidth - 40.dp, cardH = 196.dp, overlap = (-10).dp, turn = 0f)
    }
}

// cover-flow deck: the middle card faces you, neighbours turn away and shrink; turn = 0 is a flat pager
// PC: the wheel over the deck flips mixes (one per notch); past the first/last one, or started elsewhere, it scrolls the page
private fun Modifier.wheelPages(pager: androidx.compose.foundation.pager.PagerState): Modifier = pointerInput(pager) {
    val own = LongArray(1) { -1L }
    var acc = 0f
    coroutineScope {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type != androidx.compose.ui.input.pointer.PointerEventType.Scroll) continue
                val c = e.changes.firstOrNull() ?: continue
                val d = c.scrollDelta.y + c.scrollDelta.x
                if (d == 0f || !app.nocturne.ui.WheelGuard.owns(e, own)) continue
                val dir = if (d > 0) 1 else -1
                val target = pager.currentPage + dir
                if (target !in 0 until pager.pageCount) { acc = 0f; continue }
                c.consume()
                acc += d
                if (kotlin.math.abs(acc) >= 1f && !pager.isScrollInProgress) {
                    acc = 0f
                    launch { pager.animateScrollToPage(target) }
                }
            }
        }
    }
}

@Composable
private fun MixDeck(mixes: List<Mix>, onPlay: (Mix) -> Unit, cardW: androidx.compose.ui.unit.Dp, cardH: androidx.compose.ui.unit.Dp, overlap: androidx.compose.ui.unit.Dp, turn: Float) {
    val pager = rememberPagerState(pageCount = { mixes.size })
    // the pager reads its page count and keys at different moments: a list that just shrank must not crash it
    val keys = remember(mixes) { mixes.map { it.title }.let { t -> t.mapIndexed { i, k -> if (t.indexOf(k) == i) k else "$k#$i" } } }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val desktop = app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        val side = ((maxWidth - cardW) / 2).coerceAtLeast(0.dp)
        Column {
            Box {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth().height(cardH).then(if (desktop) Modifier.wheelPages(pager) else Modifier),
                    contentPadding = PaddingValues(horizontal = side),
                    pageSpacing = -overlap,
                    beyondViewportPageCount = 2,
                    key = { keys.getOrNull(it) ?: "late#$it" },
                ) { page ->
                    Box(
                        Modifier.fillMaxSize()
                            .zIndex(-kotlin.math.abs((pager.currentPage - page) + pager.currentPageOffsetFraction))
                            .graphicsLayer {
                                if (turn == 0f) return@graphicsLayer
                                val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
                                val a = kotlin.math.abs(off).coerceAtMost(1.6f)
                                rotationY = off.coerceIn(-1.3f, 1.3f) * turn
                                cameraDistance = 14f * density
                                val k = 1f - 0.14f * a
                                scaleX = k; scaleY = k
                                alpha = 1f - 0.3f * a
                            },
                    ) {
                        mixes.getOrNull(page)?.let { MixCard(it, onPlay) }
                        // a side card first comes to the middle
                        if (page != pager.currentPage) Box(
                            Modifier.matchParentSize().combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                scope.launch { pager.animateScrollToPage(page) }
                            },
                        )
                    }
                }
                if (desktop && mixes.size > 1) {
                    GlassCircle(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, t("Back"), {
                        scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }
                    }, size = 40.dp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
                    GlassCircle(Icons.AutoMirrored.Rounded.KeyboardArrowRight, t("Forward"), {
                        scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(mixes.lastIndex)) }
                    }, size = 40.dp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
                }
            }
            if (mixes.size > 1) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
                val cs = MaterialTheme.colorScheme
                mixes.indices.forEach { i ->
                    val on = pager.currentPage == i
                    val w by animateDpAsState(if (on) 18.dp else 6.dp, spring(dampingRatio = 0.7f, stiffness = 500f), label = "dot")
                    Box(Modifier.padding(horizontal = 3.dp).size(w, 6.dp).clip(CircleShape).background(if (on) cs.onSurface else cs.onSurface.copy(alpha = 0.25f)))
                }
            }
        }
    }
}

@Composable
private fun MixCard(mix: Mix, onPlay: (Mix) -> Unit) {
    val src = remember { MutableInteractionSource() }
    val press = pressAmount(src)
    val shape = RoundedCornerShape(26.dp)
    val arts = remember(mix.tracks) { mix.tracks.mapNotNull { it.artworkUrl }.distinct().take(4) }
    val artists = remember(mix.tracks) { mix.tracks.flatMap { it.artists.map { a -> a.name } }.distinct().take(3).joinToString(", ") }
    Box(
        Modifier.fillMaxSize()
            .combinedClickable(interactionSource = src, indication = null, role = Role.Button, onClick = {
                app.nocturne.AppGraph.instance.navigator.push(app.nocturne.ui.Screen.Tracks(mix.title, artists, mix.tracks))
            })
            .graphicsLayer { val s = 1f - 0.03f * press.value; scaleX = s; scaleY = s }
            .clip(shape),
    ) {
        if (arts.size >= 4) Row(Modifier.fillMaxSize()) {
            arts.chunked(2).forEach { pair ->
                Column(Modifier.weight(1f).fillMaxSize()) { pair.forEach { Artwork(it, Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(0.dp)) } }
            }
        } else Artwork(arts.firstOrNull(), Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        // Scrim keeps the white text readable on any artwork.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
        Text(
            mix.kicker.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp),
            color = Color.White,
            modifier = Modifier.padding(12.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 10.dp, vertical = 6.dp),
        )
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(mix.title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) 24.sp else 20.sp, lineHeight = 24.sp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (artists.isNotBlank()) Text(artists, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            GlassCircle(Icons.Rounded.PlayArrow, t("Play"), { onPlay(mix) }, size = 46.dp, tint = Color.Black.copy(alpha = 0.22f), iconTint = Color.White)
        }
    }
}

@Composable
private fun ShelfHeader(title: String, source: Source? = null, chevron: Boolean = false, open: Boolean = false, onClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val rot by animateFloatAsState(if (open) 90f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "chev")
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp)
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (source != null) { SourceBadge(source, size = 18.dp); Spacer(Modifier.width(8.dp)) }
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold), color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (chevron) Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
            Modifier.padding(start = 2.dp).size(22.dp).graphicsLayer { rotationZ = rot }, tint = cs.onSurface.copy(alpha = 0.38f),
        )
    }
}

// Grouped containers of 4 rows paged sideways; the next one peeks at the edge.
@Composable
private fun GroupedGrid(tracks: List<Track>, title: String? = null, onPlay: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pages = tracks.indices.chunked(4)
    val state = rememberLazyListState()
    val panel = groupPanel()
    if (title != null) Box(Modifier.fillMaxWidth()) {
        ShelfHeader(title)
        if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP && pages.size > 1)
            app.nocturne.ui.components.PagerArrows(state, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 8.dp))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val pageW = (if (pages.size > 1) maxWidth - 16.dp - 56.dp else maxWidth - 32.dp).coerceAtMost(460.dp)
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(pages.size) { p ->
                Column(Modifier.width(pageW).then(panel).padding(vertical = 4.dp)) {
                    pages[p].forEach { i -> GridCell(tracks[i], Modifier.fillMaxWidth().demo("rec" + i.toString().padStart(2, '0')) { onPlay(i) }) { onPlay(i) } }
                }
            }
        }
    }
}

// Aurora (Windows): a barely-there pane with a hairline rim so the glow shows through.
@Composable
private fun groupPanel(): Modifier {
    val shape = RoundedCornerShape(22.dp)
    if (app.nocturne.ui.kit.LocalDesignStyle.current != app.nocturne.data.DesignStyle.WINDOWS)
        return Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow)
    val dark = app.nocturne.ui.theme.LocalDarkTheme.current
    return Modifier.clip(shape)
        .background(if (dark) Color.White.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.35f))
        .border(1.dp, if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f), shape)
}

@Composable
private fun GridCell(track: Track, modifier: Modifier, onClick: () -> Unit) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    val player by graph.player.state.collectAsState()
    val menu = LocalTrackMenu.current
    val cs = MaterialTheme.colorScheme
    val current = player.current?.key == track.key
    val src = remember { MutableInteractionSource() }
    val press = pressAmount(src)
    val hl = cs.onSurface.copy(alpha = 0.08f)
    Row(
        modifier.height(60.dp)
            .drawBehind { if (press.value > 0f) drawRect(hl, alpha = press.value.coerceIn(0f, 1f)) }
            .onRightClick { menu(track, TrackMenuContext()) }
            .combinedClickable(interactionSource = src, indication = null, onLongClick = { menu(track, TrackMenuContext()) }, onClick = onClick)
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp)) {
            Artwork(track.artworkUrl, Modifier.fillMaxSize(), RoundedCornerShape(8.dp))
            if (current) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                EqBars(player.isPlaying, Modifier.size(18.dp), Color.White)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = if (current) cs.primary else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (settings.showSourceBadges) { SourceBadge(track.source, size = 11.dp); Spacer(Modifier.width(5.dp)) }
                Text(track.artistNames, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// Horizontal shelf of 122dp cards (songs, albums, playlists, artists).
@Composable
private fun Shelf(entries: List<MediaEntry>, onPlay: (Int) -> Unit) {
    val nav = AppGraph.instance.navigator
    Box {
        val rowState = rememberLazyListState()
        LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries.size) { i ->
                when (val e = entries[i]) {
                    is MediaEntry.Song -> ShelfCard(e.track.title, e.track.artistNames, track = e.track, onClick = { onPlay(i) }) {
                        Artwork(e.track.artworkUrl, Modifier.fillMaxSize(), RoundedCornerShape(14.dp))
                    }
                    is MediaEntry.Collection -> {
                        val artist = e.ref.type == CollectionType.ARTIST
                        val shape = if (artist) CircleShape else RoundedCornerShape(14.dp)
                        ShelfCard(e.ref.displayTitle(), e.ref.subtitle, centered = artist, onClick = { nav.push(Screen.Collection(e.ref)) }) {
                            CollectionArtwork(e.ref, Modifier.fillMaxSize(), shape)
                        }
                    }
                }
            }
        }
        EdgeArrows(rowState)
    }
}

@Composable
private fun ShelfCard(title: String, subtitle: String?, track: Track? = null, centered: Boolean = false, onClick: () -> Unit, art: @Composable () -> Unit) {
    val menu = LocalTrackMenu.current
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val press = pressAmount(src)
    Column(
        Modifier.width(122.dp)
            .then(if (track != null) Modifier.onRightClick { menu(track, TrackMenuContext()) } else Modifier)
            .combinedClickable(
                interactionSource = src, indication = null, onClick = onClick,
                onLongClick = if (track != null) ({ menu(track, TrackMenuContext()) }) else null,
            )
            .graphicsLayer { val s = 1f - 0.05f * press.value; scaleX = s; scaleY = s },
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(Modifier.size(122.dp)) { art() }
        Text(title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
