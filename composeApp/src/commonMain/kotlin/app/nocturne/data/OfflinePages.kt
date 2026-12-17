package app.nocturne.data

import app.nocturne.FileStore
import app.nocturne.i18n.t
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Track
import app.nocturne.model.isOnline
import app.nocturne.sha1Hex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
private class SavedPage(val ref: CollectionRef, val tracks: List<Track>, val description: String? = null)

/** One saved list. Pinned: downloaded for offline (or has songs on the device), never evicted. */
@Serializable
data class OfflineEntry(val ref: CollectionRef, val pinned: Boolean = false)

/** Last loaded copy of playlists and albums, so they open in order without a connection. */
object OfflinePages {
    private const val INDEX = "offline_pages.json"
    private const val MAX = 300
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + Errors.handler)

    private val _entries = MutableStateFlow<List<OfflineEntry>>(emptyList())
    /** Most recently opened first. */
    val entries: StateFlow<List<OfflineEntry>> = _entries.asStateFlow()

    // the index is read once, off the main thread; changes wait for it so they never overwrite it
    private val ready: Deferred<Unit> = scope.async { _entries.value = readIndex() }

    // one writer that always writes the latest index
    private val saver = Persist(INDEX, 300) { json.encodeToString(ListSerializer(OfflineEntry.serializer()), _entries.value) }

    // song keys per saved list, so the Downloads tab counts without re-reading the pages
    private val keyCache = mutableMapOf<String, Set<String>>()
    private val cacheLock = SyncLock()

    fun keeps(ref: CollectionRef) = ref.type == CollectionType.PLAYLIST || ref.type == CollectionType.ALBUM

    private fun file(ref: CollectionRef) = "page_${sha1Hex(ref.key)}.json"

    private fun readIndex(): List<OfflineEntry> {
        val text = FileStore.read(INDEX) ?: return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(OfflineEntry.serializer()), text) }.getOrNull()
            // older index: plain refs
            ?: runCatching { json.decodeFromString(ListSerializer(CollectionRef.serializer()), text).map { OfflineEntry(it) } }.getOrNull()
            ?: emptyList()
    }

    private fun downloadedNow(): Set<String> =
        if (app.nocturne.AppGraph.ready) runCatching { app.nocturne.AppGraph.instance.downloads.items.value.keys }.getOrDefault(emptySet()) else emptySet()

    /** Saves [page] under [as_]; [pin] when the user asked for it offline. Lists with downloaded songs pin themselves. */
    suspend fun save(page: CollectionPage, as_: CollectionRef = page.ref, pin: Boolean = false, downloaded: Set<String> = downloadedNow()) {
        if (!keeps(as_) || page.tracks.isEmpty()) return
        ready.await()
        runCatching {
            val ref = as_.copy(title = page.ref.title.ifBlank { as_.title }, artworkUrl = page.ref.artworkUrl ?: as_.artworkUrl, subtitle = page.ref.subtitle ?: as_.subtitle)
            FileStore.write(file(ref), json.encodeToString(SavedPage.serializer(), SavedPage(ref, page.tracks, page.description)))
            val keys = page.tracks.mapTo(HashSet()) { it.key }
            cacheLock.locked { keyCache[ref.key] = keys }
            val hasSongs = downloaded.isNotEmpty() && keys.any { it in downloaded }
            var dropped = emptyList<CollectionRef>()
            _entries.update { cur ->
                val pinned = pin || hasSongs || cur.any { it.ref.key == ref.key && it.pinned }
                val (kept, out) = trim(listOf(OfflineEntry(ref, pinned)) + cur.filter { it.ref.key != ref.key })
                dropped = out
                kept
            }
            dropped.forEach { r -> FileStore.delete(file(r)); cacheLock.locked { keyCache.remove(r.key) } }
            saver.schedule()
        }.onFailure { AppLog.e("offline", "can't save ${as_.key}", it) }
    }

    // pinned lists always stay; only the rest is capped
    private fun trim(all: List<OfflineEntry>): Pair<List<OfflineEntry>, List<CollectionRef>> {
        var loose = 0
        val kept = ArrayList<OfflineEntry>(all.size)
        val dropped = mutableListOf<CollectionRef>()
        for (e in all) {
            if (e.pinned || loose++ < MAX) kept += e else dropped += e.ref
        }
        return kept to dropped
    }

    suspend fun pin(keys: Collection<String>) {
        if (keys.isEmpty()) return
        ready.await()
        var changed = false
        _entries.update { cur ->
            changed = false
            cur.map { if (!it.pinned && it.ref.key in keys) { changed = true; it.copy(pinned = true) } else it }
        }
        if (changed) saver.schedule()
    }

    fun load(ref: CollectionRef): CollectionPage? = runCatching {
        FileStore.read(file(ref))?.let { json.decodeFromString(SavedPage.serializer(), it) }
            ?.let { CollectionPage(it.ref, it.tracks, it.description) }
            ?.also { p -> cacheLock.locked { keyCache[ref.key] = p.tracks.mapTo(HashSet()) { it.key } } }
    }.getOrNull()

    /** The saved list's song keys; read from disk only the first time. */
    fun trackKeys(ref: CollectionRef): Set<String>? {
        cacheLock.locked { keyCache[ref.key] }?.let { return it }
        // cards ask for every list on Home: one that isn't saved shouldn't touch the disk
        if (!keeps(ref) || (ready.isCompleted && _entries.value.none { it.ref.key == ref.key })) return null
        return load(ref)?.let { cacheLock.locked { keyCache[ref.key] } }
    }

    /** Lists to show under Downloads: pinned ones plus the 150 last opened. */
    fun candidates(all: List<OfflineEntry> = _entries.value): List<OfflineEntry> =
        all.filter { it.pinned } + all.filter { !it.pinned }.take(150)

    // tests: start over from what's on disk now
    internal suspend fun reload() {
        ready.await()
        cacheLock.locked { keyCache.clear() }
        _entries.value = readIndex()
    }

    internal fun flush() = saver.flush()
}

/**
 * Queues every online song in [tracks] that isn't on the device or on its way yet.
 * Returns what to tell the user: only the newly queued songs are counted.
 */
fun queueOffline(downloads: Downloads, tracks: List<Track>): String {
    val online = tracks.filter { it.source.isOnline }.distinctBy { it.key }
    if (online.isEmpty()) return t("Nothing to download")
    val added = downloads.enqueue(online)
    return when {
        added > 0 -> t("Downloading %s songs", added)
        online.all { downloads.isDownloaded(it) } -> t("Already available offline")
        else -> t("Already downloading")
    }
}

/** The list's own Download button: keeps the list for offline and queues its songs. */
fun downloadPage(page: CollectionPage, ref: CollectionRef) {
    val graph = app.nocturne.AppGraph.instance
    graph.scope.launch {
        val msg = withContext(Dispatchers.Default) {
            if (OfflinePages.keeps(ref)) OfflinePages.save(page, ref, pin = true)
            queueOffline(graph.downloads, page.tracks)
        }
        graph.toast(msg)
    }
}

/** Saves the list for offline and queues every song that isn't on the device yet. */
fun downloadForOffline(ref: CollectionRef) {
    val graph = app.nocturne.AppGraph.instance
    graph.scope.launch {
        val msg = withContext(Dispatchers.Default) {
            val lib = graph.library.state.value
            val page: CollectionPage = when {
                ref.type == CollectionType.LOCAL && ref.id == "liked" -> CollectionPage(ref, lib.liked)
                ref.type == CollectionType.LOCAL -> lib.playlists.firstOrNull { it.id == ref.id }?.let { CollectionPage(it.ref, it.tracks) }
                    ?: return@withContext t("This playlist isn't in your library anymore")
                else -> runCatching { graph.provider(ref.source).collection(ref) }
                    .onSuccess { p -> OfflinePages.save(p, ref, pin = true) }
                    .getOrElse { e ->
                        OfflinePages.load(ref)?.also { OfflinePages.pin(listOf(ref.key)) } ?: return@withContext NetErrors.message(e)
                    }
            }
            queueOffline(graph.downloads, page.tracks)
        }
        graph.toast(msg)
    }
}
