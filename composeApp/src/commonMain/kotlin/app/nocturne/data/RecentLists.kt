package app.nocturne.data

import app.nocturne.FileStore
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class RecentList(val ref: CollectionRef, val count: Int = 0)

/** Playlists played lately, from any service, newest first (the side menu shows a few). */
object RecentLists {
    private const val FILE = "recent_lists.json"
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(RecentList.serializer())
    val state = MutableStateFlow(runCatching { json.decodeFromString(ser, FileStore.read(FILE) ?: "[]") }.getOrDefault(emptyList()))
    private val saver = Persist(FILE, 1500) { json.encodeToString(ser, state.value) }

    fun played(ref: CollectionRef, count: Int) {
        if (ref.type != CollectionType.PLAYLIST && ref.type != CollectionType.LOCAL) return
        val now = state.value
        if (now.firstOrNull()?.ref?.key == ref.key && now.first().count == count) return
        state.value = (listOf(RecentList(ref, count)) + now.filter { it.ref.key != ref.key }).take(12)
        saver.schedule()
    }

    fun forget(key: String) {
        state.value = state.value.filter { it.ref.key != key }
        saver.schedule()
    }
}
