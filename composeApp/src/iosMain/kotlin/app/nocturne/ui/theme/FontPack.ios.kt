package app.nocturne.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
actual fun bundledFont(file: String): FontFamily? {
    val path = NSBundle.mainBundle.pathForResource(file.substringBeforeLast('.'), file.substringAfterLast('.'), "fonts") ?: return null
    val data = NSData.create(contentsOfFile = path) ?: return null
    val bytes = ByteArray(data.length.toInt()).also { out -> if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) } }
    return FontFamily(Font(file, bytes))
}
