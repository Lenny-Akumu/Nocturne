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
        val before = g.accounts.value
        g.accounts.update { it.copy(spotifyAccessToken = "tok", spotifyRefreshToken = "refresh", spotifyExpiresAt = nowMillis() + 3_600_000) }
        try {
            val sp = SpotifyProvider(http, { "id" to "" }, { "US" }, g.youtube, g.accounts)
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
            g.accounts.update { before }
        }
    }
}
