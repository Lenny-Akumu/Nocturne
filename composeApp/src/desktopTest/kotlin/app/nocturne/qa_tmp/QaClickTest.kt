package app.nocturne.qa_tmp

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.data.DesignStyle
import app.nocturne.data.ThemeMode
import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.player.DemoAudioEngine
import app.nocturne.player.RepeatMode
import app.nocturne.ui.App
import app.nocturne.ui.Demo
import app.nocturne.ui.Screen
import java.io.File
import kotlin.test.Test

// TEMPORARY QA test (delete before finishing). QA_CLICK=1 ./gradlew :composeApp:desktopTest --tests '*QaClickTest*'
class QaClickTest {
    private val tracks = (0 until 12).map { i ->
        Track("qa$i", Source.LOCAL, "Song $i", listOf(ArtistRef("Artist $i", "a$i")), album = "Album $i", durationMs = 180_000L + i * 1000)
    }
    private val out = File(System.getenv("QA_LOG") ?: "/tmp/qa-click.log")
    private fun log(s: String) { println("QACLICK $s"); out.appendText(s + "\n") }

    @Suppress("UNCHECKED_CAST")
    private fun targets(): HashMap<String, Pair<Rect, () -> Unit>> =
        Demo::class.java.getDeclaredField("targets").apply { isAccessible = true }.get(Demo) as HashMap<String, Pair<Rect, () -> Unit>>

    private lateinit var scene: ImageComposeScene
    private lateinit var g: AppGraph

    private fun frames(ms: Long) {
        val end = System.currentTimeMillis() + ms
        do { scene.render(System.nanoTime()); Thread.sleep(16) } while (System.currentTimeMillis() < end)
    }

    private fun press(at: Offset, type: PointerType) {
        scene.sendPointerEvent(PointerEventType.Move, at, type = type)
        frames(30)
        scene.sendPointerEvent(PointerEventType.Press, at, type = type, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    }
    private fun moveHeld(at: Offset, type: PointerType) =
        scene.sendPointerEvent(PointerEventType.Move, at, type = type, buttons = PointerButtons(isPrimaryPressed = true))
    private fun release(at: Offset, type: PointerType) =
        scene.sendPointerEvent(PointerEventType.Release, at, type = type, button = PointerButton.Primary)

    /** press at [at], drift by (dx,dy) in a few steps, release. */
    private fun click(at: Offset, dx: Float = 0f, dy: Float = 0f, type: PointerType = PointerType.Mouse, holdMs: Long = 60, mid: (() -> Unit)? = null) {
        press(at, type)
        frames(holdMs / 2)
        mid?.invoke()
        val steps = 3
        for (i in 1..steps) { moveHeld(at + Offset(dx * i / steps, dy * i / steps), type); scene.render(System.nanoTime()) }
        frames(holdMs / 2)
        release(at + Offset(dx, dy), type)
        frames(60)
    }

    private fun snapshot(): String {
        val s = g.player.state.value
        return "exp=${g.navigator.playerExpanded} idx=${s.index} play=${s.isPlaying} pos=${s.positionMs} sh=${s.shuffle}/${s.smartShuffle} rep=${s.repeat} liked=${g.library.state.value.liked.any { it.key == s.current?.key }}"
    }

    private fun waitFor(ms: Long = 1500, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (cond()) return true; frames(40) }
        return cond()
    }

    private fun expand() {
        if (!g.navigator.playerExpanded) { g.navigator.playerExpanded = true; frames(900) }
    }

    /** Runs one click and reports whether the action for [id] fired. */
    private fun trial(id: String, at: Offset, dx: Float, dy: Float, type: PointerType = PointerType.Mouse, hold: Long = 60, mid: (() -> Unit)? = null): Boolean {
        expand()
        val p = g.player
        // prep a known state
        when (id) {
            "Previous" -> { p.seekTo(60_000); waitFor { p.state.value.positionMs >= 59_000 } }
            "Next" -> { if (p.state.value.index != 3) { p.skipTo(3); waitFor { p.state.value.index == 3 } } }
        }
        frames(80)
        val before = p.state.value
        val liked0 = g.library.state.value.liked.any { it.key == before.current?.key }
        click(at, dx, dy, type, hold, mid)
        val ok = waitFor(700) {
            val s = p.state.value
            when (id) {
                "Collapse" -> !g.navigator.playerExpanded
                "Previous" -> s.positionMs < 50_000 || s.index != before.index
                "Next" -> s.index != before.index
                "PlayPause" -> s.isPlaying != before.isPlaying
                "Shuffle" -> s.shuffle != before.shuffle || s.smartShuffle != before.smartShuffle
                "Repeat" -> s.repeat != before.repeat
                "Like" -> g.library.state.value.liked.any { it.key == s.current?.key } != liked0
                else -> false
            }
        }
        // restore a few
        if (id == "Shuffle") { while (p.state.value.shuffle || p.state.value.smartShuffle) { p.toggleShuffle(); frames(40) } }
        if (id == "PlayPause" && !p.state.value.isPlaying) { p.resume(); waitFor { p.state.value.isPlaying } }
        if (!ok) log("  LOST  id=$id at=(${at.x.toInt()},${at.y.toInt()}) move=($dx,$dy) type=$type hold=$hold   state=${snapshot()}")
        return ok
    }

    private fun sweep(label: String, ids: Map<String, Rect>) {
        log("== $label ==")
        val moves = listOf(0f to 0f, 0f to 1f, 1f to 0f, 6f to 0f, 0f to 6f)
        for ((id, r) in ids) {
            var fired = 0; var total = 0
            val lost = mutableListOf<String>()
            // centre with each drift
            for ((dx, dy) in moves) { total++; if (trial(id, r.center, dx, dy)) fired++ else lost += "c($dx,$dy)" }
            // near the edges (3px inside), drifting along the edge / inward
            val edges = listOf(
                "L" to (Offset(r.left + 3, r.center.y) to Offset(0f, 2f)),
                "R" to (Offset(r.right - 3, r.center.y) to Offset(0f, 2f)),
                "T" to (Offset(r.center.x, r.top + 3) to Offset(2f, 1f)),
                "B" to (Offset(r.center.x, r.bottom - 3) to Offset(2f, -1f)),
            )
            for ((n, e) in edges) {
                total++; if (trial(id, e.first, e.second.x, e.second.y)) fired++ else lost += "$n(${e.second.x},${e.second.y})"
            }
            // touch for comparison
            total++; if (trial(id, r.center, 0f, 3f, PointerType.Touch)) fired++ else lost += "touch(0,3)"
            log(String.format("%-10s rect=(%d,%d %dx%d) fired %d/%d  lost: %s", id, r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt(), fired, total, lost.joinToString(" ")))
        }
    }

    private fun layoutTargets(): Map<String, Rect> {
        val t = targets()
        val m = linkedMapOf<String, Rect>()
        fun pick(vararg names: String): Rect? = names.firstNotNullOfOrNull { t[it]?.first }
        pick("Collapse")?.let { m["Collapse"] = it }
        val prev = pick("Previous"); val next = pick("Next")
        prev?.let { m["Previous"] = it }
        if (prev != null && next != null) {
            // play/pause has no demo id: it sits between previous and next
            val cx = (prev.right + next.left) / 2; val cy = prev.center.y
            m["PlayPause"] = Rect(cx - 24, cy - 24, cx + 24, cy + 24)
        }
        next?.let { m["Next"] = it }
        pick("Shuffle")?.let { m["Shuffle"] = it }
        pick("Repeat")?.let { m["Repeat"] = it }
        pick("Like")?.let { m["Like"] = it }
        return m
    }

    @Test
    fun clicks() {
        if (System.getenv("QA_CLICK") == null) return
        out.writeText("")
        val root = File(System.getProperty("java.io.tmpdir"), "nocturne-qaclick-" + System.nanoTime()).apply { mkdirs() }
        AppDirs.root = root
        Demo::class.java.getDeclaredField("enabled").apply { isAccessible = true }.setBoolean(Demo, true)
        g = AppGraph.init(DemoAudioEngine())
        g.settings.update { it.copy(onboarded = app.nocturne.ui.ONBOARDING, startupIntro = false, startupSound = false, lastSeenVersion = app.nocturne.BuildInfo.VERSION, designStyle = DesignStyle.GLASS, themeMode = ThemeMode.DARK) }
        g.player.playQueue(tracks, 3, 42_000, true, "QA")
        val sizes = (System.getenv("QA_SIZES") ?: "1280x800,412x900").split(",").map { it.split("x").let { (w, h) -> w.toInt() to h.toInt() } }
        for ((w, h) in sizes) {
            scene = ImageComposeScene(w, h, Density(1f)) { App() }
            try {
                g.navigator.selectTab(Screen.Home)
                g.navigator.playerExpanded = true
                frames(1800)
                targets().forEach { (k, v) -> if (v.first.width > 0) log("target $k ${v.first}") }
                val ids = layoutTargets()
                log("layout ${w}x$h targets=${ids.keys}")
                if (System.getenv("QA_NOSWEEP") == null) sweep("${w}x$h Glass full player", ids)

                // rapid repeated clicks on play/pause and next
                ids["PlayPause"]?.let { r ->
                    val p0 = g.player.state.value.isPlaying
                    var flips = 0
                    var last = p0
                    repeat(10) {
                        click(r.center, 0f, 0f, holdMs = 20)
                        frames(40)
                        val now = g.player.state.value.isPlaying
                        if (now != last) flips++
                        last = now
                    }
                    log("rapid PlayPause x10 (60ms apart): flips=$flips/10")
                }
                ids["Next"]?.let { r ->
                    g.player.skipTo(0); waitFor { g.player.state.value.index == 0 }; frames(200)
                    repeat(8) { click(r.center, 0f, 0f, holdMs = 20); frames(20) }
                    waitFor(800) { false }
                    log("rapid Next x8: index 0 -> ${g.player.state.value.index}")
                }
                // buffering toggled while the play button is held
                ids["PlayPause"]?.let { r ->
                    var ok = 0
                    repeat(6) { i ->
                        if (trial("PlayPause", r.center, 0f, 0f, hold = 120, mid = { g.player.onBufferingChanged(i % 2 == 0); frames(50) })) ok++
                        g.player.onBufferingChanged(false)
                    }
                    log("PlayPause with isBuffering toggling mid-press: $ok/6")
                    // click while buffering stays on
                    g.player.onBufferingChanged(true); frames(200)
                    val b = trial("PlayPause", r.center, 0f, 0f)
                    g.player.onBufferingChanged(false)
                    log("PlayPause while buffering spinner shown: ${if (b) "fired" else "LOST"}")
                }
                // drag-to-collapse still works
                g.navigator.playerExpanded = true; frames(800)
                val c = Offset(w / 2f, h * 0.3f)
                press(c, PointerType.Mouse)
                for (i in 1..20) { moveHeld(c + Offset(0f, i * 15f), PointerType.Mouse); scene.render(System.nanoTime()) }
                release(c + Offset(0f, 300f), PointerType.Mouse); frames(300)
                log("drag-down 300px collapses: ${!g.navigator.playerExpanded}")
                // mini player expand (collapsed state)
                g.navigator.playerExpanded = false; frames(900)
                val mini = targets()["mini"]?.first
                if (mini != null) {
                    for ((dx, dy) in listOf(0f to 0f, 0f to 1f, 1f to 0f, 0f to 3f)) {
                        g.navigator.playerExpanded = false; frames(700)
                        click(mini.center, dx, dy)
                        val e = waitFor(600) { g.navigator.playerExpanded }
                        log("mini expand move=($dx,$dy): ${if (e) "ok" else "LOST"}")
                    }
                } else {
                    // desktop bar: no demo id on the bar itself; clear stale ids and find its buttons
                    targets().clear(); frames(600)
                    targets().forEach { (k, v) -> log("collapsed target $k ${v.first}") }
                    val like = targets()["Like"]?.first
                    if (like != null) {
                        val barPt = Offset(like.left - 330f, like.center.y - 10f)
                        for ((dx, dy) in listOf(0f to 0f, 0f to 1f, 1f to 0f, 0f to 3f, 3f to 0f)) {
                            g.navigator.playerExpanded = false; frames(700)
                            click(barPt, dx, dy)
                            val e = waitFor(600) { g.navigator.playerExpanded }
                            log("desktop mini bar expand at $barPt move=($dx,$dy): ${if (e) "ok" else "LOST"}")
                        }
                        g.navigator.playerExpanded = false; frames(900)
                        val nx = Rect(like.left - 48f, like.top, like.left, like.bottom)
                        if (nx != null) for ((dx, dy) in listOf(0f to 0f, 0f to 1f, 1f to 0f, 0f to 3f, 0f to 0f)) {
                            val i0 = g.player.state.value.index
                            click(nx.center, dx, dy); val ok = waitFor(600) { g.player.state.value.index != i0 }
                            if (g.player.state.value.index > 9) { g.player.skipTo(2); frames(300) }
                            log("desktop mini bar Next move=($dx,$dy): ${if (ok) "ok" else "LOST"}  expanded=${g.navigator.playerExpanded}")
                        }
                    }
                }
            } finally { scene.close() }
        }
        log("done")
    }
}
