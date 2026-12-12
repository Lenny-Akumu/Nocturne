package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExpectedPlayFailTest {
    @Test
    fun serviceLimitsAndOfflineDontAskForReport() {
        listOf(
            "This track is a SoundCloud Go+ track",
            "YouTube probably temporarily blocked anonymous watch access with this IP , got error LOGIN_REQUIRED",
            "No audio stream available",
            "No exact copy of “Супер-пупер” to play",
            "Unable to resolve host \"www.youtube.com\": No address associated with hostname",
            "Failed to connect to youtubei.googleapis.com/[2001:4860:4840:400::]:443",
            "timeout",
        ).forEach { assertTrue(Errors.expected(it), it) }
    }

    @Test
    fun realBugsStillAsk() {
        assertFalse(Errors.expected("VLC could not play this stream"))
        assertFalse(Errors.expected("Source error"))
    }
}
