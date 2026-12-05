package app.nocturne.ui.theme

import androidx.compose.ui.text.font.FontFamily

/** A font the user can pick; [scale] evens out fonts that run very large or very small. */
data class AppFont(val key: String, val label: String, val file: String? = null, val scale: Float = 1f)

object FontPack {
    val all = listOf(
        AppFont("default", "Default"),
        AppFont("serif", "Serif"),
        AppFont("mono", "Monospace"),
        AppFont("cursive", "Handwritten"),
        AppFont("minecraft", "Minecraft"),
        AppFont("unbounded", "Unbounded", "unbounded.ttf", 0.9f),
        AppFont("comfortaa", "Comfortaa", "comfortaa.ttf"),
        AppFont("nunito", "Nunito", "nunito.ttf"),
        AppFont("russo", "Russo One", "russo.ttf"),
        AppFont("jetbrains", "JetBrains Mono", "jetbrains.ttf", 0.95f),
        AppFont("rubikmono", "Rubik Mono", "rubikmono.ttf", 0.82f),
        AppFont("glitch", "Glitch", "glitch.ttf", 0.92f),
        AppFont("pixel", "Pixel", "pressstart.ttf", 0.7f),
        AppFont("caveat", "Caveat", "caveat.ttf", 1.15f),
        AppFont("neucha", "Neucha", "neucha.ttf", 1.05f),
        AppFont("marck", "Marck Script", "marck.ttf", 1.1f),
        AppFont("pacifico", "Pacifico", "pacifico.ttf", 0.92f),
        AppFont("lobster", "Lobster", "lobster.ttf"),
        AppFont("amatic", "Amatic", "amatic.ttf", 1.25f),
    )

    fun of(key: String) = all.firstOrNull { it.key == key } ?: all.first()

    private val cache = HashMap<String, FontFamily?>()

    /** The upright regular Monocraft we ship; the one CI used to fetch could come out italic. */
    fun monocraft(): FontFamily? = cache.getOrPut("monocraft.ttf") { runCatching { bundledFont("monocraft.ttf") }.getOrNull() }

    fun family(key: String): FontFamily? {
        val f = of(key).file ?: return null
        return cache.getOrPut(f) { runCatching { bundledFont(f) }.getOrNull() }
    }
}

/** Loads a font shipped in fontpack/fonts, or null when it isn't bundled. */
expect fun bundledFont(file: String): FontFamily?
