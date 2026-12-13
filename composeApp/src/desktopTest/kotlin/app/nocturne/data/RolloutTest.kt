package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RolloutTest {
    private val hour = 3600_000L
    private val published = Updater.publishedAt("2026-12-01T12:00:00Z")!!

    @Test
    fun markerParsing() {
        assertEquals(10, Updater.rolloutStart("## What's new\n- x\n\n<!-- min-version: 2.1.3 -->\n<!-- rollout: 10 -->\n"))
        assertEquals(25, Updater.rolloutStart("<!--rollout:25-->"))
        assertEquals(100, Updater.rolloutStart("## What's new\n- x"))
        assertEquals(100, Updater.rolloutStart("<!-- rollout: 250 -->"))
        assertEquals(1, Updater.rolloutStart("<!-- rollout: 0 -->"))
        // both markers side by side still parse independently
        val body = "notes\n\n<!-- min-version: 2.1.3 -->\n<!-- rollout: 5 -->\n"
        assertTrue(Updater.mustUpdate(body, "2.1.0"))
        assertEquals(5, Updater.rolloutStart(body))
    }

    @Test
    fun markersAreHiddenFromNotes() {
        val body = "## What's new\n- x\n\n<!-- min-version: 2.1.3 -->\n<!-- rollout: 10 -->\n"
        assertEquals("## What's new\n- x", Updater.visibleNotes(body))
    }

    @Test
    fun publishedAtParsing() {
        assertEquals(1796126400000L, published)
        assertNull(Updater.publishedAt(null))
        assertNull(Updater.publishedAt("yesterday"))
    }

    @Test
    fun bucketAgainstPercentage() {
        val now = published // no ramp yet
        assertTrue(Updater.offered(false, false, 10, published, now, 0))
        assertTrue(Updater.offered(false, false, 10, published, now, 9))
        assertFalse(Updater.offered(false, false, 10, published, now, 10))
        assertFalse(Updater.offered(false, false, 10, published, now, 99))
        // no marker: everyone
        assertTrue(Updater.offered(false, false, 100, published, now, 99))
    }

    @Test
    fun rampOverTime() {
        assertEquals(10, Updater.rolloutPercent(10, published, published))
        assertEquals(10, Updater.rolloutPercent(10, published, published - hour)) // clock behind
        assertEquals(55, Updater.rolloutPercent(10, published, published + 24 * hour))
        assertEquals(100, Updater.rolloutPercent(10, published, published + 48 * hour))
        assertEquals(100, Updater.rolloutPercent(10, published, published + 500 * hour))
        // no publish date from GitHub: stays at the start
        assertEquals(10, Updater.rolloutPercent(10, null, published + 500 * hour))
        // never goes down as time passes
        var last = 0
        for (h in 0..48) {
            val p = Updater.rolloutPercent(1, published, published + h * hour)
            assertTrue(p >= last)
            last = p
        }
        assertEquals(100, last)
        // bucket 60 gets in halfway through the ramp from 10%
        assertFalse(Updater.offered(false, false, 10, published, published + 24 * hour, 60))
        assertTrue(Updater.offered(false, false, 10, published, published + 30 * hour, 60))
    }

    @Test
    fun manualCheckAlwaysSeesIt() {
        assertTrue(Updater.offered(true, false, 1, published, published, 99))
    }

    @Test
    fun mandatoryIgnoresRollout() {
        assertTrue(Updater.offered(false, true, 1, published, published, 99))
    }
}
