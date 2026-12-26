package app.nocturne.data

import kotlinx.coroutines.withContext
import app.nocturne.FileStore
import app.nocturne.model.ResolvedStream
import app.nocturne.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class DownloadEntry(val track: Track, val path: String, val bytes: Long = 0)

expect fun downloadsDir(): String
expect fun fileUri(path: String): String
expect fun deleteFile(path: String)
expect fun fileExists(path: String): Boolean
expect fun moveFile(from: String, to: String): Boolean
expect suspend fun downloadToFile(url: String, path: String, onProgress: (Float) -> Unit): Long

/**
 * Puts a copy of [file] (the song's audio, extension [ext]) where the user keeps files:
 * desktop asks where and converts to MP3, Android saves into Music/Nocturne, iOS opens the share sheet.
 * Returns where it went, or null when the user cancelled.
 */
expect suspend fun exportAudio(track: Track, file: String, ext: String): String?

/** What the export menu item says on this platform. */
expect val exportLabel: String

class Downloads(
    private val scope: CoroutineScope,
    private val parallel: Int = 2,
    // a new link when the first one has expired (403) mid-way
    private val refresh: (suspend (Track) -> ResolvedStream)? = null,
    private val resolve: suspend (Track) -> ResolvedStream,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow(load())
    val items: StateFlow<Map<String, DownloadEntry>> = _items.asStateFlow()
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()
    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors.asStateFlow()
    // one queue, a fixed number of workers: a 5000-song list is 5000 entries, not 5000 coroutines
    private val queue = Channel<Track>(Channel.UNLIMITED)
    private val saver = Persist(FILE, 1500) { json.encodeToString(ListSerializer(DownloadEntry.serializer()), _items.value.values.toList()) }

    init {
        repeat(parallel) { scope.launch(Dispatchers.Default) { for (track in queue) fetch(track) } }
    }

    private fun load(): Map<String, DownloadEntry> =
        FileStore.read(FILE)?.let { runCatching { json.decodeFromString(ListSerializer(DownloadEntry.serializer()), it) }.getOrNull() }
            .orEmpty().filter { fileExists(it.path) }.associateBy { it.track.key }

    fun uriFor(track: Track): String? = _items.value[track.key]?.let { fileUri(it.path) }

    fun isDownloaded(track: Track) = _items.value.containsKey(track.key)

    /** Queued or downloading right now. */
    fun isPending(track: Track) = track.key in _progress.value

    /** Queues what isn't on the device or on its way yet; returns how many were newly queued. */
    fun enqueue(tracks: List<Track>): Int {
        val have = _items.value
        val wanted = tracks.distinctBy { it.key }.filter { it.key !in have }
        if (wanted.isEmpty()) return 0
        var added: List<Track> = emptyList()
        // claiming keys and marking them queued is one atomic step, so a key is never fetched twice at once
        _progress.update { cur ->
            added = wanted.filter { it.key !in cur }
            if (added.isEmpty()) cur else cur + added.associate { it.key to 0f }
        }
        if (added.isEmpty()) return 0
        val keys = added.mapTo(HashSet()) { it.key }
        if (_errors.value.keys.any { it in keys }) _errors.update { it - keys }
        added.forEach { queue.trySend(it) }
        return added.size
    }

    private suspend fun fetch(track: Track) {
        runCatching {
            try { save(track, resolve(track)) }
            catch (e: Throwable) {
                val again = refresh
                if (e.isCancellation() || again == null || e is PreviewOnlyDownload) throw e
                save(track, again(track))
            }
        }.onFailure { e -> if (!e.isCancellation()) _errors.update { it + (track.key to (e.userMessage() ?: "Download failed")) } }
        _progress.update { it - track.key }
    }

    private class PreviewOnlyDownload(msg: String) : IllegalStateException(msg)

    private suspend fun save(track: Track, stream: ResolvedStream) {
        run {
            if (stream.isHls) error("Streaming-only track")
            if (stream.preview) throw PreviewOnlyDownload(previewOnly())
            val ext = when {
                stream.mimeType?.contains("webm") == true -> "webm"
                stream.mimeType?.contains("mp4") == true || stream.mimeType?.contains("m4a") == true -> "m4a"
                stream.mimeType?.contains("mpeg") == true -> "mp3"
                stream.mimeType?.contains("ogg") == true -> "ogg"
                else -> "audio"
            }
            val safe = track.key.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(120)
            val path = "${downloadsDir()}/$safe.$ext"
            var shown = 0L
            val bytes = downloadToFile(stream.url, path) { p ->
                // a few updates a second are plenty for a progress ring
                val now = app.nocturne.nowMillis()
                if (now - shown >= PROGRESS_MS) { shown = now; _progress.update { if (track.key in it) it + (track.key to p) else it } }
            }
            _items.update { it + (track.key to DownloadEntry(track, path, bytes)) }
            saver.schedule()
        }
    }

    /** Moves every downloaded file into [dir]; returns how many moved. */
    suspend fun moveAll(dir: String, onProgress: (Int, Int) -> Unit = { _, _ -> }): Int = withContext(Dispatchers.Default) {
        val all = _items.value.values.toList()
        var moved = 0
        all.forEachIndexed { i, e ->
            val target = dir.trimEnd('/', '\\') + "/" + e.path.substringAfterLast('/').substringAfterLast('\\')
            if (target != e.path && moveFile(e.path, target)) {
                moved++
                _items.update { it + (e.track.key to e.copy(path = target)) }
            }
            onProgress(i + 1, all.size)
        }
        saver.schedule()
        saver.flush()
        moved
    }

    /** A copy of the song as a regular file outside the app, for other players and devices. */
    fun export(track: Track, toast: (String) -> Unit) {
        scope.launch(Dispatchers.Default) {
            runCatching {
                toast(app.nocturne.i18n.t("Saving “%s”…", track.title))
                val have = _items.value[track.key]
                val (file, ext, temp) = if (have != null) Triple(have.path, have.path.substringAfterLast('.', "m4a"), false) else {
                    val stream = resolve(track)
                    if (stream.isHls) error(app.nocturne.i18n.t("This song can only be streamed"))
                    if (stream.preview) throw PreviewOnlyDownload(previewOnly())
                    val ext = extFor(stream.mimeType)
                    val tmp = "${downloadsDir()}/export-${track.key.hashCode().toUInt()}.$ext"
                    downloadToFile(stream.url, tmp) { }
                    Triple(tmp, ext, true)
                }
                val where = try { exportAudio(track, file, ext) } finally { if (temp && ext != "keep") runCatching { deleteFile(file) } }
                if (where != null) toast(app.nocturne.i18n.t("Saved: %s", where))
            }.onFailure { e -> e.userMessage()?.let { toast(app.nocturne.i18n.t("Couldn't save the file") + ": " + it) } }
        }
    }

    // a 30 s preview saved as the song would be worse than nothing
    private fun previewOnly() = app.nocturne.i18n.t("Only a 30-second preview is available, not the full song")

    private fun extFor(mime: String?) = when {
        mime?.contains("webm") == true -> "webm"
        mime?.contains("mp4") == true || mime?.contains("m4a") == true -> "m4a"
        mime?.contains("mpeg") == true -> "mp3"
        mime?.contains("ogg") == true -> "ogg"
        else -> "m4a"
    }

    fun remove(track: Track) {
        _items.value[track.key]?.let { deleteFile(it.path) }
        _items.update { it - track.key }
        saver.schedule()
    }

    fun totalBytes(): Long = _items.value.values.sumOf { it.bytes }

    companion object {
        private const val FILE = "downloads.json"
        private const val PROGRESS_MS = 250L
    }
}
