package app.nocturne

import app.nocturne.data.HttpStatusError
import app.nocturne.data.NetErrors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// same simple name as OkHttp's, which common code matches by name
private class StreamResetException : java.io.IOException("stream was reset: CANCEL")

class NetErrorsTest {
    @Test fun readable() {
        assertTrue(NetErrors.message(java.net.UnknownHostException("music.youtube.com")).startsWith("Can't find the server"))
        assertTrue(NetErrors.message(RuntimeException("x", javax.net.ssl.SSLHandshakeException("bad"))).startsWith("Secure connection"))
        assertTrue(NetErrors.message(java.net.SocketTimeoutException()).startsWith("The server took too long"))
        assertTrue(NetErrors.message(HttpStatusError(429, "YouTube Music: HTTP 429")).startsWith("Too many requests"))
        assertEquals("YouTube Music: Bad", NetErrors.message(HttpStatusError(400, "YouTube Music: Bad")))
        assertEquals("boom", NetErrors.message(IllegalStateException("boom")))
    }

    @Test fun droppedConnectionsReadAsNoConnection() {
        val none = "No connection. Check your internet"
        assertEquals(none, NetErrors.message(java.io.EOFException("\\n not found: limit=0 content=…")))
        assertEquals(none, NetErrors.message(java.io.IOException("unexpected end of stream on https://api.spotify.com/...")))
        assertEquals(none, NetErrors.message(StreamResetException()))
        assertEquals(none, NetErrors.message(java.net.ProtocolException("Too many follow-up requests: 21")))
        assertEquals(none, NetErrors.message(java.net.SocketException("Connection reset")))
        assertEquals(none, NetErrors.message(RuntimeException("wrapped", java.io.IOException("Connection reset by peer"))))
        assertTrue(NetErrors.message(java.io.InterruptedIOException("timeout")).startsWith("The server took too long"))
    }

    @Test fun neverShowsAddresses() {
        val generic = "Something went wrong"
        assertEquals(generic, NetErrors.message(IllegalStateException("Failed GET https://music.youtube.com/youtubei/v1/browse")))
        assertEquals(generic, NetErrors.message(IllegalStateException("can't reach api-v2.soundcloud.com")))
        assertEquals(generic, NetErrors.message(IllegalStateException("refused by 142.250.74.14")))
        assertEquals(generic, NetErrors.message(HttpStatusError(404, "YouTube Music: see http://x.y/z")))
        assertEquals(generic, NetErrors.message(IllegalStateException("")))
        // our own advice may name the Spotify dashboard
        val advice = "Spotify refused access (403). Open developer.spotify.com/dashboard → your app → User Management"
        assertEquals(advice, NetErrors.message(app.nocturne.source.SourceUnavailableException(advice)))
        assertFalse(NetErrors.leaksAddress("Only a 30-second preview is available, not the full song"))
    }

    @Test fun serviceNameOnce() {
        assertEquals("YouTube Music: Bad", NetErrors.labeled("YouTube Music", HttpStatusError(400, "YouTube Music: Bad")))
        assertEquals("Spotify: boom", NetErrors.labeled("Spotify", IllegalStateException("boom")))
    }

    @Test fun whatIsWorthRetrying() {
        assertFalse(NetErrors.transient(java.net.UnknownHostException("x")))
        assertFalse(NetErrors.transient(java.net.ConnectException("refused")))
        assertFalse(NetErrors.transient(java.net.SocketTimeoutException()))
        assertFalse(NetErrors.transient(kotlinx.coroutines.CancellationException("gone")))
        assertTrue(NetErrors.transient(java.io.EOFException()))
        assertTrue(NetErrors.transient(java.net.SocketException("Connection reset")))
    }
}
