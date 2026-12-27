package app.nocturne.ui

import app.nocturne.ui.style.glass.tabTarget
import kotlin.test.Test
import kotlin.test.assertEquals

class TabTargetTest {
    @Test
    fun shortMoveIsAClickOnTheTabUnderIt() {
        assertEquals(1, tabTarget(pressedAt = 130f, lens = 0.02f, tap = true, itemWidth = 96f, last = 1))
        assertEquals(0, tabTarget(pressedAt = 40f, lens = 0.9f, tap = true, itemWidth = 96f, last = 1))
        assertEquals(1, tabTarget(pressedAt = 199f, lens = 0f, tap = true, itemWidth = 96f, last = 1))
    }

    @Test
    fun dragPicksTheNearestTab() {
        assertEquals(1, tabTarget(pressedAt = 40f, lens = 0.6f, tap = false, itemWidth = 96f, last = 1))
        assertEquals(0, tabTarget(pressedAt = 40f, lens = 0.4f, tap = false, itemWidth = 96f, last = 1))
    }
}
