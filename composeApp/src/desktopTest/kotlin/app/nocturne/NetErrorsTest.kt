package app.nocturne

import app.nocturne.data.HttpStatusError
import app.nocturne.data.NetErrors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetErrorsTest {
    @Test fun readable() {
        assertTrue(NetErrors.message(java.net.UnknownHostException("music.youtube.com")).startsWith("Can't find the server"))
        assertTrue(NetErrors.message(RuntimeException("x", javax.net.ssl.SSLHandshakeException("bad"))).startsWith("Secure connection"))
        assertTrue(NetErrors.message(java.net.SocketTimeoutException()).startsWith("The server took too long"))
        assertTrue(NetErrors.message(HttpStatusError(429, "YouTube Music: HTTP 429")).startsWith("Too many requests"))
        assertEquals("YouTube Music: Bad", NetErrors.message(HttpStatusError(400, "YouTube Music: Bad")))
        assertEquals("boom", NetErrors.message(IllegalStateException("boom")))
    }
}
