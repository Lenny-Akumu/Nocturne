package app.nocturne.data

/** A plain mutual-exclusion lock for short, non-suspending sections. */
expect class SyncLock() {
    fun <T> locked(block: () -> T): T
}
