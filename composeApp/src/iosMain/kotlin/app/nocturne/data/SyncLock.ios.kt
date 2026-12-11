package app.nocturne.data

import platform.Foundation.NSRecursiveLock

actual class SyncLock actual constructor() {
    private val lock = NSRecursiveLock()
    actual fun <T> locked(block: () -> T): T {
        lock.lock()
        try { return block() } finally { lock.unlock() }
    }
}
