package app.nocturne.source

import app.nocturne.data.NocturneLinks
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Fixtures follow the documented iTunes Search and Deezer API responses (trimmed).
class CatalogParseTest {
    private fun j(s: String) = Json.parseToJsonElement(s)

    private val itunesSongs = """
        {"resultCount":2,"results":[
          {"wrapperType":"track","kind":"song","artistId":5468295,"collectionId":697194953,"trackId":697195787,
           "artistName":"Daft Punk","collectionName":"Discovery","trackName":"Harder, Better, Faster, Stronger",
           "trackViewUrl":"https://music.apple.com/us/album/harder-better-faster-stronger/697194953?i=697195787&uo=4",
           "previewUrl":"https://audio-ssl.itunes.apple.com/itunes-assets/AudioPreview/x.m4a",
           "artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Music/v4/ab/cd/source/100x100bb.jpg",
           "trackExplicitness":"notExplicit","trackTimeMillis":224693,"trackNumber":4,"primaryGenreName":"Electronic"},
          {"wrapperType":"track","kind":"song","trackId":1,"artistName":"X","trackName":"Rude","trackExplicitness":"explicit","trackTimeMillis":1000},
          {"wrapperType":"track","kind":"music-video","trackId":2,"trackName":"Video"}
        ]}
    """

    private val itunesAlbumLookup = """
        {"resultCount":2,"results":[
          {"wrapperType":"collection","collectionType":"Album","artistId":5468295,"collectionId":697194953,"artistName":"Daft Punk",
           "collectionName":"Discovery","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/a/100x100bb.jpg","copyright":"℗ 2001 Daft Life"},
          {"wrapperType":"track","kind":"song","trackId":697195787,"collectionId":697194953,"artistName":"Daft Punk","trackName":"One More Time","trackTimeMillis":320357}
        ]}
    """

    private val itunesArtists = """
        {"resultCount":1,"results":[{"wrapperType":"artist","artistType":"Artist","artistName":"Daft Punk",
          "artistLinkUrl":"https://music.apple.com/us/artist/daft-punk/5468295?uo=4","artistId":5468295,"primaryGenreName":"Electronic"}]}
    """

    @Test fun appleSongs() {
        val tracks = AppleMusicProvider.parseTracks(j(itunesSongs))
        assertEquals(2, tracks.size)
        val t = tracks[0]
        assertEquals("697195787", t.id)
        assertEquals(Source.APPLE_MUSIC, t.source)
        assertEquals("Daft Punk", t.artistNames)
        assertEquals("5468295", t.artists[0].id)
        assertEquals("697194953", t.albumId)
        assertEquals(224693, t.durationMs)
        assertTrue(t.artworkUrl!!.endsWith("600x600bb.jpg"))
        assertEquals("https://music.apple.com/us/album/harder-better-faster-stronger/697194953?i=697195787", t.url)
        assertTrue(!t.explicit)
        assertTrue(tracks[1].explicit)
    }

    @Test fun appleAlbumAndArtists() {
        val albums = AppleMusicProvider.parseAlbums(j(itunesAlbumLookup))
        assertEquals(1, albums.size)
        assertEquals("Discovery", albums[0].title)
        assertEquals("Daft Punk", albums[0].subtitle)
        assertEquals(CollectionType.ALBUM, albums[0].type)
        assertEquals(1, AppleMusicProvider.parseTracks(j(itunesAlbumLookup)).size)
        val artists = AppleMusicProvider.parseArtists(j(itunesArtists))
        assertEquals("5468295", artists.single().id)
        assertEquals(CollectionType.ARTIST, artists.single().type)
    }

    @Test fun appleLinks() {
        assertEquals("song" to "697195787", AppleMusicProvider.parseLink("https://music.apple.com/us/album/discovery/697194953?i=697195787"))
        assertEquals("album" to "697194953", AppleMusicProvider.parseLink("https://music.apple.com/us/album/discovery/697194953"))
        assertEquals("artist" to "5468295", AppleMusicProvider.parseLink("https://music.apple.com/de/artist/daft-punk/5468295"))
        assertEquals("song" to "123", AppleMusicProvider.parseLink("https://music.apple.com/song/123"))
        assertNull(AppleMusicProvider.parseLink("https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb"))
    }

    private val deezerSearch = """
        {"data":[{"id":3135556,"readable":true,"title":"Harder, Better, Faster, Stronger","link":"https://www.deezer.com/track/3135556",
          "duration":224,"explicit_lyrics":false,"preview":"https://cdnt-preview.dzcdn.net/api/1/1/x.mp3",
          "artist":{"id":27,"name":"Daft Punk","type":"artist"},
          "album":{"id":302127,"title":"Discovery","cover_xl":"https://e-cdns-images.dzcdn.net/images/cover/x/1000x1000-000000-80-0-0.jpg","type":"album"},
          "type":"track"},
         {"id":9,"title":"Bad","duration":100,"explicit_lyrics":true,"preview":"","artist":{"id":1,"name":"A"},"album":{"id":2,"title":"B"},"type":"track"}],
         "total":2}
    """

    private val deezerAlbum = """
        {"id":302127,"title":"Discovery","cover_xl":"https://e-cdns-images.dzcdn.net/images/cover/x/1000x1000.jpg","label":"Parlophone",
         "release_date":"2001-03-07","artist":{"id":27,"name":"Daft Punk"},"type":"album",
         "tracks":{"data":[{"id":3135553,"title":"One More Time","duration":320,"explicit_lyrics":false,"preview":"https://p/1.mp3",
           "artist":{"id":27,"name":"Daft Punk"},"type":"track"}]}}
    """

    private val deezerPlaylist = """
        {"id":908622995,"title":"Electro Hits","description":"Best","nb_tracks":1,"picture_xl":"https://p/xl.jpg",
         "creator":{"id":5,"name":"Deezer Electro"},"type":"playlist","tracks":{"data":[]}}
    """

    @Test fun deezerTracks() {
        val items = j(deezerSearch).path("data").arr!!
        val t = DeezerProvider.parseTrack(items[0])!!
        assertEquals("3135556", t.id)
        assertEquals(Source.DEEZER, t.source)
        assertEquals(224_000, t.durationMs)
        assertEquals("Discovery", t.album)
        assertEquals("302127", t.albumId)
        assertEquals("27", t.artists[0].id)
        assertTrue(t.artworkUrl!!.contains("1000x1000"))
        assertTrue(DeezerProvider.parseTrack(items[1])!!.explicit)
    }

    @Test fun deezerAlbumFillsTracks() {
        val a = j(deezerAlbum)
        val ref = DeezerProvider.parseAlbum(a)!!
        assertEquals("Daft Punk", ref.subtitle)
        val t = DeezerProvider.parseTrack(a.path("tracks", "data", 0), a)!!
        assertEquals("Discovery", t.album)
        assertEquals("302127", t.albumId)
        assertEquals(ref.artworkUrl, t.artworkUrl)
        val p = DeezerProvider.parsePlaylist(j(deezerPlaylist))!!
        assertEquals("Deezer Electro", p.subtitle)
        assertEquals(CollectionType.PLAYLIST, p.type)
        assertNull(DeezerProvider.parseTrack(j(deezerPlaylist)))
    }

    @Test fun deezerLinks() {
        assertEquals("track" to "3135556", DeezerProvider.parseLink("https://www.deezer.com/en/track/3135556"))
        assertEquals("album" to "302127", DeezerProvider.parseLink("https://deezer.com/album/302127?utm=x"))
        assertEquals("playlist" to "908622995", DeezerProvider.parseLink("https://www.deezer.com/fr/playlist/908622995"))
        assertNull(DeezerProvider.parseLink("https://www.deezer.com/en/"))
        assertNull(DeezerProvider.parseLink("https://example.com/track/1"))
    }

    @Test fun appleLinksKeepTheirStoreAndSkipPlaylists() {
        assertEquals("jp", AppleMusicProvider.storefront("https://music.apple.com/jp/album/x/1440857781?i=1440858191"))
        assertEquals("gb", AppleMusicProvider.storefront("https://itunes.apple.com/gb/album/id1440857781"))
        assertNull(AppleMusicProvider.storefront("https://music.apple.com/song/123"))
        assertNull(AppleMusicProvider.parseLink("https://music.apple.com/us/station/pure-chill/ra.1460585779"))
        assertNull(AppleMusicProvider.parseLink("https://music.apple.com/us/playlist/x/pl.u-abc?i=123"))
        assertNull(AppleMusicProvider.parseLink("https://example.com/album/x/123"))
    }

    @Test fun deezerShortLinks() {
        assertTrue(DeezerProvider.isShortLink("https://link.deezer.com/s/30ClGDyuBAgH4uJbOtX5q"))
        assertTrue(DeezerProvider.isShortLink("https://deezer.page.link/AbCd1234"))
        assertFalse(DeezerProvider.isShortLink("https://www.deezer.com/track/1"))
        val page = """<html><meta property="og:url" content="https://www.deezer.com/en/track/3135556?utm_source=x"></html>"""
        assertEquals("track" to "3135556", DeezerProvider.parseLink(DeezerProvider.linkIn(page)!!))
        assertNull(DeezerProvider.linkIn("<a href=\"https://www.deezer.com/en/\">"))
    }

    @Test fun deezerPreviewLinksExpire() {
        val now = 1_700_000_000_000L
        val url = { exp: Long -> "https://cdnt-preview.dzcdn.net/api/1/1/a/b/0/c.mp3?hdnea=exp=$exp~acl=/api/1/1/a/b/0/c.mp3*~data=user_id=0~hmac=ff" }
        assertTrue(DeezerProvider.fresh(url(now / 1000 + 900), now - 60_000, now))
        assertFalse(DeezerProvider.fresh(url(now / 1000 - 10), now - 60_000, now))
        assertFalse(DeezerProvider.fresh(url(now / 1000 + 30), now, now))
        // no exp in it: only an hour
        assertTrue(DeezerProvider.fresh("https://e-cdns-preview-1.dzcdn.net/stream/x.mp3", now - 10 * 60_000, now))
        assertFalse(DeezerProvider.fresh("https://e-cdns-preview-1.dzcdn.net/stream/x.mp3", now - 2 * 60 * 60_000, now))
    }

    @Test fun shareLinks() {
        val d = NocturneLinks.of(Track("3135556", Source.DEEZER, "x"))!!
        assertEquals("https://www.deezer.com/track/3135556", NocturneLinks.target(d))
        val a = NocturneLinks.of(Track("697195787", Source.APPLE_MUSIC, "x"))!!
        assertEquals("https://music.apple.com/song/697195787", NocturneLinks.target(a))
        assertNull(NocturneLinks.target("nocturne://open/t/m/https%3A%2F%2Fevil.com"))
    }
}
