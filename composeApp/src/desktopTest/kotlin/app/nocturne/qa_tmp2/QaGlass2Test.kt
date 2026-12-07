package app.nocturne.qa_tmp2

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.data.DesignStyle
import app.nocturne.data.ThemeMode
import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.player.DemoAudioEngine
import app.nocturne.ui.App
import app.nocturne.ui.Demo
import app.nocturne.ui.Screen
import app.nocturne.ui.components.gradientCover
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test

// TEMPORARY QA test. QA_G2=1 ./gradlew :composeApp:desktopTest --tests '*QaGlass2Test*'
class QaGlass2Test {
    private val outDir = File(System.getenv("QA_OUT") ?: "/tmp/qa-glass2").apply { mkdirs() }
    private val logF = File(outDir, "log.txt")
    private fun log(s: String) { println("QAG2 $s"); logF.appendText(s + "\n") }

    private val art = gradientCover(16, "") // purple->pink, black stripes, no text
    private fun tr(id: String, src: Source, title: String, vararg artists: String) =
        Track(id, src, title, artists.map { ArtistRef(it, "id_$it") }, album = "Album", durationMs = 200_000L, artworkUrl = art)

    private val cases = linkedMapOf(
        "spShort" to tr("c1", Source.SPOTIFY, "натура", "volhey"),
        "spMedium" to tr("c2", Source.SPOTIFY, "Midnight Drive Homes", "volhey"),
        "spArtist2" to tr("c3", Source.SPOTIFY, "Tadow", "Masego", "FKJ Ensemble"),
        "spLong" to tr("c4", Source.SPOTIFY, "A Really Long Song Title That Keeps Going (Extended Club Remix)", "Artist With A Very Long Name"),
        "ytmShort" to tr("c5", Source.YOUTUBE_MUSIC, "натура", "volhey"),
        "scShort" to tr("c6", Source.SOUNDCLOUD, "натура", "volhey"),
        "localShort" to tr("c7", Source.LOCAL, "натура", "volhey"),
    )
    private val filler = (0 until 8).map { tr("f$it", Source.SPOTIFY, "Filler $it", "Someone") }

    @Suppress("UNCHECKED_CAST")
    private fun targets(): HashMap<String, Pair<Rect, () -> Unit>> =
        Demo::class.java.getDeclaredField("targets").apply { isAccessible = true }.get(Demo) as HashMap<String, Pair<Rect, () -> Unit>>

    private lateinit var scene: ImageComposeScene
    private lateinit var g: AppGraph
    private var img: Image? = null

    private fun frames(ms: Long) {
        val end = System.currentTimeMillis() + ms
        do { img = scene.render(System.nanoTime()); Thread.sleep(16) } while (System.currentTimeMillis() < end)
    }

    private fun click(at: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, at)
        frames(20)
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        frames(40)
        scene.sendPointerEvent(PointerEventType.Release, at, button = PointerButton.Primary)
        frames(60)
    }

    private fun shot(name: String) {
        val f = File(outDir, "$name.png")
        f.writeBytes(img!!.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun bitmap(): Bitmap = Bitmap.makeFromImage(img!!)
    private fun rgb(b: Bitmap, x: Int, y: Int): IntArray { val c = b.getColor(x, y); return intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255) }
    private fun isCover(p: IntArray) = p[1] < 80 && p[0] > 80 && p[2] > 110 && p[0] + p[2] > 300
    private fun isText(p: IntArray) = maxOf(p[0], p[1], p[2]) > 140 && maxOf(p[0], p[1], p[2]) - minOf(p[0], p[1], p[2]) < 45

    /** longest run of cover pixels along the column / row. */
    private fun run(b: Bitmap, fixed: Int, len: Int, vertical: Boolean): IntRange? {
        var best: IntRange? = null; var s = -1
        for (i in 0..len) {
            val on = i < len && isCover(if (vertical) rgb(b, fixed, i) else rgb(b, i, fixed))
            if (on && s < 0) s = i
            if (!on && s >= 0) { if (best == null || i - 1 - s > best.last - best.first) best = s..(i - 1); s = -1 }
        }
        return best?.takeIf { it.last - it.first > 30 }
    }

    data class Cover(val l: Int, val t: Int, val r: Int, val b: Int) { val w get() = r - l; val h get() = b - t }

    private fun cover(w: Int, h: Int): Cover? {
        val b = bitmap()
        val col = run(b, w / 2, h, true) ?: return null
        val cy = (col.first + col.last) / 2
        val row = run(b, cy, w, false) ?: return null
        // refine vertical at the cover's horizontal centre
        val col2 = run(b, (row.first + row.last) / 2, h, true) ?: col
        return Cover(row.first, col2.first, row.last, col2.last)
    }

    private fun expand() {
        repeat(3) {
            g.navigator.playerExpanded = false; frames(1200)
            targets().clear()
            g.navigator.playerExpanded = true; frames(1500)
            if (targets().containsKey("Like") && targets().containsKey("Queue")) return
        }
    }

    private fun play(t: Track) {
        g.player.playQueue(listOf(t) + filler, 0, 42_000, true, "QA")
        frames(300)
        g.player.dismissError()
    }

    private fun tg(n: String) = targets()[n]?.first

    /** returns "beside" | "above" | "?" ; logs issues */
    private fun checkLayout(label: String, w: Int, h: Int, t: Track): String {
        val c = cover(w, h)
        val like = tg("Like"); val notInt = tg("Not interested"); val comm = tg("Comments")
        if (c == null || like == null || notInt == null) { log("  [$label] ?? cover=$c like=$like notInt=$notInt"); return "?" }
        val colW = minOf(w, 640); val colL = (w - colW) / 2
        val metaTop = (like.center.y - 28).toInt(); val metaBot = (like.center.y + 28).toInt()
        val beside = c.b > metaTop
        val b = bitmap()
        // text pixels in the meta band left of the pill
        val pillL = (comm?.left ?: notInt.left).toInt() - 4
        var textMax = -1; var textMin = Int.MAX_VALUE; var textOnCover = 0
        for (y in maxOf(0, metaTop) until minOf(h, metaBot)) for (x in colL until pillL) {
            val p = rgb(b, x, y)
            if (isText(p)) {
                textMax = maxOf(textMax, x); textMin = minOf(textMin, x)
                if (x in c.l..c.r && y in c.t..c.b) textOnCover++
            }
        }
        val pillOverCover = beside && pillL < c.r
        val issues = mutableListOf<String>()
        if (textOnCover > 0) issues += "TEXT_ON_COVER($textOnCover px)"
        if (beside && textMax >= c.l) issues += "TEXT_RIGHT>=COVER_LEFT($textMax>=${c.l})"
        if (pillOverCover) issues += "PILL_OVER_COVER(pillL=$pillL coverR=${c.r})"
        if (!beside && c.b > metaTop) issues += "COVER_INTO_META"
        if (like.right > colL + colW || like.right > w) issues += "LIKE_CLIPPED"
        if (textMin < colL + 20) issues += "TEXT_LEFT_CLIPPED($textMin)"
        // would beside have fitted? (only meaningful in 'above' mode: hypothetical full cover)
        val textW = textMax - (colL + 24) + 1
        val comments = comm != null
        val expectBeside: Boolean? = if (beside) null else {
            val boxH = (metaBot - (c.t - 8)) // box top = cover top - 8 when height limited
            val heightLimited = c.w < colW - 48 - 2
            if (!heightLimited) false else {
                val side = minOf(colW - 48, boxH - 16)
                val margin = (colW - side) / 2
                !comments && textW + 34 <= margin && 124 <= margin
            }
        }
        val gap = if (beside) c.l - textMax else null
        val marginNow = c.l - colL
        log("  [$label] mode=${if (beside) "BESIDE" else "above"} cover=(${c.l},${c.t} ${c.w}x${c.h}) metaTop=$metaTop textX=$textMin..$textMax textW=$textW gapToCover=$gap pillL=$pillL comments=$comments margin=$marginNow" +
            (if (expectBeside == true) " MISSED_BESIDE(fit would have been ok)" else "") + (if (issues.isEmpty()) " OK" else " ISSUES=" + issues.joinToString(",")))
        return if (beside) "beside" else "above"
    }

    private fun sizes(): List<Pair<Int, Int>> = (System.getenv("QA_SZ") ?: "412x900,600x740,820x1180,500x800,700x900,450x700,360x800,360x640,540x900,640x900,480x900,560x900")
        .split(",").map { it.split("x").let { (a, b) -> a.toInt() to b.toInt() } }

    @Test
    fun run() {
        if (System.getenv("QA_G2") == null) return
        logF.writeText("")
        AppDirs.root = File(System.getProperty("java.io.tmpdir"), "nocturne-qag2-" + System.nanoTime()).apply { mkdirs() }
        Demo::class.java.getDeclaredField("enabled").apply { isAccessible = true }.setBoolean(Demo, true)
        g = AppGraph.init(DemoAudioEngine())
        g.settings.update { it.copy(onboarded = app.nocturne.ui.ONBOARDING, startupIntro = false, startupSound = false, lastSeenVersion = app.nocturne.BuildInfo.VERSION, designStyle = DesignStyle.GLASS, themeMode = ThemeMode.DARK) }
        val parts = (System.getenv("QA_PARTS") ?: "layout,clicks,styles").split(",")

        if ("layout" in parts) for ((w, h) in sizes()) {
            scene = ImageComposeScene(w, h, Density(1f)) { App() }
            try {
                g.navigator.selectTab(Screen.Home)
                log("== layout ${w}x$h ==")
                for ((name, t) in cases) {
                    play(t); expand()
                    val mode = checkLayout("$name ${w}x$h", w, h, t)
                    shot("L_${w}x${h}_$name")
                    // pane switch: queue, then lyrics, then back
                    if (name == "spShort" || name == "ytmShort") {
                        val q = tg("Queue")
                        if (q != null) {
                            val c0 = cover(w, h)
                            click(q.center); frames(700)
                            val c1 = cover(w, h)
                            shot("L_${w}x${h}_${name}_queue")
                            val like = tg("Like")
                            log("    queue pane: coverBefore=${c0 != null} coverAfter=${c1 != null} likeY=${like?.center?.y} ${if (c1 == null) "OK" else "QUEUE_PANE_NOT_SHOWN"}")
                            click(q.center); frames(700)
                            log("    back to artwork: cover=${cover(w, h) != null} mode=${checkLayout("$name back", w, h, t)}")
                        }
                        val ly = tg("Lyrics")
                        if (ly != null) {
                            click(ly.center); frames(600)
                            shot("L_${w}x${h}_${name}_lyrics")
                            val c1 = cover(w, h)
                            log("    lyrics click: coverAfter=${c1 != null} msg=${g.player.state.value.error}")
                            if (c1 == null) { click(ly.center); frames(700) }
                            g.player.dismissError()
                        }
                    }
                    if (name == "spShort" && w == 412) {
                        g.settings.update { it.copy(themeMode = ThemeMode.LIGHT) }; frames(900); shot("L_${w}x${h}_${name}_light")
                        g.settings.update { it.copy(themeMode = ThemeMode.DARK) }; frames(600)
                    }
                }
            } finally { scene.close() }
        }

        if ("clicks" in parts) for ((w, h) in (System.getenv("QA_CSZ") ?: "412x900,360x800,600x740,820x1180").split(",").map { it.split("x").let { (a, b) -> a.toInt() to b.toInt() } }) {
            scene = ImageComposeScene(w, h, Density(1f)) { App() }
            try {
                g.navigator.selectTab(Screen.Home)
                for (case in listOf("spShort", "scShort")) {
                    play(cases[case]!!); expand()
                    shot("C_${w}x${h}_$case")
                    clickTests("$case ${w}x$h", w, h)
                }
            } finally { scene.close() }
        }

        if ("styles" in parts) for ((w, h) in listOf(820 to 1180, 412 to 900, 600 to 740)) {
            scene = ImageComposeScene(w, h, Density(1f)) { App() }
            try {
                g.navigator.selectTab(Screen.Home)
                play(cases["spShort"]!!)
                for (st in listOf(DesignStyle.MATERIAL, DesignStyle.WINDOWS, DesignStyle.PIXEL, DesignStyle.GLASS)) {
                    g.settings.update { it.copy(designStyle = st) }; frames(400)
                    expand(); frames(400)
                    val ts = targets().filterValues { it.first.width > 0 }.mapValues { it.value.first }
                    val minL = ts.values.minOfOrNull { it.left }; val maxR = ts.values.maxOfOrNull { it.right }
                    log("style $st ${w}x$h targets L=$minL R=$maxR center=${if (minL != null && maxR != null) (minL + maxR) / 2 else null} (window center ${w / 2}) collapse=${ts["Collapse"]} like=${ts["Like"]} prev=${ts["Previous"]} next=${ts["Next"]}")
                    shot("S_${w}x${h}_${st.name.lowercase()}")
                }
                g.settings.update { it.copy(designStyle = DesignStyle.GLASS) }
            } finally { scene.close() }
        }
        log("done")
    }

    private data class St(val idx: Int, val pos: Long, val playing: Boolean, val shuffle: Boolean, val repeat: Any, val video: Boolean, val sheet: Boolean, val coverShown: Boolean, val lyricMsg: String?)

    private var W = 0; private var H = 0
    private fun st(): St {
        val s = g.player.state.value
        return St(s.index, s.positionMs, s.isPlaying, s.shuffle, s.repeat, g.settings.state.value.showVideo, targets().containsKey("sheet_close"), cover(W, H) != null, s.error)
    }

    private fun diff(a: St, b: St): Set<String> = buildSet {
        if (a.idx != b.idx) add("next")
        else if (b.pos < a.pos - 5_000) add("prev")
        if (a.playing != b.playing) add("play")
        if (a.shuffle != b.shuffle) add("shuffle")
        if (a.repeat != b.repeat) add("repeat")
        if (a.video != b.video) add("video")
        if (!a.sheet && b.sheet) add("eq")
        if (a.coverShown != b.coverShown || (a.lyricMsg == null && b.lyricMsg != null)) add("pane")
    }

    private fun reset() {
        val p = g.player
        targets()["sheet_close"]?.second?.invoke(); targets().remove("sheet_close")
        g.player.dismissError()
        if (p.state.value.index != 0) p.skipTo(0)
        frames(150)
        p.seekTo(60_000); if (!p.state.value.isPlaying) p.resume()
        if (p.state.value.shuffle) p.toggleShuffle()
        while (p.state.value.repeat != app.nocturne.player.RepeatMode.OFF) p.cycleRepeat()
        if (g.settings.state.value.showVideo) g.settings.update { it.copy(showVideo = false) }
        frames(500)
    }

    private fun probe(label: String, at: Offset, expect: String?) {
        reset()
        if (cover(W, H) == null) { // pane left open: go back
            tg("Queue")?.let { click(it.center); frames(600) }
            reset()
        }
        val a = st()
        click(at); frames(700)
        val b = st()
        val d = diff(a, b)
        val ok = if (expect == null) d.isEmpty() else d == setOf(expect)
        log(String.format("    %-34s at=(%4d,%4d) expect=%-8s got=%-20s %s", label, at.x.toInt(), at.y.toInt(), expect ?: "nothing", d.toString(), if (ok) "OK" else "FAIL"))
        if (b.coverShown != a.coverShown) { tg("Queue")?.let { click(it.center); frames(600) } }
    }

    private fun clickTests(label: String, w: Int, h: Int) {
        W = w; H = h
        log("== clicks $label ==")
        val acts = listOf("Show video", "Show artwork", "Equalizer and speed", "Lyrics", "Queue").mapNotNull { n -> tg(n)?.let { n to it } }.sortedBy { it.second.left }
        log("  actions(${acts.size}): " + acts.joinToString { "${it.first}=(${it.second.left.toInt()}..${it.second.right.toInt()}, ${it.second.top.toInt()}..${it.second.bottom.toInt()})" })
        val prev = tg("Previous"); val next = tg("Next"); val sh = tg("Shuffle"); val rep = tg("Repeat")
        log("  transport: shuffle=$sh prev=$prev next=$next repeat=$rep")
        val colW = minOf(w, 640); val colL = (w - colW) / 2
        if (rep != null && (rep.width < 45.5f || rep.right > colL + colW - 16)) log("  TRANSPORT_OVERFLOW: repeat=$rep width=${rep.width} capsuleRight=${colL + colW - 16}")
        if (sh != null && sh.width < 45.5f) log("  TRANSPORT_SHRINK shuffle=$sh")
        if (prev != null && prev.width < 67.5f) log("  PREV_SHRUNK $prev")
        if (next != null && next.width < 67.5f) log("  NEXT_SHRUNK $next")
        if (acts.size >= 2) {
            val sw = acts[1].second.center.x - acts[0].second.center.x
            val capL = colL + 16 + 6; val capR = colL + colW - 16 - 6
            log("  slice width=$sw expected=${(capR - capL).toFloat() / acts.size} firstSliceL=${acts[0].second.center.x - sw / 2} capL=$capL lastSliceR=${acts.last().second.center.x + sw / 2} capR=$capR")
            val expect = mapOf("Show video" to "video", "Show artwork" to "video", "Equalizer and speed" to "eq", "Lyrics" to "pane", "Queue" to "pane")
            for ((n, r) in acts) {
                val sl = r.center.x - sw / 2; val sr = r.center.x + sw / 2
                probe("$n slice-left-edge", Offset(sl + 3, r.center.y), expect[n])
                probe("$n slice-right-edge", Offset(sr - 3, r.center.y), expect[n])
                probe("$n above-pill", Offset(r.center.x, r.top - 5), expect[n])
                probe("$n below-pill", Offset(r.center.x, r.bottom + 5), expect[n])
            }
            // boundary between slices: just left/right of the dividing line
            for (i in 0 until acts.size - 1) {
                val bx = (acts[i].second.center.x + acts[i + 1].second.center.x) / 2
                probe("boundary ${acts[i].first}|-", Offset(bx - 1.5f, acts[i].second.center.y), expect[acts[i].first])
                probe("boundary -|${acts[i + 1].first}", Offset(bx + 1.5f, acts[i].second.center.y), expect[acts[i + 1].first])
            }
        }
        if (prev != null && next != null) {
            val tall = h > 680
            val d = if (tall) 70f else 60f
            val pc = Offset((prev.right + next.left) / 2, prev.center.y)
            val icon = 18f
            probe("prev 8px left of icon", Offset(prev.center.x - icon - 8, prev.center.y), "prev")
            probe("prev 8px right of icon", Offset(prev.center.x + icon + 8, prev.center.y), "prev")
            probe("prev 8px above icon", Offset(prev.center.x, prev.center.y - icon - 8), "prev")
            probe("prev 8px below icon", Offset(prev.center.x, prev.center.y + icon + 8), "prev")
            probe("next 8px left of icon", Offset(next.center.x - icon - 8, next.center.y), "next")
            probe("next 8px right of icon", Offset(next.center.x + icon + 8, next.center.y), "next")
            probe("next 8px above icon", Offset(next.center.x, next.center.y - icon - 8), "next")
            probe("play 8px left of circle", Offset(pc.x - d / 2 - 8, pc.y), "play")
            probe("play 8px right of circle", Offset(pc.x + d / 2 + 8, pc.y), "play")
            probe("play 8px above circle", Offset(pc.x, pc.y - d / 2 - 8), "play")
            probe("play 8px below circle", Offset(pc.x, pc.y + d / 2 + 8), "play")
            val pl = pc.x - (d + 20) / 2; val pr = pc.x + (d + 20) / 2
            log("    gaps: prev.right=${prev.right} playBox=$pl..$pr next.left=${next.left} shuffle.right=${sh?.right} repeat.left=${rep?.left}")
            probe("prev box right edge-1", Offset(prev.right - 1, prev.center.y), "prev")
            probe("play box left edge+1", Offset(pl + 1, pc.y), "play")
            probe("play box right edge-1", Offset(pr - 1, pc.y), "play")
            probe("next box left edge+1", Offset(next.left + 1, next.center.y), "next")
            if (pl - prev.right > 2) probe("gap prev|play", Offset((prev.right + pl) / 2, pc.y), null)
            if (next.left - pr > 2) probe("gap play|next", Offset((pr + next.left) / 2, pc.y), null)
            if (sh != null) {
                probe("shuffle centre", sh.center, "shuffle")
                probe("prev box left edge+1", Offset(prev.left + 1, prev.center.y), "prev")
            }
            if (rep != null) { probe("repeat centre", rep.center, "repeat"); probe("next box right edge-1", Offset(next.right - 1, next.center.y), "next") }
        }
    }
}
