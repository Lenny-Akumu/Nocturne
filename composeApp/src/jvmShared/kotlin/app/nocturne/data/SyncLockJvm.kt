package app.nocturne.data

actual class SyncLock actual constructor() {
    private val lock = Any()
    actual fun <T> locked(block: () -> T): T = synchronized(lock) { block() }
}
