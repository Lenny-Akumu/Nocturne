package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MandatoryUpdateTest {
    private val body = "## What's new\n- stuff\n\n<!-- min-version: 2.1.3 -->\n"

    @Test
    fun olderBuildsMustUpdate() {
        assertTrue(Updater.mustUpdate(body, "2.1.1"))
        assertTrue(Updater.mustUpdate(body, "2.1.2"))
    }

    @Test
    fun atOrAboveTheMinimumItsANormalUpdate() {
        assertFalse(Updater.mustUpdate(body, "2.1.3"))
        assertFalse(Updater.mustUpdate(body, "2.2.0"))
        assertFalse(Updater.mustUpdate("## What's new\n- stuff", "1.0.0"))
    }
}
