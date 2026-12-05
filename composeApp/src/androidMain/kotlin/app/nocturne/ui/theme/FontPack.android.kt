package app.nocturne.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import app.nocturne.AndroidContext

actual fun bundledFont(file: String): FontFamily? {
    val assets = AndroidContext.app.assets
    if (assets.list("fonts")?.contains(file) != true) return null
    return FontFamily(Font("fonts/$file", assets))
}
