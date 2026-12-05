package app.nocturne.data

import app.nocturne.ui.unzip
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class SpotifyExportTest {
    private val playlists = """{"playlists":[{"name":"Night drive","lastModifiedDate":"2025-01-01","items":[
        {"track":{"trackName":"Song A","artistName":"Artist 1","albumName":"Alb","trackUri":"spotify:track:4uLU6hMCjMI75M1A2tKUQC"},"episode":null,"localTrack":null,"addedDate":"2025-01-01"},
        {"track":null,"episode":{"episodeName":"Pod"},"localTrack":null},
        {"track":{"trackName":"Local","artistName":"X","albumName":"","trackUri":"spotify:local:x"}}
    ]}]}"""
    private val library = """{"tracks":[{"artist":"Artist 2","album":"B","track":"Song B","uri":"spotify:track:0eGsygTp906u18L0Oimnem"}],"albums":[],"shows":[]}"""

    @Test fun readsJsonFiles() {
        val r = SpotifyExport.read(listOf("Playlist1.json" to playlists.encodeToByteArray(), "YourLibrary.json" to library.encodeToByteArray())) { null }!!
        assertEquals(1, r.playlists.size)
        assertEquals("Night drive", r.playlists[0].first)
        assertEquals(listOf("Song A"), r.playlists[0].second.map { it.title })
        assertEquals("SPOTIFY:0eGsygTp906u18L0Oimnem", r.liked.single().key)
    }

    @Test fun readsZip() {
        val zip = ByteArrayOutputStream().also { bo ->
            ZipOutputStream(bo).use { z ->
                z.putNextEntry(ZipEntry("Spotify Account Data/Playlist1.json")); z.write(playlists.encodeToByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("Spotify Account Data/YourLibrary.json")); z.write(library.encodeToByteArray()); z.closeEntry()
            }
        }.toByteArray()
        val r = SpotifyExport.read(listOf("my_spotify_data.zip" to zip)) { unzip(it) }!!
        assertEquals(1, r.playlists.size)
        assertEquals(1, r.liked.size)
    }
}
