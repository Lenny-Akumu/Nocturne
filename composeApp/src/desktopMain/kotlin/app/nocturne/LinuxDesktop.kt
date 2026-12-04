package app.nocturne

import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.system.exitProcess

val isLinux: Boolean = System.getProperty("os.name").orEmpty().startsWith("Linux", ignoreCase = true)

internal object LinuxDesktop {
    private val tilers = listOf(
        "niri", "hyprland", "sway", "river", "wayfire", "labwc", "dwl", "mango", "scroll", "qtile",
        "bspwm", "dwm", "xmonad", "herbstluftwm", "leftwm", "spectrwm", "lg3d",
    )

    // niri / Hyprland / Sway and X tilers don't reparent: without this AWT keeps the content at its first size inside a bigger frame
    fun needsNonReparenting(): Boolean {
        val env = System.getenv()
        if (env["NOCTURNE_NONREPARENTING"] == "0") return false
        if (env["NOCTURNE_NONREPARENTING"] == "1") return true
        if (listOf("NIRI_SOCKET", "HYPRLAND_INSTANCE_SIGNATURE", "SWAYSOCK").any { !env[it].isNullOrEmpty() }) return true
        val desktop = listOf("XDG_CURRENT_DESKTOP", "XDG_SESSION_DESKTOP", "DESKTOP_SESSION").joinToString(":") { env[it].orEmpty() }.lowercase()
        return tilers.any { it in desktop }
    }

    /** The JDK reads this variable only from the real environment, so start once more with it set. */
    fun relaunchIfNeeded(args: Array<String>) {
        if (!isLinux || System.getenv("_JAVA_AWT_WM_NONREPARENTING") != null || System.getenv("NOCTURNE_RELAUNCHED") != null) return
        if (args.any { it.startsWith("--smoke-test") } || !needsNonReparenting()) return
        val launcher = app.nocturne.data.appInstallDir()?.let { File(it, "bin/Nocturne") }?.takeIf { it.canExecute() }
        val info = ProcessHandle.current().info()
        val argv = if (launcher != null) listOf(launcher.absolutePath) + args
        else listOf(info.command().orElse(null) ?: return) + info.arguments().map { it.toList() }.orElse(emptyList())
        runCatching {
            val pb = ProcessBuilder(argv).inheritIO()
            pb.environment()["_JAVA_AWT_WM_NONREPARENTING"] = "1"
            pb.environment()["NOCTURNE_RELAUNCHED"] = "1"
            pb.environment().keys.removeIf { it.startsWith("_JPACKAGE") }
            pb.start()
        }.onSuccess { exitProcess(0) }
    }

    /** Xft.dpi is what KDE, xwayland-satellite and most setups use to tell X apps the scale; the JDK only reads GDK_SCALE. */
    fun applyScale() {
        if (!isLinux || System.getProperty("sun.java2d.uiScale") != null) return
        val forced = System.getenv("NOCTURNE_SCALE")?.toDoubleOrNull()
        val scale = forced ?: if (System.getenv("GDK_SCALE") != null) null else xftScale()
        scale?.takeIf { it in 0.5..4.0 && (forced != null || it >= 1.2) }?.let { System.setProperty("sun.java2d.uiScale", it.toString()) }
    }

    private fun xftScale(): Double? = runCatching {
        val p = ProcessBuilder("xrdb", "-query").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(2, TimeUnit.SECONDS)) { p.destroy(); return null }
        val dpi = Regex("""Xft\.dpi:\s*([\d.]+)""").find(out)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
        Math.round(dpi / 96.0 * 4) / 4.0
    }.getOrNull()

    /** Menu entry, icon and nocturne:// links for the plain tar.gz; a distro package ships its own entry. */
    @Synchronized
    fun integrate(key: String, images: List<BufferedImage>) {
        if (!isLinux) return
        runCatching {
            if (File("/usr/share/applications/nocturne.desktop").exists()) return
            val root = app.nocturne.data.appInstallDir()?.let(::File) ?: return
            val bin = File(root, "bin/Nocturne").takeIf { it.canExecute() } ?: return
            val home = System.getProperty("user.home")
            val dataHome = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share"
            val apps = File(dataHome, "applications").apply { mkdirs() }

            val slug = key.lowercase().replace(Regex("[^a-z0-9]+"), "-")
            val icon = File(AppDirs.root, "icon-$slug.png")
            if (!icon.exists()) {
                val best = images.maxByOrNull { it.width } ?: javaClass.classLoader.getResourceAsStream("nocturne.png")?.use(ImageIO::read)
                best?.let { ImageIO.write(it, "png", icon) }
            }
            AppDirs.root.listFiles { f -> f.name.startsWith("icon-") && f.name.endsWith(".png") && f != icon }?.forEach { it.delete() }

            val entry = """
                [Desktop Entry]
                Type=Application
                Name=Nocturne
                GenericName=Music Player
                Comment=YouTube Music, Spotify and SoundCloud in one player
                Exec="${bin.absolutePath}" %u
                Icon=${icon.absolutePath}
                Terminal=false
                Categories=AudioVideo;Audio;Player;Music;
                Keywords=music;player;youtube;spotify;soundcloud;
                MimeType=x-scheme-handler/nocturne;
                StartupWMClass=app-nocturne-MainKt
                StartupNotify=false
            """.trimIndent() + "\n"
            val file = File(apps, "nocturne.desktop")
            if (file.takeIf { it.exists() }?.readText() == entry) return
            val fresh = !file.exists()
            file.writeText(entry)
            run("update-desktop-database", apps.absolutePath)
            if (fresh) run("xdg-mime", "default", "nocturne.desktop", "x-scheme-handler/nocturne")
        }
    }

    private fun run(vararg cmd: String) = runCatching {
        ProcessBuilder(*cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor(5, TimeUnit.SECONDS)
    }
}
