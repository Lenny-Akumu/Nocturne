package app.nocturne.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font

actual fun bundledFont(file: String): FontFamily? =
    Thread.currentThread().contextClassLoader.getResourceAsStream("fonts/$file")?.use { FontFamily(Font(file, it.readBytes())) }
