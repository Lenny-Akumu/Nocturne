package app.nocturne.data

import app.nocturne.model.collapseNonWord
import app.nocturne.model.hasStandalone
import app.nocturne.model.onlyWordChars
import app.nocturne.model.words
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextKeysTest {
    private val samples = listOf("Shut Up And Drive", "34+35 Remix (feat. Doja Cat)", "  Петрик — П'яточок!! ", "伤心剖半 2", "Ⅻ²café", "", "!!!", "a_b-c",
        "𝐒𝐥𝐨𝐰𝐞𝐝 + 𝐑𝐞𝐯𝐞𝐫𝐛 𝟐𝟎𝟐𝟒", "𝓁𝑜𝓋𝑒 𝓈𝑜𝓃𝑔", "𠮷野家🔥", "🔥🔥 fire 🎵", "cafe\u0301 ∇𝛁", "٣ ١٢ ¾", "x\uD800y\uDC00z", "--a--", "_x_")

    @Test fun sameAsJvmRegex() = samples.forEach { s ->
        assertEquals(s.replace(Regex("[^\\p{L}\\p{N}]"), ""), s.onlyWordChars(), s)
        assertEquals(s.replace(Regex("[^\\p{L}\\p{N} ]"), ""), s.onlyWordChars(' '), s)
        assertEquals(s.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim(), s.collapseNonWord(" "), s)
        assertEquals(s.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_'), s.collapseNonWord("_"), s)
    }

    @Test fun standaloneWords() {
        assertTrue("song (live)".hasStandalone("live"))
        assertFalse("alive".hasStandalone("live"))
        assertTrue("edit".hasStandalone("edit"))
        assertEquals(listOf("я", "тебе"), "я, тебе — 2!".words())
    }

    private fun oldTag(s: String, w: String) = Regex("(^|[^\\p{L}])" + Regex.escape(w) + "($|[^\\p{L}])").containsMatchIn(s)

    @Test fun standaloneSameAsJvmRegex() {
        val ws = listOf("live", "edit", "radio edit", "8d", "mix")
        listOf("live", "alive", "live2", "2live", "song - live", "olive live", "radio edit", "radio editor", "8d audio",
            "remix mix", "live𝐒", "𝐒live", "édit", "🔥live🔥", "liveé", "mixed mix").forEach { s ->
            ws.forEach { w -> assertEquals(oldTag(s, w), s.hasStandalone(w), "$s / $w") }
        }
    }

    @Test fun wordsSameAsOldSplit() = (samples + listOf("тебя2", "ночь1 город", "сердце_нет")).forEach { s ->
        assertEquals(s.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }, s.words(), s)
    }

    // every code point on its own; outside the BMP only the ranges titles actually use
    @Test fun codePointsSameAsJvmRegex() {
        val ranges = listOf(0..0xFFFF, 0x1D400..0x1D7FF, 0x1F000..0x1FAFF, 0x20000..0x2A6DF)
        for (cp in ranges.asSequence().flatten()) {
            if (cp in 0xD800..0xDFFF || !Character.isDefined(cp)) continue
            val s = "a" + String(Character.toChars(cp)) + "1"
            assertEquals(s.replace(Regex("[^\\p{L}\\p{N}]"), ""), s.onlyWordChars(), "U+%X".format(cp))
            assertEquals(s.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }, s.words(), "U+%X".format(cp))
        }
    }

    // iOS regex has no \p{L}: one such pattern stopped every song there
    @Test fun noUnicodeClassesOutsideJvm() {
        val root = File("src")
        val bad = listOf("commonMain", "iosMain").flatMap { File(root, it).walk().filter { f -> f.extension == "kt" }.toList() }
            .filter { f -> f.readLines().any { l -> !l.trimStart().startsWith("//") && Regex("""\\\\?p\{""").containsMatchIn(l) } }
        assertTrue(bad.isEmpty(), "\\p{..} isn't supported by Kotlin/Native regex: $bad")
    }
}
