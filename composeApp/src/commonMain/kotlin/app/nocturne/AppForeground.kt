package app.nocturne

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Whether anyone can see the app: false in the background (Android) or minimised / in the tray (desktop). */
object AppForeground {
    val visible = MutableStateFlow(true)

    suspend fun awaitVisible() {
        if (!visible.value) visible.first { it }
    }
}
