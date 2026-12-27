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

/** The outbox on disk, tied to the account that wrote it. */
@Serializable
data class SavedOutbox(val user: String, val items: List<Outgoing>)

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

    /** What an earlier run left behind: nobody is sending it now, so it waits for a tap. */
    fun restore(list: List<Outgoing>) { _items.value = list.map { it.copy(failed = true) } }

    fun post(to: String, text: String = "", track: Track? = null) {
        val body = text.trim().take(2000)
        if (body.isEmpty() && track == null) return
        val o = Outgoing((_items.value.maxOfOrNull { it.id } ?: 0) + 1, to, body, track)
        change { it + o }
        send(o)
    }

    fun retry(id: Long) {
        val o = _items.value.firstOrNull { it.id == id && it.failed } ?: return
        change { l -> l.map { if (it.id == id) it.copy(failed = false) else it } }
        send(o.copy(failed = false))
    }

    fun discard(id: Long) = change { l -> l.filterNot { it.id == id && it.failed } }

    private fun change(f: (List<Outgoing>) -> List<Outgoing>) {
        _items.update(f)
        save(_items.value)
    }

    private fun send(o: Outgoing) {
        scope.launch {
            line.withLock {
                // signed out while it waited
                if (_items.value.none { it.id == o.id && it.to == o.to }) return@withLock
                val m = deliver(o)
                if (m == null) change { l -> l.map { if (it.id == o.id) it.copy(failed = true) else it } }
                else {
                    _delivered.tryEmit(o.to to m)
                    change { l -> l.filterNot { it.id == o.id } }
                }
            }
        }
    }
}
