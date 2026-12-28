package app.nocturne.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.data.DesignStyle
import app.nocturne.data.HistoryEntry
import app.nocturne.data.LocalPlaylist
import app.nocturne.data.PlayEvent
import app.nocturne.data.ThemeMode
import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.player.DemoAudioEngine
import app.nocturne.ui.screens.SettingsCategory
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

// Screenshot sweep for visual QA. Off unless QA_SHOTS is set:
// QA_SHOTS=1 [QA_STYLES=GLASS,ARCH] [QA_SCREENS=home,player] [QA_SIZES=phone] [QA_THEMES=dark] ./gradlew :composeApp:desktopTest --tests '*QaShots*'
class QaShots {
    private fun env(name: String) = System.getenv(name)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }

    private val tracks = listOf(
        "Midnight City" to "M83", "Nightcall" to "Kavinsky", "Blinding Lights" to "The Weeknd",
        "A Really Long Song Title That Keeps Going (Extended Club Remix) [feat. Somebody Else]" to "Artist With A Very Long Name, Another Featured Artist",
        "Resonance" to "HOME", "Sunset Lover" to "Petit Biscuit", "Tadow" to "Masego, FKJ", "Intro" to "The xx",
        "Breathe" to "Télépopmusik", "Teardrop" to "Massive Attack", "Strobe" to "deadmau5", "Odd Look" to "Kavinsky, The Weeknd",
    ).mapIndexed { i, (title, artist) ->
        Track("qa$i", Source.SOUNDCLOUD, title, artist.split(", ").map { ArtistRef(it, "a$it") }, album = "Album $i", artworkUrl = System.getenv("QA_ART")?.let { "file://$it/${i % 6}.png" }, durationMs = 150_000L + i * 13_000L)
    }

    private fun seed(g: AppGraph) {
        val now = System.currentTimeMillis()
        g.library.applySync { d ->
            d.copy(
                liked = tracks.take(7),
                playlists = listOf(
                    LocalPlaylist("pl1", "Late night drive", tracks, createdAt = now - 86_400_000),
                    LocalPlaylist("pl2", "Focus", tracks.drop(3), createdAt = now - 2 * 86_400_000),
                    LocalPlaylist("pl3", "A playlist with a pretty long name for testing", tracks.take(2), createdAt = now),
                ),
                history = tracks.mapIndexed { i, t -> HistoryEntry(t, now - i * 3_600_000L) },
                searchHistory = listOf("kavinsky", "lofi hip hop", "the weeknd"),
                playCounts = tracks.mapIndexed { i, t -> t.key to (20 - i) }.toMap(),
                plays = (0 until 300).map { n -> val t = tracks[n % tracks.size]; PlayEvent(t.key, now - n * 2_400_000L, t.artistNames, t.durationMs) },
            )
        }
    }

    // made-up friends for the social pages (QA_SOCIAL=off shows the signed-out state)
    private fun social(g: AppGraph) {
        if (System.getenv("QA_SOCIAL") == "off") return
        val now = System.currentTimeMillis()
        val theirs = app.nocturne.data.MusicDna(
            artists = listOf("Kavinsky", "The Weeknd", "Daft Punk", "M83").map { app.nocturne.data.DnaArtist(it, .25f) },
            genres = listOf("synthwave", "pop"), energy = .7f, niche = .4f, night = .3f, plays = 900,
            tracks = tracks.drop(2).take(6) + Track("x1", Source.SOUNDCLOUD, "Turbo Killer", listOf(ArtistRef("Carpenter Brut"))),
        )
        val u1 = app.nocturne.data.SocialUser("u1", "mira", "Mira")
        val u2 = app.nocturne.data.SocialUser("u2", "oleh_k", "Oleh")
        val u3 = app.nocturne.data.SocialUser("u3", "sam", "Sam")
        val last = app.nocturne.data.ChatMessage(1, "u1", "me", "track", "", tracks[1], now - 600_000, false)
        g.social.showForQa(app.nocturne.data.SocialState(
            status = app.nocturne.data.SocialStatus.READY, me = app.nocturne.data.SocialUser("me", "night_owl", "Me"), code = "K7QH3XPM",
            friends = listOf(
                app.nocturne.data.Friend(u1, app.nocturne.data.NowPlaying(tracks[2], true, now - 30_000), theirs),
                app.nocturne.data.Friend(u2, app.nocturne.data.NowPlaying(tracks[5], false, now - 3 * 3_600_000)),
            ),
            requests = listOf(app.nocturne.data.FriendRequest(u3, true)),
            unread = mapOf("u1" to 2), last = mapOf("u1" to last),
        ))
    }

    private data class Shot(val name: String, val go: (AppGraph) -> Unit)

    private val shots: List<Shot> = buildList {
        add(Shot("home") { it.navigator.selectTab(Screen.Home) })
        add(Shot("search") { it.navigator.selectTab(Screen.Search) })
        add(Shot("library") { it.navigator.selectTab(Screen.Library) })
        add(Shot("playlist") { g -> g.navigator.selectTab(Screen.Library); g.navigator.push(Screen.Collection(g.library.playlist("pl1")!!.ref)) })
        add(Shot("player") { it.navigator.selectTab(Screen.Home); it.navigator.playerExpanded = true })
        add(Shot("stats") { social(it); it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Profile) })
        add(Shot("settings") { it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Settings) })
        SettingsCategory.entries.forEach { c ->
            add(Shot("set-" + c.name.lowercase()) { it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Settings); it.navigator.push(Screen.SettingsPage(c)) })
        }
        add(Shot("history") { it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.History) })
        add(Shot("audio") { app.nocturne.ui.PromoShot.open = System.getenv("QA_PROMO") ?: "eq"; it.navigator.selectTab(Screen.Home); it.navigator.playerExpanded = true })
        add(Shot("recap") { g -> g.navigator.selectTab(Screen.Home); app.nocturne.data.Recaps.available(g.library).firstOrNull()?.let { p -> g.navigator.push(Screen.Recap(p.id)) } })
        add(Shot("vibe") { it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.VibePad) })
        add(Shot("badges") { social(it); it.navigator.selectTab(Screen.Home) })
        add(Shot("badges-lib") { social(it); it.navigator.selectTab(Screen.Library) })
        add(Shot("friends") { social(it); it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Profile); it.navigator.push(Screen.Friends) })
        add(Shot("chats") { social(it); it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Profile); it.navigator.push(Screen.Chats) })
        add(Shot("chat") {
            social(it)
            it.social.outbox.restore(listOf(app.nocturne.data.Outgoing(1, "u1", "you have to hear this"), app.nocturne.data.Outgoing(2, "u1", track = tracks[3])))
            it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Profile); it.navigator.push(Screen.Chat("u1"))
        })
        add(Shot("dna") { social(it); it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Profile); it.navigator.push(Screen.MusicDna(null)) })
        add(Shot("match") { social(it); it.navigator.selectTab(Screen.Home); it.navigator.push(Screen.Profile); it.navigator.push(Screen.MusicDna("u1")) })
        val info = app.nocturne.data.UpdateInfo("9.9.9", "- Notes", "https://example.com/a.apk", "a.apk", 23_000_000, mandatory = true)
        add(Shot("update-required") { it.navigator.selectTab(Screen.Home); it.updater.showForQa(app.nocturne.data.UpdateState.Available(info)) })
        add(Shot("update-failed") { it.navigator.selectTab(Screen.Home); it.updater.showForQa(app.nocturne.data.UpdateState.Failed(info.copy(mandatory = false), "No connection")) })
    }

    @Test
    fun sweep() {
        if (System.getenv("QA_SHOTS") == null) return
        val root = File(System.getProperty("java.io.tmpdir"), "nocturne-qa-" + System.nanoTime()).apply { mkdirs() }
        AppDirs.root = root
        val g = AppGraph.init(DemoAudioEngine())
        g.settings.update { it.copy(onboarded = app.nocturne.ui.ONBOARDING, startupIntro = false, startupSound = false, lastSeenVersion = app.nocturne.BuildInfo.VERSION) }
        seed(g)
        g.player.playQueue(tracks, 3, 42_000, false, "Late night drive")

        val out = File(System.getenv("QA_OUT") ?: "build/qa-shots").apply { mkdirs() }
        val styles = env("QA_STYLES")?.map { DesignStyle.valueOf(it.uppercase()) } ?: DesignStyle.entries
        val themes = env("QA_THEMES") ?: listOf("dark", "light")
        val wanted = env("QA_SCREENS")
        val sizes = mapOf("phone" to (412 to 900), "small-phone" to (320 to 720), "landscape" to (740 to 340), "desktop" to (1280 to 800), "tall" to (1280 to 1500), "small" to (960 to 600), "narrow" to (600 to 740), "tablet" to (820 to 1180), "tabletland" to (1180 to 820), "wide" to (1920 to 1080), "squat" to (1280 to 560)).filterKeys { env("QA_SIZES")?.contains(it) ?: (it == "phone" || it == "desktop") }
        for ((sizeName, wh) in sizes) {
            System.getenv("QA_WALL")?.let { app.nocturne.data.AppBackground.set(java.io.File(it).readBytes()) }
            val scene = ImageComposeScene(wh.first, wh.second, Density(1f)) { App() }
            try {
                for (style in styles) for (theme in themes) {
                    g.settings.update { it.copy(designStyle = style, themeMode = if (theme == "dark") ThemeMode.DARK else ThemeMode.LIGHT, uiLanguage = System.getenv("QA_LANG") ?: it.uiLanguage, seekBarStyle = System.getenv("QA_SEEK")?.let { s -> app.nocturne.data.SeekBarStyle.valueOf(s) } ?: it.seekBarStyle, accentColor = System.getenv("QA_ACCENT")?.toLong(16) ?: it.accentColor, navOrder = System.getenv("QA_NAV_ORDER")?.split(",") ?: it.navOrder, navHidden = System.getenv("QA_NAV_HIDE")?.split(",")?.toSet() ?: it.navHidden, sideMenuWide = System.getenv("QA_SIDE")?.let { s -> s == "wide" } ?: it.sideMenuWide) }
                    for (shot in shots) {
                        if (wanted != null && wanted.none { shot.name == it || shot.name.startsWith("$it") }) continue
                        g.navigator.playerExpanded = false
                        shot.go(g)
                        g.player.dismissError()
                        val end = System.currentTimeMillis() + (System.getenv("QA_WAIT")?.toLong() ?: 1400L)
                        var img = scene.render(System.nanoTime())
                        while (System.currentTimeMillis() < end) { Thread.sleep(40); img = scene.render(System.nanoTime()) }
                        // QA_INPUT="click:x,y;rclick:x,y;scroll:x,y,dy;hold:x,y,x2,y2" pokes the screen before the shot (rclick = right click)
                        System.getenv("QA_INPUT")?.split(";")?.forEach { step ->
                            val (kind, args) = step.split(":")
                            val n = args.split(",").map { it.toFloat() }
                            val at = androidx.compose.ui.geometry.Offset(n[0], n[1])
                            if (kind == "click") {
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at)
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at, buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true), button = androidx.compose.ui.input.pointer.PointerButton.Primary)
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at, button = androidx.compose.ui.input.pointer.PointerButton.Primary)
                            } else if (kind == "rclick") {
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at)
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at, buttons = androidx.compose.ui.input.pointer.PointerButtons(isSecondaryPressed = true), button = androidx.compose.ui.input.pointer.PointerButton.Secondary)
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at, button = androidx.compose.ui.input.pointer.PointerButton.Secondary)
                            } else if (kind == "hold") {
                                // hold:x,y,x2,y2 presses, drags there and stays down
                                val held = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true)
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at)
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at, buttons = held, button = androidx.compose.ui.input.pointer.PointerButton.Primary)
                                for (i in 1..10) {
                                    val p = androidx.compose.ui.geometry.Offset(n[0] + (n[2] - n[0]) * i / 10, n[1] + (n[3] - n[1]) * i / 10)
                                    scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, p, buttons = held)
                                    img = scene.render(System.nanoTime())
                                }
                            } else {
                                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at)
                                repeat(10) { scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll, at, scrollDelta = androidx.compose.ui.geometry.Offset(0f, n[2] / 10)) ; img = scene.render(System.nanoTime()) }
                            }
                            val until = System.currentTimeMillis() + 900
                            while (System.currentTimeMillis() < until) { Thread.sleep(40); img = scene.render(System.nanoTime()) }
                        }
                        val f = File(out, "${sizeName}_${style.name.lowercase()}_${theme}_${shot.name}.png")
                        f.writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                        println("QA shot ${f.path}")
                    }
                }
            } finally { scene.close() }
        }
    }
}
