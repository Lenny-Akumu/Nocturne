package app.nocturne.data

import app.nocturne.model.Source
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SuggestSourcesTest {
    private val all = setOf(Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD, Source.SPOTIFY)

    @Test
    fun switchedOffServiceIsMutedButSearchedStill() {
        val s = Settings(enabledSources = all, homeHidden = setOf(HomeBlocks.sourceKey(Source.YOUTUBE_MUSIC)), sourceOrder = listOf(Source.SPOTIFY, Source.SOUNDCLOUD))
        assertEquals(setOf(Source.SOUNDCLOUD, Source.SPOTIFY), s.suggestSources)
        assertEquals(setOf(Source.YOUTUBE_MUSIC), s.suggestOff)
        assertFalse(s.suggests(Source.YOUTUBE_MUSIC))
        // off app-wide or local files aren't "muted"
        assertTrue(s.suggests(Source.LOCAL))
        // the default search source is muted: the first one on in the user's order leads
        assertEquals(Source.SPOTIFY, s.primarySource)
    }

    @Test
    fun allOffFallsBackToEverything() {
        val s = Settings(enabledSources = all, homeHidden = all.map { HomeBlocks.sourceKey(it) }.toSet())
        assertEquals(all, s.suggestSources)
        assertTrue(s.suggestOff.isEmpty())
        assertEquals(Source.YOUTUBE_MUSIC, s.primarySource)
    }

    @Test
    fun oldSettingsFileGetsTheAccountsTabDefaults() {
        val s = Json { ignoreUnknownKeys = true }.decodeFromString(Settings.serializer(), """{"homeHidden":["recommended"]}""")
        assertTrue(s.accountsHidden.isEmpty())
        assertTrue(s.nocturneFirst)
        assertEquals(s.enabledSources, s.suggestSources)
    }

    @Test
    fun accountsTabLayoutStaysOnTheDevice() {
        // like libraryTabs and homeHidden: each device has its own accounts signed in
        assertTrue(Cloud.isLocalSetting("accountsHidden"))
        assertTrue(Cloud.isLocalSetting("nocturneFirst"))
        assertTrue(Cloud.isLocalSetting("homeHidden"))
        assertFalse(Cloud.isLocalSetting("enabledSources"))
    }
}
