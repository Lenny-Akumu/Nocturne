package app.nocturne.ui

import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScreensTest {
    private val left = Rectangle(0, 0, 1920, 1040)
    private val right = Rectangle(1920, 0, 2560, 1400)
    private val leftOfMain = Rectangle(-1920, 0, 1920, 1040)

    @Test fun pillOnTheRightMonitorUsesItsEdges() = assertEquals(right, Screens.pick(listOf(left, right), Rectangle(4000, 10, 340, 64)))

    @Test fun straddlingPicksTheBiggerPart() = assertEquals(right, Screens.pick(listOf(left, right), Rectangle(1850, 10, 340, 64)))

    @Test fun negativeCoordinatesAreARealMonitor() = assertEquals(leftOfMain, Screens.pick(listOf(leftOfMain, left), Rectangle(-900, 300, 340, 64)))

    @Test fun offEveryScreenIsNull() = assertNull(Screens.pick(listOf(left, right), Rectangle(9000, 9000, 10, 10)))

    @Test fun sharedEdgeIsNotAWayOut() {
        val pill = Rectangle(1700, 400, 200, 64)
        assertEquals(Edge.RIGHT, nearestEdge(pill, left))
        assertEquals(Edge.TOP, nearestEdge(Rectangle(1940, 400, 200, 64), right, listOf(left)))
        val nearSeam = nearestEdge(pill, left, listOf(right))
        kotlin.test.assertTrue(nearSeam != Edge.RIGHT)
    }

    @Test fun lonelyMonitorKeepsEveryEdge() = assertEquals(Edge.TOP, nearestEdge(Rectangle(800, 5, 340, 64), left, listOf(right)))
}
