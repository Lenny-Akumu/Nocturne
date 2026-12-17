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
    private val samples = listOf("Shut Up And Drive", "34+35 Remix (feat. Doja Cat)", "  Петрик — П'яточок!! ", "伤心剖半 2", "Ⅻ²café", "", "!!!", "a_b-c")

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
        assertEquals(listOf("я", "тебе", "2"), "я, тебе — 2!".words())
    }

    // iOS regex has no \p{L}: one such pattern stopped every song there
    @Test fun noUnicodeClassesOutsideJvm() {
        val root = File("src")
        val bad = listOf("commonMain", "iosMain").flatMap { File(root, it).walk().filter { f -> f.extension == "kt" }.toList() }
            .filter { f -> f.readLines().any { l -> !l.trimStart().startsWith("//") && Regex("""\\\\?p\{""").containsMatchIn(l) } }
        assertTrue(bad.isEmpty(), "\\p{..} isn't supported by Kotlin/Native regex: $bad")
    }
}
