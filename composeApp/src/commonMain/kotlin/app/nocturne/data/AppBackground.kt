package app.nocturne.data

import app.nocturne.FileStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// User-picked app background (JPEG or animated GIF), kept on disk as base64.
@OptIn(ExperimentalEncodingApi::class)
object AppBackground {
    private const val FILE = "app_background.b64"
    private val _state = MutableStateFlow(runCatching { FileStore.read(FILE)?.let { Base64.decode(it) } }.getOrNull())
    val state: StateFlow<ByteArray?> = _state.asStateFlow()

    private const val CROP = "app_background_crop.txt"
    private val _crop = MutableStateFlow(runCatching {
        FileStore.read(CROP)?.split(',')?.map { it.toFloat() }?.let { (z, x, y) -> Crop(z, x, y) }
    }.getOrNull() ?: Crop())
    /** Which part of the image shows: kept apart from Settings so dragging only redraws the background. */
    val crop: StateFlow<Crop> = _crop.asStateFlow()

    fun set(bytes: ByteArray) {
        FileStore.write(FILE, Base64.encode(bytes))
        _state.value = bytes
        setCrop(Crop(), save = true)
    }

    fun clear() {
        FileStore.delete(FILE)
        FileStore.delete(CROP)
        _state.value = null
        _crop.value = Crop()
    }

    fun setCrop(c: Crop, save: Boolean) {
        _crop.value = c
        if (save) FileStore.write(CROP, "${c.zoom},${c.x},${c.y}")
    }

    data class Crop(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f)
}
