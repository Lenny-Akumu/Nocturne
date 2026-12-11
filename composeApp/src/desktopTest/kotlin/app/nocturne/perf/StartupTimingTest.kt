package app.nocturne.perf

import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.player.DemoAudioEngine
import kotlin.test.Test

// STARTUP_TIMING=1: how long building the app graph takes (what the first frame waits for).
class StartupTimingTest {
    @Test
    fun graph() {
        if (System.getenv("STARTUP_TIMING") == null) return
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-startup-" + System.nanoTime()).apply { mkdirs() }
        // STARTUP_TIMING=off: the same with Quick start switched off
        if (System.getenv("STARTUP_TIMING") == "off") java.io.File(AppDirs.root, "settings.json").writeText("""{"features": {"QUICK_START": false}}""")
        var ms = 0L
        javax.swing.SwingUtilities.invokeAndWait {
            val t0 = System.nanoTime()
            AppGraph.init(DemoAudioEngine())
            ms = (System.nanoTime() - t0) / 1_000_000
        }
        println("STARTUP graph ${ms} ms (quick start ${System.getenv("STARTUP_TIMING") != "off"})")
    }
}
