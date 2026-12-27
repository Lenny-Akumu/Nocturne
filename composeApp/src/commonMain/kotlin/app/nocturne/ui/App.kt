package app.nocturne.ui

import com.kyant.backdrop.backdrops.layerBackdrop
import app.nocturne.data.hiddenAudio
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import app.nocturne.ui.kit.materialLike

import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import app.nocturne.i18n.t
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import app.nocturne.ui.kit.Snackbar
import androidx.compose.material3.Text
import app.nocturne.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.ui.components.TrackMenuHost
import app.nocturne.ui.player.FullPlayer
import app.nocturne.ui.player.MiniPlayer
import app.nocturne.ui.screens.CollectionScreen
import app.nocturne.ui.screens.HomeScreen
import app.nocturne.ui.screens.LibraryScreen
import app.nocturne.ui.screens.SearchScreen
import app.nocturne.ui.screens.SettingsPage
import app.nocturne.ui.screens.SettingsScreen
import app.nocturne.ui.kit.LocalDesignStyle
import app.nocturne.ui.theme.LocalBackdrop
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.drawBehind
import app.nocturne.ui.theme.NocturneTheme

@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

expect val supportsWebLogin: Boolean

@Composable
expect fun WebLoginDialog(
    title: String,
    url: String,
    cookieUrls: List<String>,
    cookieKey: String,
    desktopMode: Boolean,
    onCookies: (String) -> Unit,
    onDismiss: () -> Unit,
)

expect fun clearWebLogins()

/**
 * SoundCloud's sign-in opens in an embedded frame from secure.soundcloud.com, which in-app browsers
 * block (third-party cookies, no popups). Opening that frame as the page itself makes it work.
 */
internal const val LIFT_LOGIN_FRAME = """(function(){if(window.__nct)return;window.__nct=1;setInterval(function(){if(location.hostname.indexOf('secure.soundcloud.com')>=0||location.hostname.indexOf('api-auth.soundcloud.com')>=0)return;var f=document.querySelector('iframe[src*="secure.soundcloud.com"],iframe[src*="api-auth.soundcloud.com"]');if(f&&f.src){location.href=f.src;}},600);})();"""

@Composable
expect fun PairingCard()

internal data class Tab(val screen: Screen, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val baseTabs = listOf(
    Tab(Screen.Home, "Home", Icons.Outlined.Home, Icons.Rounded.Home),
    Tab(Screen.Search, "Search", Icons.Outlined.Search, Icons.Rounded.Search),
    Tab(Screen.Library, "Library", Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
)

private val extraTabs = listOf(
    Tab(Screen.Podcasts, "Podcasts", Icons.Rounded.Podcasts, Icons.Rounded.Podcasts),
    Tab(Screen.Radio, "Radio", Icons.Rounded.Radio, Icons.Rounded.Radio),
)

/** The user's menu order and hidden items, mirrored from Settings so every bar recomposes on change. */
object NavPrefs {
    var order by androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())
    var hidden by androidx.compose.runtime.mutableStateOf<Set<String>>(emptySet())

    fun key(s: Screen) = s.toString()

    /** Home can't be taken out: it's where the app opens. */
    fun <T> arrange(items: List<T>, screen: (T) -> Screen): List<T> {
        val o = order
        return items.filter { screen(it) == Screen.Home || key(screen(it)) !in hidden }
            .sortedBy { o.indexOf(key(screen(it))).let { i -> if (i < 0) 100 + items.indexOf(it) else i } }
    }

    /** Everything the menu can hold here, in the user's order (hidden ones included), for the settings list. */
    val all: List<Screen> get() {
        val base = (baseTabs + if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) extraTabs else emptyList()).map { it.screen }
        return base.sortedBy { order.indexOf(key(it)).let { i -> if (i < 0) 100 + base.indexOf(it) else i } }
    }

    fun label(s: Screen) = (baseTabs + extraTabs).firstOrNull { it.screen == s }?.label ?: s.toString()
    fun icon(s: Screen) = (baseTabs + extraTabs).firstOrNull { it.screen == s }?.selectedIcon
}

internal val tabs: List<Tab> get() = NavPrefs.arrange(baseTabs) { it.screen }

/** Desktop side menus also carry podcasts and radio. */
internal val sideTabs: List<Tab> get() = if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) NavPrefs.arrange(baseTabs + extraTabs) { it.screen } else tabs

internal val settingsTab = Tab(Screen.Settings, "Settings", Icons.Outlined.Settings, Icons.Rounded.Settings)

/** Desktop without a system title bar: the app draws its own caption strip on top. */
object WindowChrome {
    var bar: (@Composable () -> Unit)? by androidx.compose.runtime.mutableStateOf(null)
    val height = 34.dp
    /** Desktop: what happened when the window effect was applied (shown in Settings). */
    var effectStatus: String? by androidx.compose.runtime.mutableStateOf(null)
}

@Composable
fun App(backdrop: Boolean = false) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    androidx.compose.runtime.SideEffect { NavPrefs.order = settings.navOrder; NavPrefs.hidden = settings.navHidden + settings.hiddenAudio }
    val wallpaper by app.nocturne.data.AppBackground.state.collectAsState()
    // a custom background makes the chrome translucent the same way a window backdrop does
    val songSeed = app.nocturne.ui.style.material.rememberMaterialSeed(settings)
    val materialApp = settings.designStyle == app.nocturne.data.DesignStyle.MATERIAL
    NocturneTheme(settings, seedOverride = songSeed.takeIf { materialApp }, songAccent = songSeed.takeUnless { materialApp }, backdrop = backdrop || wallpaper != null) {
        app.nocturne.ui.screens.ErrorReportHost()
        ConfirmHost()
        BoxWithConstraints(Modifier.fillMaxSize().wheelRoot()) {
            if (maxHeight.value > 0f) BackgroundAspect.value = maxWidth.value / maxHeight.value
            val wallLayer = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
            val glassWall = wallpaper != null && settings.designStyle == app.nocturne.data.DesignStyle.GLASS && !settings.lite
            wallpaper?.let { bytes ->
                Box(Modifier.fillMaxSize().then(if (glassWall) Modifier.layerBackdrop(wallLayer) else Modifier).background(MaterialTheme.colorScheme.background)) {
                    val crop by app.nocturne.data.AppBackground.crop.collectAsState()
                    AnimatedImage(
                        // full-window blur is redone on every frame anything moves; lite drops it
                        bytes, Modifier.fillMaxSize().then(if (settings.backgroundBlur > 0.5f && !settings.lite) Modifier.blur(settings.backgroundBlur.dp) else Modifier),
                        zoom = crop.zoom, focusX = crop.x, focusY = crop.y,
                    )
                    // dim enough for text and buttons on top to stay readable, a bit more toward the bottom
                    val bg = MaterialTheme.colorScheme.background
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(bg.copy(alpha = 0.5f), bg.copy(alpha = 0.62f), bg.copy(alpha = 0.68f)))))
                }
            }
            val base = androidx.compose.ui.platform.LocalDensity.current
            val landscapePhone = app.nocturne.platformKind != app.nocturne.PlatformKind.DESKTOP && maxHeight < 480.dp && maxWidth > maxHeight
            val k = settings.uiScale.coerceIn(0.5f, 2f) * if (landscapePhone) 0.82f else 1f
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * k, base.fontScale),
            ) {
                // Root haze state so any overlay can blur the content (Liquid Glass only).
                val haze = remember { dev.chrisbanes.haze.HazeState() }
                val lensLayer = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
                CompositionLocalProvider(
                    LocalGlass provides haze.takeIf { settings.designStyle == app.nocturne.data.DesignStyle.GLASS },
                    LocalGlassWall provides wallLayer.takeIf { glassWall },
                    LocalGlassLayer provides lensLayer.takeIf { settings.designStyle == app.nocturne.data.DesignStyle.GLASS },
                ) {
                    // phones/tablets with a keyboard: the root holds focus so player keys always arrive
                    val keyFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                    if (app.nocturne.platformKind != app.nocturne.PlatformKind.DESKTOP) androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
                    val tilt = rememberSixSevenTilt()
                    Box(
                        Modifier.fillMaxSize().graphicsLayer { rotationZ = tilt; val k = 1f - kotlin.math.abs(tilt) * 0.012f; scaleX = k; scaleY = k }.then(
                            if (app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP) Modifier
                            else Modifier.focusRequester(keyFocus).focusable().onKeyEvent { handleAppKey(it) },
                        ),
                    ) {
                        TrackMenuHost { AppScaffold() }
                        MandatoryUpdate()
                        // window buttons float over the content, like a Windows 11 app
                        WindowChrome.bar?.invoke()
                        UpdateBanner(Modifier.align(Alignment.TopCenter))
                        WhatsNewDialog()
                        Onboarding()
                        StartupIntro()
                        if (Demo.flash) Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White))
                        // Opened by a nocturne://join link.
                        val partySheet by graph.party.sheet.collectAsState()
                        if (partySheet) app.nocturne.ui.player.ConnectSheet(onDismiss = { graph.party.sheet.value = false }, onCarMode = { graph.navigator.playerExpanded = true })
                        PairLinkDialog()
                        app.nocturne.ui.components.RecognizeHost()
                    }
                }
            }
        }
    }
}

@Composable
private fun AppScaffold() {
    val graph = AppGraph.instance
    val nav = graph.navigator
    val player by graph.player.state.collectAsState()
    val backdrop = LocalBackdrop.current
    val bg = if (backdrop) Color.Transparent else MaterialTheme.colorScheme.background

    PlatformBackHandler(enabled = nav.canGoBack) { nav.back() }

    val aurora = LocalDesignStyle.current == app.nocturne.data.DesignStyle.WINDOWS
    BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
        if (app.nocturne.ui.christian.Christian.active && !backdrop) app.nocturne.ui.christian.ChristianBackdrop(Modifier.fillMaxSize())
        else if (aurora && !backdrop) AuroraGlow(Modifier.fillMaxSize())
        val styledStyle = LocalDesignStyle.current.takeIf { it == app.nocturne.data.DesignStyle.LINUX || it == app.nocturne.data.DesignStyle.ARCH || it == app.nocturne.data.DesignStyle.TERMINAL }
        if (styledStyle == app.nocturne.data.DesignStyle.LINUX && !backdrop) LinuxWallpaper(Modifier.fillMaxSize())
        // desktop without a title bar: the top strip drags the window, keep content clear of it
        val caption = if (WindowChrome.bar != null) WindowChrome.height else 0.dp
        val wide = maxWidth >= 720.dp
        val hasPlayer = player.current != null
        // small windows keep the slim menu so the content and player keep their room
        val sideWide = AppGraph.instance.settings.state.collectAsState().value.sideMenuWide && maxWidth >= 1000.dp
        val roomy = maxWidth >= 1000.dp
        androidx.compose.runtime.SideEffect { SideMenu.canWide = roomy }
        if (wide && LocalDesignStyle.current == app.nocturne.data.DesignStyle.ARCH) {
            ArchShell(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption, onExpand = { nav.playerExpanded = true })
        } else if (wide && LocalDesignStyle.current == app.nocturne.data.DesignStyle.TERMINAL) {
            TerminalShell(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption, onExpand = { nav.playerExpanded = true })
        } else if (wide && LocalDesignStyle.current == app.nocturne.data.DesignStyle.LINUX) {
            LinuxShell(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption, onExpand = { nav.playerExpanded = true })
        } else if (wide && aurora) {
            GlassSource(Modifier.fillMaxSize()) { Row(Modifier.fillMaxSize()) {
                val dockTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + if (caption > 0.dp) caption + 2.dp else 12.dp
                SideSwitch(sideWide) { w -> AuroraDock(nav, w, top = dockTop) }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    ScreenHost(PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption + 8.dp, bottom = if (hasPlayer) 112.dp else 16.dp))
                }
            } }
            val dockW by androidx.compose.animation.core.animateDpAsState(SideMenu.width(app.nocturne.data.DesignStyle.WINDOWS, sideWide), androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "dockW")
            AuroraIsland(onExpand = { nav.playerExpanded = true }, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = dockW, end = 12.dp, bottom = 12.dp))
            RemoteStrip(Modifier.align(Alignment.BottomCenter).padding(start = dockW, bottom = 12.dp).navigationBarsPadding().widthIn(max = 560.dp))
        } else if (wide) {
            GlassSource(Modifier.fillMaxSize()) { Row(Modifier.fillMaxSize()) {
                val sideTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption
                val sideStyle = LocalDesignStyle.current
                SideSwitch(sideWide) { w ->
                    when (sideStyle) {
                        app.nocturne.data.DesignStyle.GLASS -> GlassSide(nav, w, sideTop)
                        app.nocturne.data.DesignStyle.PIXEL -> PixelSide(nav, w, sideTop, backdrop)
                        else -> MaterialSide(nav, w, sideTop, backdrop)
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val pad = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption + 8.dp, bottom = if (hasPlayer) 100.dp else 16.dp)
                    ScreenHost(pad)
                }
            } }
            val sideW by androidx.compose.animation.core.animateDpAsState(SideMenu.width(LocalDesignStyle.current, sideWide), androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "sideW")
            MiniPlayer(onExpand = { nav.playerExpanded = true }, wide = true, modifier = Modifier.align(Alignment.BottomCenter).padding(start = sideW).navigationBarsPadding())
            // Only while nothing plays here, so it never overlaps the mini player.
            RemoteStrip(Modifier.align(Alignment.BottomCenter).padding(start = sideW, bottom = 12.dp).navigationBarsPadding().widthIn(max = 560.dp))
        } else {
            val glass = LocalGlass.current != null
            val bottomPad = if (styledStyle != null) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + styledBarHeight(hasPlayer)
                else if (glass) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + (if (hasPlayer) 146.dp else 82.dp)
                else if (aurora) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + (if (hasPlayer) 168.dp else 90.dp)
                else if (hasPlayer) 160.dp else 90.dp
            // Glass: observe scrolling so the tab bar minimizes / expands (iOS 26).
            GlassSource(Modifier.fillMaxSize().then(if (glass) Modifier.nestedScroll(app.nocturne.ui.style.glass.GlassChrome.scroll) else Modifier)) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        ScreenHost(PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + caption, bottom = bottomPad))
                    }
                }
            }
            if (styledStyle != null) {
                StyledPhoneBar(styledStyle, onExpand = { nav.playerExpanded = true }, modifier = Modifier.align(Alignment.BottomCenter))
            } else if (glass) {
                app.nocturne.ui.style.glass.GlassInlineBar(Modifier.align(Alignment.TopCenter))
                app.nocturne.ui.style.glass.GlassBottomBar(nav, onExpand = { nav.playerExpanded = true }, modifier = Modifier.align(Alignment.BottomCenter))
            } else if (aurora) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()) {
                RemoteStrip()
                AuroraPhoneBar(nav, onExpand = { nav.playerExpanded = true })
            } else Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                RemoteStrip()
                MiniPlayer(onExpand = { nav.playerExpanded = true }, wide = false, modifier = Modifier.demo("mini") { nav.playerExpanded = true })
                if (LocalDesignStyle.current.materialLike) app.nocturne.ui.style.material.MaterialNavBar(nav)
                else NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (backdrop) 0.7f else 0.97f)) {
                    tabs.forEach { tab ->
                        val selected = nav.currentTab == tab.screen
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.selectTab(tab.screen) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, tab.label) },
                            label = { Text(t(tab.label)) },
                        )
                    }
                }
            }
        }

        val undo by graph.undoAction.collectAsState()
        player.error?.let { msg ->
            Snackbar(
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
                action = {
                    // the slot's color (inversePrimary on Material's dark snackbar), not the button's primary
                    val ac = androidx.compose.material3.LocalContentColor.current
                    if (undo?.first == msg) TextButton(onClick = graph::runUndo) { Text(t("Undo"), color = ac) }
                    else TextButton(onClick = graph.player::dismissError) { Text(t("OK"), color = ac) }
                },
            ) { Text(msg, maxLines = 2) }
        }

        AnimatedVisibility(
            visible = nav.playerExpanded && hasPlayer,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            // Own glass layer above the screens, so sheets opened from the player blur the player.
            GlassSource(Modifier.fillMaxSize(), zIndex = 1f) { FullPlayer(onCollapse = { nav.playerExpanded = false }) }
        }
    }
}

@Composable
private fun RailItem(tab: Tab, nav: Navigator) {
    val selected = nav.currentTab == tab.screen
    if (LocalDesignStyle.current == app.nocturne.data.DesignStyle.WINDOWS) {
        // Fluent NavigationView item: subtle fill on hover/selection, 3dp accent pill on the left.
        val cs = MaterialTheme.colorScheme
        val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val hovered by src.collectIsHoveredAsState()
        val dark = app.nocturne.ui.theme.LocalDarkTheme.current
        val fill = when {
            selected || hovered -> if (dark) Color.White.copy(alpha = if (selected) 0.061f else 0.042f) else Color.Black.copy(alpha = if (selected) 0.037f else 0.024f)
            else -> Color.Transparent
        }
        val pill by androidx.compose.animation.core.animateDpAsState(if (selected) 16.dp else 0.dp, label = "pill")
        val accent = cs.primary
        Box(
            Modifier.padding(vertical = 4.dp).size(56.dp, 40.dp).clip(pxRound(4.dp)).background(fill)
                .drawBehind {
                    if (pill > 0.dp) {
                        val w = 3.dp.toPx()
                        val h = pill.toPx()
                        drawRoundRect(accent, androidx.compose.ui.geometry.Offset(0f, (size.height - h) / 2), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w / 2))
                    }
                }
                .hoverable(src)
                .clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (selected) tab.selectedIcon else tab.icon, tab.label, Modifier.size(20.dp), tint = cs.onSurface)
        }
        return
    }
    NavigationRailItem(
        selected = selected,
        onClick = { nav.selectTab(tab.screen) },
        icon = { Icon(if (selected) tab.selectedIcon else tab.icon, tab.label) },
        alwaysShowLabel = false,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
internal fun ScreenHost(padding: PaddingValues) {
    val nav = AppGraph.instance.navigator
    val calm = lightEffects()
    // Each back-stack entry keeps its saved state (scroll, folds) while it can still be returned to.
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val live = nav.liveIds
    val known = remember { mutableSetOf<Long>() }
    androidx.compose.runtime.LaunchedEffect(live) {
        (known - live).forEach(saved::removeState)
        known.clear(); known += live
    }
    AnimatedContent(
        targetState = nav.currentEntry,
        transitionSpec = {
            val ease = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
            val move = nav.lastMove
            when {
                calm -> fadeIn(androidx.compose.animation.core.tween(140)) togetherWith fadeOut(androidx.compose.animation.core.tween(90))
                // deeper: the new page slides in a little from the right, the old one drifts left and fades
                move != 0 -> (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(320, easing = ease)) { w -> move * w / 10 } +
                    fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 40))) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(320, easing = ease)) { w -> -move * w / 18 } +
                        fadeOut(androidx.compose.animation.core.tween(150)))
                // tabs: a soft zoom-through
                else -> (fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 60)) +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(280, easing = ease), initialScale = 0.97f)) togetherWith
                    fadeOut(androidx.compose.animation.core.tween(110))
            }
        },
        label = "screen",
    ) { entry ->
        val screen = entry.screen
        saved.SaveableStateProvider(entry.id) {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val isTab = screen == Screen.Home || screen == Screen.Search || screen == Screen.Library || screen == Screen.Podcasts || screen == Screen.Radio
            // Material home has its own search bar on top.
            val ownTop = screen == Screen.Home && LocalDesignStyle.current.materialLike
            // Glass: home brings its own scrolling large title; other tabs get a large title header.
            val glassStyle = LocalDesignStyle.current == app.nocturne.data.DesignStyle.GLASS
            val inner = if (isTab && glassStyle) {
                if (screen != Screen.Home) app.nocturne.ui.style.glass.GlassLargeTitle(when (screen) { Screen.Search -> "Search"; Screen.Podcasts -> "Podcasts"; Screen.Radio -> "Radio"; else -> "Library" }, padding) { nav.push(Screen.Profile) }
                if (screen == Screen.Home) padding else PaddingValues(bottom = padding.calculateBottomPadding())
            } else if (isTab && !ownTop) {
                TopBar(padding)
                PaddingValues(bottom = padding.calculateBottomPadding())
            } else padding
            Box(Modifier.weight(1f)) {
                when (screen) {
                    Screen.Home -> HomeScreen(inner)
                    Screen.Search -> SearchScreen(inner)
                    Screen.Library -> LibraryScreen(inner)
                    Screen.Settings -> SettingsScreen(inner)
                    Screen.Profile -> app.nocturne.ui.screens.ProfileScreen(inner)
                    Screen.Podcasts -> app.nocturne.ui.screens.PodcastsView(inner)
                    Screen.Radio -> app.nocturne.ui.screens.RadioView(inner)
                    is Screen.Collection -> CollectionScreen(screen.ref, inner)
                    is Screen.SettingsPage -> SettingsPage(screen.page, inner)
                    Screen.Recaps -> app.nocturne.ui.screens.RecapsScreen(inner)
                    Screen.History -> app.nocturne.ui.screens.HistoryScreen(inner)
                    is Screen.Recap -> app.nocturne.ui.screens.RecapScreen(screen.id, inner)
                    is Screen.Tracks -> app.nocturne.ui.screens.TracksScreen(screen, inner)
                    Screen.VibePad -> app.nocturne.ui.screens.VibePadScreen(inner)
                    Screen.Friends -> app.nocturne.ui.screens.FriendsScreen(inner)
                    Screen.Chats -> app.nocturne.ui.screens.ChatsScreen(inner)
                    is Screen.Chat -> app.nocturne.ui.screens.ChatScreen(screen.friendId, inner)
                    is Screen.MusicDna -> app.nocturne.ui.screens.MusicDnaScreen(screen.friendId, inner)
                }
            }
        }
        if (screen == Screen.Home) SeasonalLayer(Modifier.fillMaxWidth())
        }
        }
    }
}

@Composable
private fun TopBar(padding: PaddingValues) {
    val nav = AppGraph.instance.navigator
    androidx.compose.foundation.layout.BoxWithConstraints {
    // wide layout already shows the logo on the rail
    val showLogo = maxWidth < 720.dp
    Row(
        Modifier.fillMaxWidth().padding(top = padding.calculateTopPadding()).padding(start = 18.dp, end = 6.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clip(pxRound(10.dp)).clickable { LogoTaps.tap() }.padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showLogo) {
                    NocturneLogo(Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(t("Nocturne"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        app.nocturne.ui.screens.HistoryButton()
        app.nocturne.ui.screens.UnreadChatsButton()
        IconButton(onClick = { nav.push(Screen.Profile) }) { app.nocturne.ui.screens.RequestDot { app.nocturne.ui.components.ProfileAvatar(30.dp) } }
        IconButton(onClick = { nav.push(Screen.Settings) }) { Icon(Icons.Rounded.Settings, "Settings") }
    }
    }
}
