package app.nocturne.data

import app.nocturne.model.Source
import app.nocturne.ui.screens.LibraryTab
import app.nocturne.ui.screens.libraryTabs
import kotlin.test.Test
import kotlin.test.assertEquals

class OrderTest {
    @Test
    fun sourcesFollowTheUsersOrder() {
        val rest = listOf(Source.APPLE_MUSIC, Source.DEEZER)
        assertEquals(listOf(Source.YOUTUBE_MUSIC, Source.SPOTIFY, Source.SOUNDCLOUD) + rest, orderedSources(emptyList()))
        assertEquals(listOf(Source.SPOTIFY, Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD) + rest, orderedSources(listOf(Source.SPOTIFY)))
        assertEquals(listOf(Source.SOUNDCLOUD, Source.SPOTIFY, Source.YOUTUBE_MUSIC) + rest, orderedSources(listOf(Source.SOUNDCLOUD, Source.LOCAL, Source.SPOTIFY, Source.YOUTUBE_MUSIC)))
    }

    @Test
    fun libraryTabsKeepUnknownAndNewOnes() {
        val tabs = libraryTabs(listOf("SMART", "gone", "SONGS"))
        assertEquals(LibraryTab.SMART, tabs.first())
        assertEquals(LibraryTab.SONGS, tabs[1])
        assertEquals(LibraryTab.entries.size, tabs.size)
    }
}
