package app.nocturne.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame

@Composable
actual fun rememberFilePicker(extensions: Set<String>, multiple: Boolean, onPicked: (List<Pair<String, ByteArray>>) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val cb = rememberUpdatedState(onPicked)
    return {
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                val dialog = FileDialog(null as Frame?, "Choose file", FileDialog.LOAD).apply {
                    isMultipleMode = multiple
                    setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in extensions }
                    file = extensions.joinToString(";") { "*.$it" }
                    isVisible = true
                }
                dialog.files.orEmpty().mapNotNull { f -> runCatching { f.name to f.readBytes() }.getOrNull() }
            }
            if (files.isNotEmpty()) cb.value(files)
        }
    }
}

actual fun unzip(bytes: ByteArray, maxTotal: Long): Map<String, ByteArray>? = jvmUnzip(bytes, maxTotal)

internal fun jvmUnzip(bytes: ByteArray, maxTotal: Long): Map<String, ByteArray>? = runCatching {
    val out = LinkedHashMap<String, ByteArray>()
    var total = 0L
    java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
        while (true) {
            val e = zip.nextEntry ?: break
            if (e.isDirectory) continue
            val data = zip.readBytes()
            total += data.size
            if (total > maxTotal) break
            out[e.name] = data
        }
    }
    out
}.getOrNull()
