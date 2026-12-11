package app.nocturne.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExternalClockTest {
    @Test
    fun countsOnBetweenReports() {
        val c = ExternalClock()
        c.reset("a", 10_000, 200_000, true, now = 0)
        assertEquals(10_750, c.position(750))
        c.pause(1000)
        assertEquals(11_000, c.position(5000))
        // never past the end
        c.reset("a", 199_500, 200_000, true, now = 0)
        assertEquals(200_000, c.position(5000))
    }

    @Test
    fun jitterIsEasedButARealJumpSnaps() {
        val c = ExternalClock()
        c.reset("a", 0, 200_000, true, now = 0)
        // 200 ms ahead of the guess: eased in, no jump
        assertTrue(c.report(ExternalState("a", 1200, 200_000, true), now = 1000))
        assertEquals(1050, c.position(1000))
        // seeked in the other app: taken as is
        c.report(ExternalState("a", 90_000, 200_000, true), now = 2000)
        assertEquals(90_000, c.position(2000))
    }

    @Test
    fun aPauseHoldsUntilTheOtherAppCatchesUp() {
        val c = ExternalClock(graceMs = 3000)
        c.reset("a", 10_000, 200_000, true, now = 0)
        c.pause(500)
        // old news: still playing there
        assertFalse(c.report(ExternalState("a", 11_000, 200_000, true), now = 1000))
        assertFalse(c.playing)
        assertEquals(10_500, c.position(1000))
        // landed
        assertTrue(c.report(ExternalState("a", 10_600, 200_000, false), now = 1500))
        assertFalse(c.playing)
        assertEquals(10_600, c.position(1500))
        // after that the other app's word counts again (played from its own notification)
        assertTrue(c.report(ExternalState("a", 10_600, 200_000, true), now = 2500))
        assertTrue(c.playing)
    }

    @Test
    fun aSeekIsNotUndoneByAStaleReport() {
        val c = ExternalClock(graceMs = 3000)
        c.reset("a", 10_000, 200_000, true, now = 0)
        c.seek(120_000, 100)
        assertFalse(c.report(ExternalState("a", 10_900, 200_000, true), now = 900))
        assertEquals(120_800, c.position(900))
        assertTrue(c.report(ExternalState("a", 121_000, 200_000, true), now = 1100))
        // the grace runs out: the other app wins
        c.seek(50_000, 2000)
        assertTrue(c.report(ExternalState("a", 5000, 200_000, true), now = 6000))
        assertEquals(5000, c.position(6000))
    }

    @Test
    fun anotherSongStartsFresh() {
        val c = ExternalClock()
        c.reset("a", 10_000, 200_000, true, now = 0)
        c.pause(100)
        c.report(ExternalState("b", 300, 180_000, true), now = 200)
        assertEquals("b", c.trackId)
        assertTrue(c.playing)
        assertEquals(180_000, c.durationMs)
    }
}
