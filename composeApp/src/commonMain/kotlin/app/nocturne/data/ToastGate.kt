package app.nocturne.data

/** Drops a toast that repeats the one just shown (a burst of taps shouldn't stack the same text). */
class ToastGate(private val windowMs: Long = 3000) {
    private var last: String? = null
    private var lastAt = 0L

    /** [onScreen]: the same text is still showing. */
    fun allow(msg: String, now: Long, onScreen: Boolean = false): Boolean {
        if (msg == last && (onScreen || now - lastAt < windowMs)) return false
        last = msg
        lastAt = now
        return true
    }
}
