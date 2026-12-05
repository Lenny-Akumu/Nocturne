package app.nocturne.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberFilePicker(extensions: Set<String>, multiple: Boolean, onPicked: (List<Pair<String, ByteArray>>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cb = rememberUpdatedState(onPicked)
    fun read(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        } ?: uri.lastPathSegment ?: "file"
                        name to context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    }.getOrNull()
                }
            }
            if (files.isNotEmpty()) cb.value(files)
        }
    }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> read(listOfNotNull(uri)) }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> read(uris) }
    val mimes = arrayOf("*/*")
    return { if (multiple) many.launch(mimes) else one.launch(mimes) }
}

actual fun unzip(bytes: ByteArray, maxTotal: Long): Map<String, ByteArray>? = runCatching {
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
