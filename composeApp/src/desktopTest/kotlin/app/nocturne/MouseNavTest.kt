package app.nocturne

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MouseNavTest {
    @Test
    fun x11TiltIsNotNavigation() {
        assertNull(MouseNav.of(4, x11 = true))
        assertNull(MouseNav.of(5, x11 = true))
        assertEquals(MouseNav.Nav.BACK, MouseNav.of(6, x11 = true))
        assertEquals(MouseNav.Nav.FORWARD, MouseNav.of(7, x11 = true))
    }

    @Test
    fun otherToolkitsUse4And5() {
        assertEquals(MouseNav.Nav.BACK, MouseNav.of(4, x11 = false))
        assertEquals(MouseNav.Nav.FORWARD, MouseNav.of(5, x11 = false))
        assertNull(MouseNav.of(6, x11 = false))
    }
}
