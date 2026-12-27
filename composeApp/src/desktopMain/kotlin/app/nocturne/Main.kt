package app.nocturne

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.debounce
import app.nocturne.player.VlcAudioEngine
import app.nocturne.ui.App
import app.nocturne.ui.lite
import app.nocturne.ui.theme.isDark
import java.io.File
import kotlin.system.exitProcess
import kotlin.math.roundToInt

private fun dataDir(): File {
    val appData = System.getenv("APPDATA")
    return if (isWindows && appData != null) File(appData, "Nocturne") else File(System.getProperty("user.home"), ".nocturne")
}

private fun reportCrash(t: Throwable) {
    runCatching { app.nocturne.data.Errors.crashed(t) }
    val log = File(AppDirs.root, "crash.log")
    runCatching { log.appendText("${java.time.LocalDateTime.now()} Nocturne ${BuildInfo.VERSION}\n${t.stackTraceToString()}\n\n") }
    runCatching {
        javax.swing.JOptionPane.showMessageDialog(
            null,
            "Nocturne hit an error and has to close:\n$t\n\nDetails were saved to:\n${log.absolutePath}",
            "Nocturne",
            javax.swing.JOptionPane.ERROR_MESSAGE,
        )
    }
}

private fun smokeTest(output: File) {
    fun log(line: String) = output.appendText(line + "\n")
    output.writeText("Nocturne ${BuildInfo.VERSION}\n")
    Thread {
        Thread.sleep(90_000)
        log("TIMEOUT")
        Runtime.getRuntime().halt(2)
    }.apply { isDaemon = true }.start()
    val ok = runCatching {
        org.jetbrains.skia.Surface.makeRasterN32Premul(16, 16).close()
        log("skia ok")
        // a library built for a newer Java only fails once its classes load
        Class.forName("com.kyant.backdrop.backdrops.LayerBackdropKt")
        Class.forName("com.kyant.backdrop.DrawBackdropModifierKt")
        log("java ${System.getProperty("java.version")} ok")
        val engine = VlcAudioEngine()
        log("vlc available=${engine.available} bundled=${VlcAudioEngine.bundledDir() != null} dsp=${engine.dspActive}")
        if (isWindows && !engine.available) error("bundled VLC failed to load")
        if (isMac && !engine.available) error("bundled VLC failed to load (mac=${VlcAudioEngine.macBundledLib()})")
        Class.forName("javafx.scene.web.WebView")
        log("javafx ok")
        javax.swing.SwingUtilities.invokeAndWait { AppGraph.init(engine) }
        log("graph ok")
        // Listen-together relays through the packaged runtime (TLS, engine); informational only.
        runCatching {
            kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(40_000) { AppGraph.instance.party.runRelayChecks() } }
                ?.forEach { log("relay $it") } ?: log("relay check timed out")
        }.onFailure { log("relay check failed: $it") }
    }.onFailure { log("FAILED\n" + it.stackTraceToString()) }.isSuccess
    if (ok) log("SMOKE OK")
    Runtime.getRuntime().halt(if (ok) 0 else 1)
}

fun main(args: Array<String>) {
    LinuxDesktop.relaunchIfNeeded(args)
    LinuxDesktop.applyScale()
    // Must precede any skiko init: vsync-paced GPU frames (Direct3D on Windows keeps transparent windows hardware-composited).
    if (System.getProperty("skiko.vsync.enabled") == null) System.setProperty("skiko.vsync.enabled", "true")
    AppDirs.root = dataDir().apply { mkdirs() }
    args.firstOrNull { it.startsWith("--smoke-test=") }?.let { smokeTest(File(it.substringAfter('='))) }
    // nocturne://join?code=… (registered by the installer): hand it to a running instance, else handle it ourselves.
    args.firstOrNull { it.startsWith("nocturne:", ignoreCase = true) }?.let { url ->
        if (LinkForwarder.forward(url)) exitProcess(0)
        app.nocturne.party.PartyLinks.handle(url)
    } ?: run {
        // already running (maybe in the tray): bring that one up instead of starting a second copy
        if (System.getenv("NOCTURNE_SHOT") == null && LinkForwarder.forward(LinkForwarder.SHOW)) exitProcess(0)
    }
    warmUiState()
    LinkForwarder.listen()
    detectWeakPc()
    app.nocturne.ui.PanelSupport.available = PanelWidget.supported
    Runtime.getRuntime().addShutdownHook(Thread { runCatching { PanelWidget.exit() }; app.nocturne.data.Persist.flushAll() })
    Thread.setDefaultUncaughtExceptionHandler { _, e ->
        // a coroutine cancelled while the UI tore it down is not a crash: note it and keep going
        if (generateSequence(e) { it.cause }.any { it is kotlinx.coroutines.CancellationException }) {
            runCatching { File(AppDirs.root, "crash.log").appendText("${java.time.LocalDateTime.now()} ignored cancellation: $e\n") }
            return@setDefaultUncaughtExceptionHandler
        }
        reportCrash(e)
        exitProcess(1)
    }
    try {
        launchApp()
    } catch (t: Throwable) {
        reportCrash(t)
        exitProcess(1)
    }
}

// UI singletons hold Compose state. Created lazily, the first touch could come from a listener
// thread (global snapshot) while a window is mid-composition: that composition then can't read the
// state ("created after the snapshot was taken"). Build them here, before any window or thread.
internal fun warmUiState() {
    listOf<Any>(MainWindow, app.nocturne.ui.WindowMorph, app.nocturne.ui.FloatingEdit, app.nocturne.ui.Perf, app.nocturne.i18n.I18n)
}

// old / small PCs start with lighter effects (Settings can still turn them back on)
private fun detectWeakPc() {
    val cores = Runtime.getRuntime().availableProcessors()
    val ramGb = runCatching {
        (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).totalMemorySize / (1024.0 * 1024 * 1024)
    }.getOrNull()
    val software = System.getProperty("skiko.renderApi").orEmpty().startsWith("SOFTWARE") || System.getenv("SKIKO_RENDER_API").orEmpty().startsWith("SOFTWARE")
    app.nocturne.ui.Perf.weakReason = when {
        software -> "software rendering"
        cores <= 4 -> "$cores cores"
        ramGb != null && ramGb < 6 -> "%.1f GB RAM".format(ramGb)
        else -> null
    }
    app.nocturne.ui.Perf.weakDevice = app.nocturne.ui.Perf.weakReason != null
}

// nothing is drawn from the tray: drop decoded artwork and caches, then let G1 return the heap
private fun trimWhileHidden(graph: AppGraph) {
    runCatching { coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE).memoryCache?.clear() }
    runCatching { graph.clearMemoryCaches() }
    Thread { Thread.sleep(1500); System.gc() }.apply { isDaemon = true }.start()
}

private fun launchApp() {
    val icon = runCatching {
        Thread.currentThread().contextClassLoader.getResourceAsStream("nocturne.png")!!.use {
            BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap())
        }
    }.getOrNull()

    application {
        val graph = remember { AppGraph.init(if (System.getenv("NOCTURNE_SHOT")?.startsWith("demo") == true) app.nocturne.player.DemoAudioEngine() else VlcAudioEngine()) }
        remember {
            val marker = app.nocturne.data.appInstallDir()?.let { File(it, "christian.edition") }
            if (marker?.exists() == true || System.getenv("NOCTURNE_CHRISTIAN") != null) graph.settings.update { app.nocturne.ui.christian.Christian.unlocked(it, System.currentTimeMillis()) }
            app.nocturne.ui.christian.Christian.sync(graph.settings.value)
            Unit
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { app.nocturne.ui.runPromoShot(graph, System.getenv("NOCTURNE_SHOT"), System.getenv("NOCTURNE_STYLE")) }
        // the "Nocturne" slider in the Windows / Linux volume mixer and the app's volume follow each other
        remember { app.nocturne.player.MixerSync.start(graph, graph.engine as? VlcAudioEngine); Unit }
        // before any window exists: transparent Skia layers for Mica / Acrylic
        remember { WindowEffects.arm(graph.settings.value.windowBackdrop) }
        val settings by graph.settings.state.collectAsState()
        val wantsVideo = settings.showVideo || settings.playerBackground == app.nocturne.data.PlayerBackground.LIVE
        androidx.compose.runtime.LaunchedEffect(wantsVideo) { if (wantsVideo) app.nocturne.ui.player.warmVideoDecoder() }
        val windowState = remember {
            val s0 = graph.settings.value
            val onScreen = s0.windowX != Int.MIN_VALUE && java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any {
                it.defaultConfiguration.bounds.contains(s0.windowX + 60, s0.windowY + 20)
            }
            // screenshot runs: NOCTURNE_WINDOW=800x370 (e.g. a phone on its side)
            val forced = System.getenv("NOCTURNE_WINDOW")?.split('x')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }
            if (forced != null) WindowState(position = WindowPosition(0.dp, 0.dp), size = DpSize(forced[0].dp, forced[1].dp))
            else WindowState(
                placement = if (s0.windowMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
                position = if (onScreen) WindowPosition(s0.windowX.dp, s0.windowY.dp) else WindowPosition.PlatformDefault,
                size = DpSize(s0.windowW.coerceAtLeast(420).dp, s0.windowH.coerceAtLeast(600).dp),
            )
        }
        LaunchedEffect(windowState) {
            snapshotFlow { Triple(windowState.placement, windowState.position, windowState.size) }
                .debounce(600)
                .collect { (placement, pos, size) ->
                    graph.settings.update {
                        if (placement == WindowPlacement.Floating && pos is WindowPosition.Absolute) it.copy(
                            windowMaximized = false,
                            windowX = pos.x.value.toInt(), windowY = pos.y.value.toInt(),
                            windowW = size.width.value.toInt(), windowH = size.height.value.toInt(),
                        ) else it.copy(windowMaximized = placement == WindowPlacement.Maximized)
                    }
                }
        }
        val playing by graph.player.state.collectAsState()
        val panel = PanelWidget.supported && settings.floatingMode == 1 && settings.floatingPlayer
        if (settings.floatingPlayer && !panel && (playing.current != null || app.nocturne.ui.FloatingEdit.editing || app.nocturne.ui.FloatingEdit.preview)) app.nocturne.ui.FloatingPlayerWindow()
        if (PanelWidget.supported) {
            LaunchedEffect(panel, settings.floatingButtons) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    if (panel) {
                        if (!runCatching { PanelWidget.install(settings) }.getOrDefault(false)) graph.toast(app.nocturne.i18n.t("No supported top panel found (Omarchy bar plugin or Waybar)"))
                    } else runCatching { PanelWidget.uninstall() }
                }
            }
            val lib by graph.library.state.collectAsState()
            val liked = playing.current?.let { t -> lib.liked.any { it.key == t.key } } ?: false
            LaunchedEffect(panel, playing.current?.key, playing.isPlaying, liked) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { if (panel) PanelWidget.update(playing, liked) else PanelWidget.clear() }
                }
            }
        }
        if (settings.lyricsWidget && playing.current != null) app.nocturne.ui.LyricsWidgetWindow()
        if (isWindows && settings.customTitleBar) app.nocturne.ui.WindowMorphOverlay(settings.iconPalette)

        val quit = {
            graph.player.pause()
            app.nocturne.data.Persist.flushAll()
            graph.engine.release()
            exitApplication()
        }
        LaunchedEffect(settings.closeToTray) {
            if (settings.closeToTray) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                AppTray.start(AppTray.Actions(
                    show = { MainWindow.show() },
                    playPause = { graph.player.toggle() },
                    next = { graph.player.next() },
                    previous = { graph.player.previous() },
                    quit = { javax.swing.SwingUtilities.invokeLater { quit() } },
                ))
            }
        }
        LaunchedEffect(playing.isPlaying, playing.current?.key) {
            AppTray.update(playing.isPlaying, playing.current?.let { t -> t.title + (t.artists.firstOrNull()?.let { " — ${it.name}" } ?: "") })
        }

        Window(
            onCloseRequest = {
                val w = MainWindow.window
                if (settings.closeToTray && AppTray.available && w != null) {
                    w.isVisible = false
                    trimWhileHidden(graph)
                    if (!settings.trayHintShown) {
                        graph.settings.update { it.copy(trayHintShown = true) }
                        AppTray.notify(app.nocturne.i18n.t("Nocturne is still running"), app.nocturne.i18n.t("Music keeps playing. Open Nocturne or quit it from the tray icon."))
                    }
                } else quit()
            },
            title = "Nocturne",
            icon = icon,
            state = windowState,
            onPreviewKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown) {
                    // the hotkey ate the press: its typed character must not reach a text field either
                    val typed = (e.nativeKeyEvent as? java.awt.event.KeyEvent)?.id == java.awt.event.KeyEvent.KEY_TYPED
                    if (e.type == KeyEventType.KeyUp) Hotkeys.ate = false
                    return@Window typed && Hotkeys.ate
                }
                Hotkeys.ate = false
                val p = graph.player
                when (e.key) {
                    Key.MediaPlayPause -> { p.toggle(); return@Window true }
                    Key.MediaNext -> { p.next(); return@Window true }
                    Key.MediaPrevious -> { p.previous(); return@Window true }
                    else -> Unit
                }
                if (Hotkeys.capturing) return@Window false
                if (e.isAltPressed && app.nocturne.ui.TextInput.focused == 0 && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) {
                    if (e.key == Key.DirectionLeft) graph.navigator.back() else graph.navigator.forward()
                    return@Window true
                }
                if (e.isCtrlPressed) {
                    val step = when (e.key) {
                        Key.Equals, Key.Plus, Key.NumPadAdd -> 0.1f
                        Key.Minus, Key.NumPadSubtract -> -0.1f
                        Key.Zero, Key.NumPad0 -> 0f
                        else -> null
                    }
                    if (step != null) {
                        graph.settings.update { s ->
                            s.copy(uiScale = if (step == 0f) 1f else ((s.uiScale + step) * 10).roundToInt().div(10f).coerceIn(0.6f, 1.8f))
                        }
                        return@Window true
                    }
                }
                Hotkeys.find(e, settings)?.let { performHotkey(it).also { ok -> Hotkeys.ate = ok } }
                    // player keys come first, before a focused button turns Space/Enter into a click; text fields keep their keys
                    ?: (!Hotkeys.capturing && !e.isCtrlPressed && !e.isMetaPressed && app.nocturne.ui.TextInput.focused == 0 && app.nocturne.ui.handleAppKey(e))
            },
            // plain player keys only if nothing focused (e.g. a text field) used them
            onKeyEvent = { e -> !Hotkeys.capturing && app.nocturne.ui.handleAppKey(e) },
        ) {
            // runs during the first composition, before the window is shown
            remember { WindowEffects.prepare(window, settings.windowBackdrop) }
            window.minimumSize = if (System.getenv("NOCTURNE_WINDOW") != null) java.awt.Dimension(200, 200) else java.awt.Dimension(420, 600)
            // mouse side buttons (X1 = back, X2 = forward), like a browser
            androidx.compose.runtime.DisposableEffect(Unit) {
                val listener = java.awt.event.AWTEventListener { ev ->
                    val me = ev as? java.awt.event.MouseEvent ?: return@AWTEventListener
                    if (me.id != java.awt.event.MouseEvent.MOUSE_PRESSED || me is java.awt.event.MouseWheelEvent) return@AWTEventListener
                    val src = me.component ?: return@AWTEventListener
                    if (src !== window && javax.swing.SwingUtilities.getWindowAncestor(src) !== window) return@AWTEventListener
                    when (MouseNav.of(me.button)) {
                        MouseNav.Nav.BACK -> javax.swing.SwingUtilities.invokeLater { graph.navigator.back() }
                        MouseNav.Nav.FORWARD -> javax.swing.SwingUtilities.invokeLater { graph.navigator.forward() }
                        null -> {}
                    }
                }
                java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(listener, java.awt.AWTEvent.MOUSE_EVENT_MASK)
                onDispose { java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(listener) }
            }
            val christian = settings.christianUnlocked && settings.christian
            LaunchedEffect(settings.iconBackground, settings.iconPalette, settings.halloweenIcon, settings.winterIcon, christian, settings.christianTheme) {
                val spooky = settings.halloweenIcon
                val winter = if (spooky) 0 else settings.winterIcon
                val images = AppIcon.update(settings.iconBackground, settings.iconPalette, spooky, winter)
                images.takeIf { it.isNotEmpty() }?.let { window.iconImages = it }
                AppTray.refreshIcon()
                // Start menu / desktop shortcuts follow too (Windows)
                val isDefault = !spooky && winter == 0 && !christian && settings.iconBackground == app.nocturne.data.IconBackground.SQUARE && settings.iconPalette == app.nocturne.data.IconPalette.STANDARD
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val key = if (christian) "christian-${settings.iconBackground}" else if (spooky) "halloween" else if (winter > 0) "winter-$winter" else "${settings.iconBackground}-${settings.iconPalette}"
                    ShellIcon.sync(key, isDefault, images)
                    LinuxDesktop.integrate(key, images)
                }
            }
            MainWindow.window = window
            remember { MainWindow.track(window) }
            LaunchedEffect(Unit) {
                if (settings.customTitleBar && CustomFrame.install(window)) {
                    app.nocturne.ui.WindowChrome.bar = { app.nocturne.ui.CaptionBar(window, windowState) }
                    app.nocturne.ui.WindowMorph.install(window)
                }
            }
            val loaded = playing.current != null
            LaunchedEffect(settings.globalHotkeys, settings.hotkeys, loaded) { GlobalHotkeys.update(settings, loaded) }
            LaunchedEffect(Unit) { DiscordRpc.start() }
            // skiko falls back to the CPU renderer when the GPU fails: every blur and animation then costs a lot
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(3000)
                if (window.renderApi.name.startsWith("SOFTWARE") && !app.nocturne.ui.Perf.weakDevice) {
                    app.nocturne.ui.Perf.weakReason = "software rendering"
                    app.nocturne.ui.Perf.weakDevice = true
                }
            }
            LaunchedEffect(Unit) {
                if (isWindows) {
                    kotlinx.coroutines.delay(1500)
                    Taskbar.install(window, { graph.player.previous() }, { graph.player.toggle() }, { graph.player.next() })
                }
            }
            LaunchedEffect(playing.isPlaying) { Taskbar.setPlaying(playing.isPlaying) }
            LaunchedEffect(Unit) {
                if (System.getProperty("os.name").orEmpty().startsWith("Linux", ignoreCase = true))
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.nocturne.mpris.Mpris.start(graph.scope) } }
            }
            val dark = isDark(settings)
            app.nocturne.ui.WindowMorph.dark = dark
            var backdrop by remember { mutableStateOf(false) }
            // Acrylic re-blurs whatever is behind the window as it changes; Mica samples the wallpaper once
            val effect = if (settings.windowBackdrop == app.nocturne.data.WindowBackdrop.ACRYLIC && settings.lite) app.nocturne.data.WindowBackdrop.MICA else settings.windowBackdrop
            LaunchedEffect(effect, dark) {
                backdrop = runCatching { WindowEffects.apply(window, effect, dark) }.getOrDefault(false)
            }
            App(backdrop = backdrop)
        }
    }
}
