package app.nocturne.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Wheel on a volume control only counts when the scroll started over it.
 * Otherwise scrolling a page slides the control under the cursor and it starts eating the wheel.
 */
object WheelGuard {
    private var last = -1L
    private var start = -1L

    fun seen(t: Long) {
        if (t == last) return
        if (t - last > 350) start = t
        last = t
    }

    /** [own] is the control's memory of the gesture it took over. */
    fun owns(e: PointerEvent, own: LongArray): Boolean {
        val t = e.changes.firstOrNull()?.uptimeMillis ?: return false
        if (t != last) return true
        if (start == t) own[0] = t
        return own[0] == start
    }
}

fun Modifier.wheelRoot(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Scroll) e.changes.firstOrNull()?.let { WheelGuard.seen(it.uptimeMillis) }
        }
    }
}
