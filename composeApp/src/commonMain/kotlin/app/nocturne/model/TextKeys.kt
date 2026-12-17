package app.nocturne.model

// \p{L} isn't a known class in Kotlin/Native's regex, so letters/digits are checked by hand
private val numberCats = setOf(CharCategory.DECIMAL_DIGIT_NUMBER, CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER)

fun Char.isWordChar(): Boolean = isLetter() || category in numberCats

// outside the BMP there's no category lookup in common code: keep "fancy text" (𝐛𝐨𝐥𝐝, 𝓈𝒸𝓇𝒾𝓅𝓉) and CJK extensions,
// drop the rest (emoji, symbols, a few historic scripts)
private val mathSymbols = setOf(0x1D6C1, 0x1D6DB, 0x1D6FB, 0x1D715, 0x1D735, 0x1D74F, 0x1D76F, 0x1D789, 0x1D7A9, 0x1D7C3)

private fun bigWord(cp: Int, digits: Boolean) = when (cp) {
    in 0x1D400..0x1D7CB -> cp !in mathSymbols
    in 0x1D7CE..0x1D7FF, in 0x1F100..0x1F10C -> digits
    in 0x20000..0x3FFFF -> true
    else -> false
}

private fun String.pairAt(i: Int) = this[i].isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()

private fun String.wordAt(i: Int, digits: Boolean): Boolean =
    if (pairAt(i)) bigWord(0x10000 + ((this[i].code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00), digits)
    else if (digits) this[i].isWordChar() else this[i].isLetter()

private fun String.collapse(with: String, keep: Char?, digits: Boolean): String {
    val sb = StringBuilder(length)
    var gap = false
    var i = 0
    while (i < length) {
        val n = if (pairAt(i)) 2 else 1
        if (wordAt(i, digits) || this[i] == keep) {
            if (gap && sb.isNotEmpty()) sb.append(with)
            gap = false
            sb.appendRange(this, i, i + n)
        } else gap = true
        i += n
    }
    return sb.toString()
}

/** Every run of chars that aren't letters/digits (or [keep]) becomes [with]. */
fun String.collapseNonWord(with: String = "", keep: Char? = null): String = collapse(with, keep, true)

/** Drops everything but letters, digits and [keep]. */
fun String.onlyWordChars(keep: Char? = null): String = collapse("", keep, true)

/** Runs of letters; digits split words like everything else. */
fun String.words(): List<String> = collapse(" ", null, false).split(' ').filter { it.isNotEmpty() }

/** [w] stands on its own here: not glued to letters on either side. */
fun String.hasStandalone(w: String): Boolean {
    var i = indexOf(w)
    while (i >= 0) {
        val before = i == 0 || !wordAt(if (i >= 2 && pairAt(i - 2)) i - 2 else i - 1, digits = false)
        val after = i + w.length >= length || !wordAt(i + w.length, digits = false)
        if (before && after) return true
        i = indexOf(w, i + 1)
    }
    return false
}
