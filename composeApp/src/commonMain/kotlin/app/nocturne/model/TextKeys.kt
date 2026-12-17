package app.nocturne.model

// \p{L} isn't a known class in Kotlin/Native's regex, so letters/digits are checked by hand
private val numberCats = setOf(CharCategory.DECIMAL_DIGIT_NUMBER, CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER)

fun Char.isWordChar(): Boolean = isLetter() || category in numberCats

/** Every run of chars that aren't letters/digits (or [keep]) becomes [with]. */
fun String.collapseNonWord(with: String = "", keep: Char? = null): String {
    val sb = StringBuilder(length)
    var gap = false
    for (c in this) {
        if (c.isWordChar() || c == keep) {
            if (gap && sb.isNotEmpty()) sb.append(with)
            gap = false
            sb.append(c)
        } else gap = true
    }
    return sb.toString()
}

/** Drops everything but letters, digits and [keep]. */
fun String.onlyWordChars(keep: Char? = null): String = filter { it.isWordChar() || it == keep }

fun String.words(): List<String> = collapseNonWord(" ").split(' ').filter { it.isNotEmpty() }

/** [w] stands on its own here: not glued to letters on either side. */
fun String.hasStandalone(w: String): Boolean {
    var i = indexOf(w)
    while (i >= 0) {
        val before = i == 0 || !this[i - 1].isLetter()
        val after = i + w.length >= length || !this[i + w.length].isLetter()
        if (before && after) return true
        i = indexOf(w, i + 1)
    }
    return false
}
