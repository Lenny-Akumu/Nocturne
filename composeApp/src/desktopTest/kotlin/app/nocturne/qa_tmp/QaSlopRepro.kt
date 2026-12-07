package app.nocturne.qa_tmp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test

// TEMPORARY: minimal repro of parent drag-slop eating child clicks with a mouse, and a candidate fix.
class QaSlopRepro {
    /** Vertical drag that needs the full touch slop for every pointer type (mouse included). */
    private suspend fun PointerInputScope.collapseDrag(onDrag: (Float) -> Unit, onEnd: () -> Unit, onCancel: () -> Unit) = awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var total = 0f
        var dragging = false
        while (true) {
            val e = awaitPointerEvent()
            val c = e.changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) { if (dragging) onEnd(); break }
            if (c.isConsumed) { if (dragging) onCancel(); break }
            val dy = c.positionChange().y
            if (!dragging) { total += dy; if (abs(total) > slop) { dragging = true; onDrag(total); c.consume() } }
            else { onDrag(dy); c.consume() }
        }
    }

    @Test
    fun repro() {
        if (System.getenv("QA_CLICK") == null) return
        for (fixed in listOf(false, true)) {
            var clicks = 0
            var dragged = 0f
            var ended = 0
            val scene = ImageComposeScene(400, 400, Density(1.5f)) {
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        if (fixed) collapseDrag({ dragged += it }, { ended++ }, {})
                        else detectVerticalDragGestures(onDragEnd = { ended++ }) { _, d -> dragged += d }
                    },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(56.dp).clickable { clicks++ }) }
            }
            fun click(dx: Float, dy: Float, type: PointerType = PointerType.Mouse) {
                val at = Offset(200f, 200f)
                scene.sendPointerEvent(PointerEventType.Move, at, type = type); scene.render()
                scene.sendPointerEvent(PointerEventType.Press, at, type = type, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); scene.render()
                scene.sendPointerEvent(PointerEventType.Move, at + Offset(dx, dy), type = type, buttons = PointerButtons(isPrimaryPressed = true)); scene.render()
                scene.sendPointerEvent(PointerEventType.Release, at + Offset(dx, dy), type = type, button = PointerButton.Primary); scene.render()
            }
            val res = StringBuilder()
            for ((dx, dy) in listOf(0f to 0f, 0f to 1f, 0f to 3f, 0f to 6f, 0f to 12f, 4f to 4f)) {
                val c0 = clicks; click(dx, dy); res.append(" ($dx,$dy)=${if (clicks > c0) "ok" else "LOST"}")
            }
            // a real drag still works
            val e0 = ended; dragged = 0f
            val at = Offset(100f, 60f)
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); scene.render()
            for (i in 1..20) { scene.sendPointerEvent(PointerEventType.Move, at + Offset(0f, i * 15f), buttons = PointerButtons(isPrimaryPressed = true)); scene.render() }
            scene.sendPointerEvent(PointerEventType.Release, at + Offset(0f, 300f), button = PointerButton.Primary); scene.render()
            println("QACLICK repro ${if (fixed) "FIXED " else "CURRENT"} density1.5 mouse:$res | drag300px: dragged=${dragged.toInt()} ended=${ended - e0}")
            java.io.File(System.getenv("QA_LOG") ?: "/tmp/qa-click.log").appendText("repro ${if (fixed) "FIXED " else "CURRENT"} mouse:$res | drag300px: dragged=${dragged.toInt()} ended=${ended - e0}\n")
            scene.close()
        }
    }
}
