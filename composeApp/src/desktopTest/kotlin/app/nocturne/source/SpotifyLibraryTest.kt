package app.nocturne.source

import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.nowMillis
import app.nocturne.player.DemoAudioEngine
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Spotify's Web API faked at the HTTP layer: the provider must read every page.
class SpotifyLibraryTest {
    private fun playlist(i: Int, owner: String = "someone") =
        """{"id":"pl$i","name":"List $i","owner":{"id":"$owner","display_name":"$owner"},"images":[]}"""

    private fun page(items: List<String>, next: String?) =
        """{"items":[${items.joinToString(",")}],"next":${next?.let { "\"$it\"" } ?: "null"},"total":120}"""

    private fun answer(path: String, query: String?): String = when {
        path == "/v1/me" -> """{"id":"me1"}"""
        path == "/v1/me/playlists" -> when (query?.substringAfter("offset=", "0")?.substringBefore('&')) {
            "50" -> page((50 until 100).map { playlist(it, if (it % 2 == 0) "me1" else "x") }, "https://api.spotify.com/v1/me/playlists?offset=100&limit=50")
            // the last page repeats one from the first: shown once
            "100" -> page((100 until 120).map { playlist(it) } + playlist(0, "me1"), null)
            else -> page((0 until 50).map { playlist(it, if (it % 2 == 0) "me1" else "x") }, "https://api.spotify.com/v1/me/playlists?offset=50&limit=50")
        }
        path == "/v1/me/albums" -> page((0 until 3).map { """{"album":{"id":"al$it","name":"Album $it","artists":[]}}""" }, null)
        // followed artists page by cursor
        path == "/v1/me/following" -> if (query?.contains("after=ar49") == true)
            """{"artists":{"items":[${(50 until 60).joinToString(",") { """{"id":"ar$it","name":"Artist $it"}""" }}],"next":null,"cursors":{"after":null}}}"""
        else """{"artists":{"items":[${(0 until 50).joinToString(",") { """{"id":"ar$it","name":"Artist $it"}""" }}],"next":"https://api.spotify.com/v1/me/following?type=artist&limit=50&after=ar49","cursors":{"after":"ar49"}}}"""
        else -> "{}"
    }

    @Test
    fun readsEveryPageOfPlaylistsAlbumsAndArtists() = runBlocking {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-sp-lib-test").apply { deleteRecursively(); mkdirs() }
        val g = AppGraph.init(DemoAudioEngine())
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val http = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val url = chain.request().url
                    calls += url.encodedPath + "?" + url.encodedQuery
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(answer(url.encodedPath, url.encodedQuery).toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        // its own store: the app's live Spotify parts (real network on CI) may sign the shared one out mid-test
        val acc = app.nocturne.data.AccountsStore()
        acc.update { it.copy(spotifyAccessToken = "tok", spotifyRefreshToken = "refresh", spotifyExpiresAt = nowMillis() + 3_600_000) }
        try {
            val sp = SpotifyProvider(http, { "id" to "" }, { "US" }, g.youtube, acc)
            val lib = sp.library()!!
            assertEquals(120, lib.playlists.size)
            assertEquals((0 until 120).map { "pl$it" }, lib.playlists.map { it.id })
            assertEquals(3, lib.albums.size)
            assertEquals(60, lib.artists.size)
            assertEquals(3, calls.count { it.startsWith("/v1/me/playlists") })

            // the import picker and "add to playlist" read the same full list
            assertEquals(120, sp.myPlaylists().size)
            val mine = sp.editablePlaylists()
            assertEquals((0 until 100 step 2).map { "pl$it" }, mine.map { it.id })
        } finally {
            acc.update { it.copy(spotifyAccessToken = "", spotifyRefreshToken = "", spotifyExpiresAt = 0) }
        }
    }

    // answers per test: status, body and an optional Retry-After
    private class Reply(val code: Int, val body: String, val retryAfter: Long? = null)

    private fun <T> withProvider(answer: (String, String?) -> Reply, block: suspend (SpotifyProvider, MutableList<String>) -> T): T = runBlocking {
        AppDirs.root = java.io.File(System.getProperty("java.io.tmpdir"), "nocturne-sp-lib-test").apply { mkdirs() }
        val g = AppGraph.init(DemoAudioEngine())
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val http = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val url = chain.request().url
                    calls += url.encodedPath + "?" + url.encodedQuery
                    val r = answer(url.encodedPath, url.encodedQuery)
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(r.code).message("x")
                        .apply { r.retryAfter?.let { header("Retry-After", it.toString()) } }
                        .body(r.body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        // its own store: the app's live Spotify parts (real network on CI) may sign the shared one out mid-test
        val acc = app.nocturne.data.AccountsStore()
        acc.update { it.copy(spotifyAccessToken = "tok", spotifyRefreshToken = "refresh", spotifyExpiresAt = nowMillis() + 3_600_000) }
        try {
            block(SpotifyProvider(http, { "id" to "" }, { "US" }, g.youtube, acc), calls)
        } finally {
            acc.update { it.copy(spotifyAccessToken = "", spotifyRefreshToken = "", spotifyExpiresAt = 0) }
        }
    }

    private fun ok(path: String, query: String?) = Reply(200, answer(path, query))
    private val broken = Reply(500, """{"error":{"status":500,"message":"boom"}}""")

    @Test
    fun aLaterPageThatFailsKeepsWhatWasRead() = withProvider({ path, q ->
        if (path == "/v1/me/playlists" && q?.contains("offset=50") == true) broken else ok(path, q)
    }) { sp, _ ->
        val lib = sp.library()!!
        assertEquals((0 until 50).map { "pl$it" }, lib.playlists.map { it.id })
        assertEquals(3, lib.albums.size)
        assertEquals(60, lib.artists.size)
    }

    @Test
    fun failingPlaylistsDontTakeTheRestDown() = withProvider({ path, q ->
        if (path == "/v1/me/playlists") broken else ok(path, q)
    }) { sp, _ ->
        val lib = sp.library()!!
        assertTrue(lib.playlists.isEmpty())
        assertEquals(3, lib.albums.size)
        assertEquals(60, lib.artists.size)
    }

    @Test
    fun theLibraryIsKeptForAWhileAndARefreshKeepsWhatFails() {
        var failing = false
        withProvider({ path, q -> if (failing && path == "/v1/me/playlists") broken else ok(path, q) }) { sp, calls ->
            assertEquals(120, sp.library()!!.playlists.size)
            val n = calls.size
            // opened again soon: no new requests
            assertEquals(120, sp.library()!!.playlists.size)
            assertEquals(n, calls.size)
            // pulled to refresh while playlists fail: the list from before stays
            failing = true
            val lib = sp.library(fresh = true) {}!!
            assertEquals(120, lib.playlists.size)
            assertEquals(3, lib.albums.size)
            assertTrue(calls.size > n)
        }
    }

    @Test
    fun theFirstPageShowsBeforeTheRest() = withProvider({ path, q -> ok(path, q) }) { sp, _ ->
        val parts = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val lib = sp.library(fresh = true) { parts += it.playlists.size }!!
        assertEquals(120, lib.playlists.size)
        assertTrue(50 in parts && 120 in parts && parts.indexOf(50) < parts.indexOf(120), "pages: $parts")
    }

    @Test
    fun retryAfterIsWaitedOutInFull() {
        var limited = true
        withProvider({ path, q ->
            if (path == "/v1/me/albums" && limited) { limited = false; Reply(429, "", retryAfter = 2) } else ok(path, q)
        }) { sp, _ ->
            val t0 = System.currentTimeMillis()
            val lib = sp.library(fresh = true) {}!!
            assertEquals(3, lib.albums.size)
            assertTrue(System.currentTimeMillis() - t0 >= 2_000, "waited only ${System.currentTimeMillis() - t0} ms")
        }
    }

    @Test
    fun anEndlessListStopsAtItsPageCap() = withProvider({ path, q ->
        if (path == "/v1/me/albums") {
            // every page points at yet another page
            val off = q?.substringAfter("offset=", "0")?.substringBefore('&')?.toInt() ?: 0
            Reply(200, page(listOf("""{"album":{"id":"al$off","name":"Album $off","artists":[]}}"""), "https://api.spotify.com/v1/me/albums?offset=${off + 1}&limit=50"))
        } else ok(path, q)
    }) { sp, calls ->
        sp.library(fresh = true) {}
        // 1000 at most, 50 a page: 22 pages
        assertEquals(1000 / 50 + 2, calls.count { it.startsWith("/v1/me/albums") })
    }
}
