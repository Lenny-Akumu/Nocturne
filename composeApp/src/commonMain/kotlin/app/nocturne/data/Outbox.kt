package app.nocturne.data

import app.nocturne.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** A chat message on its way out, or one that didn't make it. */
@Serializable
data class Outgoing(val id: Long, val to: String, val text: String = "", val track: Track? = null, val failed: Boolean = false)

/** Sends chat messages one by one in the order they were written; what fails stays here for a retry. */
class Outbox(
    private val scope: CoroutineScope,
    private val save: (List<Outgoing>) -> Unit,
    private val deliver: suspend (Outgoing) -> ChatMessage?,
) {
    private val _items = MutableStateFlow(emptyList<Outgoing>())
    val items: StateFlow<List<Outgoing>> = _items.asStateFlow()
    private val _delivered = MutableSharedFlow<Pair<String, ChatMessage>>(extraBufferCapacity = 64)
    /** Chat id to the message the server took. */
    val delivered: SharedFlow<Pair<String, ChatMessage>> = _delivered.asSharedFlow()
    private val line = Mutex()
    private var lastId = 0L

    /** What an earlier run left behind: nobody is sending it now, so it waits for a tap. */
    fun restore(list: List<Outgoing>) { _items.value = list.map { it.copy(failed = true) } }

    fun post(to: String, text: String = "", track: Track? = null) {
        val body = text.trim().take(2000)
        if (body.isEmpty() && track == null) return
        lastId = maxOf(lastId + 1, app.nocturne.nowMillis())
        val o = Outgoing(lastId, to, body, track)
        change { it + o }
        send(o)
    }

    /** Sends it again, along with everything written after it in that chat. */
    fun retry(id: Long) {
        val all = _items.value
        val at = all.indexOfFirst { it.id == id && it.failed }
        if (at < 0) return
        val again = all.drop(at).filter { it.to == all[at].to && it.failed }.map { it.copy(failed = false) }
        val ids = again.map { it.id }.toSet()
        change { l -> l.map { if (it.id in ids) it.copy(failed = false) else it } }
        again.forEach(::send)
    }

    fun discard(id: Long) = change { l -> l.filterNot { it.id == id && it.failed } }

    private fun change(f: (List<Outgoing>) -> List<Outgoing>) {
        _items.update(f)
        save(_items.value)
    }

    private fun send(o: Outgoing) {
        scope.launch {
            line.withLock {
                // signed out while it waited, or one before it didn't go through
                if (_items.value.none { it.id == o.id && !it.failed }) return@withLock
                val m = try { deliver(o) } catch (e: Exception) { if (e.isCancellation()) throw e; null }
                // the rest of this chat waits too, or the order would change
                if (m == null) change { l -> l.map { if (it.to == o.to && it.id >= o.id) it.copy(failed = true) else it } }
                else {
                    _delivered.tryEmit(o.to to m)
                    change { l -> l.filterNot { it.id == o.id } }
                }
            }
        }
    }
}
