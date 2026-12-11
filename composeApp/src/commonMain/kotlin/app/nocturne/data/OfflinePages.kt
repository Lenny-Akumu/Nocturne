package app.nocturne.data

import app.nocturne.FileStore
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Track
import app.nocturne.model.isOnline
import app.nocturne.sha1Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
private class SavedPage(val ref: CollectionRef, val tracks: List<Track>, val description: String? = null)

/** Last loaded copy of playlists and albums, so they open in order without a connection. */
object OfflinePages {
    private const val INDEX = "offline_pages.json"
    private const val MAX = 300
    private val json = Json { ignoreUnknownKeys = true }

    private val _refs = MutableStateFlow(readIndex())
    val refs: StateFlow<List<CollectionRef>> = _refs.asStateFlow()

    fun keeps(ref: CollectionRef) = ref.type == CollectionType.PLAYLIST || ref.type == CollectionType.ALBUM

    private fun file(ref: CollectionRef) = "page_${sha1Hex(ref.key)}.json"

    private fun readIndex(): List<CollectionRef> =
        FileStore.read(INDEX)?.let { runCatching { json.decodeFromString(ListSerializer(CollectionRef.serializer()), it) }.getOrNull() }.orEmpty()

    fun save(page: CollectionPage, as_: CollectionRef = page.ref) {
        if (!keeps(as_) || page.tracks.isEmpty()) return
        runCatching {
            val ref = as_.copy(title = page.ref.title.ifBlank { as_.title }, artworkUrl = page.ref.artworkUrl ?: as_.artworkUrl, subtitle = page.ref.subtitle ?: as_.subtitle)
            FileStore.write(file(ref), json.encodeToString(SavedPage.serializer(), SavedPage(ref, page.tracks, page.description)))
            var dropped = emptyList<CollectionRef>()
            val now = _refs.updateAndGet { cur ->
                val all = listOf(ref) + cur.filter { it.key != ref.key }
                dropped = all.drop(MAX)
                all.take(MAX)
            }
            dropped.forEach { FileStore.delete(file(it)) }
            FileStore.write(INDEX, json.encodeToString(ListSerializer(CollectionRef.serializer()), now))
        }.onFailure { AppLog.e("offline", "can't save ${as_.key}", it) }
    }

    fun load(ref: CollectionRef): CollectionPage? = runCatching {
        FileStore.read(file(ref))?.let { json.decodeFromString(SavedPage.serializer(), it) }
            ?.let { CollectionPage(it.ref, it.tracks, it.description) }
    }.getOrNull()
}

/** Saves the list for offline and queues every song that isn't on the device yet. */
fun downloadForOffline(ref: CollectionRef) {
    val graph = app.nocturne.AppGraph.instance
    graph.scope.launch {
        val lib = graph.library.state.value
        val page: CollectionPage? = when {
            ref.type == CollectionType.LOCAL && ref.id == "liked" -> CollectionPage(ref, lib.liked)
            ref.type == CollectionType.LOCAL -> lib.playlists.firstOrNull { it.id == ref.id }?.let { CollectionPage(it.ref, it.tracks) }
            else -> runCatching { graph.provider(ref.source).collection(ref) }
                .onSuccess { p -> withContext(Dispatchers.Default) { OfflinePages.save(p, ref) } }
                .getOrElse { e -> withContext(Dispatchers.Default) { OfflinePages.load(ref) } ?: run { graph.toast(NetErrors.message(e)); null } }
        }
        val tracks = page?.tracks.orEmpty().filter { it.source.isOnline }
        if (page == null) return@launch
        val todo = tracks.filterNot { graph.downloads.isDownloaded(it) }
        if (todo.isEmpty()) { graph.toast(app.nocturne.i18n.t("Already available offline")); return@launch }
        graph.downloads.enqueue(todo)
        graph.toast(app.nocturne.i18n.t("Downloading %s songs", todo.size))
    }
}
