package app.nocturne.data

import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class CloudMergeTest {
    private fun tr(id: String) = Track(id, Source.YOUTUBE_MUSIC, id)
    private fun keys(l: List<Track>) = l.map { it.id }

    @Test
    fun unlikeHereStaysUnliked() {
        val base = LibraryPart(liked = listOf(tr("a"), tr("b")))
        val local = LibraryPart(liked = listOf(tr("a")))
        val remote = LibraryPart(liked = listOf(tr("c"), tr("a"), tr("b")))
        assertEquals(listOf("c", "a"), keys(CloudMerge.library(base, local, remote).liked))
    }

    @Test
    fun unlikeThereStaysUnliked() {
        val base = LibraryPart(liked = listOf(tr("a"), tr("b")))
        val local = LibraryPart(liked = listOf(tr("d"), tr("a"), tr("b")))
        val remote = LibraryPart(liked = listOf(tr("a")))
        assertEquals(listOf("d", "a"), keys(CloudMerge.library(base, local, remote).liked))
    }

    @Test
    fun deletedPlaylistDoesNotComeBack() {
        val p1 = LocalPlaylist("p1", "One", listOf(tr("a")))
        val p2 = LocalPlaylist("p2", "Two", listOf(tr("b")))
        val base = LibraryPart(playlists = listOf(p1, p2))
        val local = LibraryPart(playlists = listOf(p2.copy(tracks = listOf(tr("b"), tr("x")))))
        val remote = LibraryPart(playlists = listOf(p1, p2, LocalPlaylist("p3", "Three")))
        val out = CloudMerge.library(base, local, remote).playlists
        assertEquals(listOf("p2", "p3"), out.map { it.id })
        assertEquals(listOf("b", "x"), keys(out.first().tracks))
    }

    @Test
    fun bothEditedPlaylistKeepsBoth() {
        val base = LocalPlaylist("p", "P", listOf(tr("a"), tr("b")))
        val local = base.copy(tracks = listOf(tr("a"), tr("b"), tr("l")))
        val remote = base.copy(tracks = listOf(tr("b"), tr("r")))
        val out = CloudMerge.library(LibraryPart(playlists = listOf(base)), LibraryPart(playlists = listOf(local)), LibraryPart(playlists = listOf(remote))).playlists.single()
        assertEquals(listOf("b", "l", "r"), keys(out.tracks))
    }

    @Test
    fun firstSignInIsUnion() {
        val out = CloudMerge.library(null, LibraryPart(liked = listOf(tr("a"))), LibraryPart(liked = listOf(tr("b"))))
        assertEquals(listOf("a", "b"), keys(out.liked))
    }

    @Test
    fun playCountsAddUp() {
        val base = HistoryPart(plays = listOf(PlayEvent("x", 1)), playCounts = mapOf("x" to 5))
        val local = HistoryPart(plays = listOf(PlayEvent("x", 2), PlayEvent("x", 1)), playCounts = mapOf("x" to 7))
        val remote = HistoryPart(plays = listOf(PlayEvent("x", 3), PlayEvent("x", 1)), playCounts = mapOf("x" to 6))
        val out = CloudMerge.history(base, local, remote)
        assertEquals(8, out.playCounts["x"])
        assertEquals(listOf(3L, 2L, 1L), out.plays.map { it.t })
    }

    @Test
    fun clearedHistoryStaysCleared() {
        val base = HistoryPart(plays = listOf(PlayEvent("x", 10)), playCounts = mapOf("x" to 1))
        val remote = HistoryPart(plays = listOf(PlayEvent("y", 20), PlayEvent("x", 10)), playCounts = mapOf("x" to 1, "y" to 1))
        val out = CloudMerge.history(base, HistoryPart(), remote)
        assertEquals(listOf("y"), out.plays.map { it.k })
    }
}
