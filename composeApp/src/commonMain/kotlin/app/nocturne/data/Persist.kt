package app.nocturne.data

import app.nocturne.FileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Coalesced background saves: bursts of changes (sliders, plays) become one write off the UI thread. */
class Persist(private val file: String, private val delayMs: Long = 350, private val encode: () -> String) {
    private val tick = Channel<Unit>(Channel.CONFLATED)
    @kotlin.concurrent.Volatile private var dirty = false
    // encode and write together, so a slower flush can't put an older state over a newer one
    private val lock = SyncLock()

    init {
        registry.locked { all += this }
        scope.launch {
            for (u in tick) {
                delay(delayMs)
                flush()
            }
        }
    }

    fun schedule() {
        dirty = true
        tick.trySend(Unit)
    }

    fun flush() = lock.locked {
        if (!dirty) return@locked
        dirty = false
        runCatching { FileStore.write(file, encode()) }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + Errors.handler)
        private val all = mutableListOf<Persist>()
        private val registry = SyncLock()

        /** On exit / backgrounding. */
        fun flushAll() = registry.locked { all.toList() }.forEach { it.flush() }
    }
}
