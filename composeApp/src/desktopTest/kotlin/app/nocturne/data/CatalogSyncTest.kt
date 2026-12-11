package app.nocturne.data

import app.nocturne.model.Source
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

// Apple Music and Deezer stay on each device and never reach the account.
class CatalogSyncTest {
    private val full = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    // what a version from before Apple Music / Deezer knows
    @Suppress("unused") private enum class OldSource { YOUTUBE_MUSIC, SPOTIFY, SOUNDCLOUD, LOCAL }

    @Serializable
    private data class OldSettings(
        val enabledSources: Set<OldSource> = setOf(OldSource.YOUTUBE_MUSIC),
        val sourceOrder: List<OldSource> = emptyList(),
        val defaultSearchSource: OldSource = OldSource.YOUTUBE_MUSIC,
    )

    private fun synced(s: Settings) = CloudMerge.stripDeviceSources(full.encodeToJsonElement(Settings.serializer(), s).jsonObject)

    @Test
    fun pushedSettingsHaveNoCatalogSources() {
        val s = Settings(
            enabledSources = setOf(Source.YOUTUBE_MUSIC, Source.DEEZER, Source.APPLE_MUSIC),
            sourceOrder = listOf(Source.DEEZER, Source.SOUNDCLOUD, Source.APPLE_MUSIC, Source.YOUTUBE_MUSIC),
            defaultSearchSource = Source.DEEZER,
        )
        val o = synced(s)
        assertFalse("DEEZER" in o.toString() || "APPLE_MUSIC" in o.toString())
        // an older version reads it fine
        val old = full.decodeFromJsonElement(OldSettings.serializer(), o)
        assertEquals(setOf(OldSource.YOUTUBE_MUSIC), old.enabledSources)
        assertEquals(listOf(OldSource.SOUNDCLOUD, OldSource.YOUTUBE_MUSIC), old.sourceOrder)
        // ...and couldn't before
        assertFailsWith<SerializationException> { full.decodeFromJsonElement(OldSettings.serializer(), full.encodeToJsonElement(Settings.serializer(), s)) }
    }

    @Test
    fun anotherDevicesDefaultDoesNotUndoAnOptOut() {
        // device A turned Deezer off; device B (fresh update) has it on and B's settings come down
        val a = Settings(enabledSources = setOf(Source.YOUTUBE_MUSIC, Source.APPLE_MUSIC), catalogSourcesAdded = true)
        val b = Settings(enabledSources = setOf(Source.YOUTUBE_MUSIC, Source.SPOTIFY, Source.APPLE_MUSIC, Source.DEEZER))
        val pulled = full.decodeFromJsonElement(Settings.serializer(), synced(b))
        val next = CloudMerge.keepDeviceSources(pulled, a)
        assertEquals(setOf(Source.YOUTUBE_MUSIC, Source.SPOTIFY, Source.APPLE_MUSIC), next.enabledSources)
    }

    @Test
    fun remoteFromAnOlderBuildCantTurnCatalogsBackOn() {
        val local = Settings(enabledSources = setOf(Source.YOUTUBE_MUSIC))
        val remote = Settings(enabledSources = setOf(Source.SOUNDCLOUD, Source.DEEZER, Source.APPLE_MUSIC), defaultSearchSource = Source.DEEZER)
        val next = CloudMerge.keepDeviceSources(remote, local)
        assertEquals(setOf(Source.SOUNDCLOUD), next.enabledSources)
        assertEquals(Source.YOUTUBE_MUSIC, next.defaultSearchSource)
    }

    @Test
    fun localOrderAndDefaultStay() {
        val local = Settings(
            sourceOrder = listOf(Source.DEEZER, Source.YOUTUBE_MUSIC, Source.SOUNDCLOUD),
            defaultSearchSource = Source.DEEZER,
        )
        val pulled = Settings(sourceOrder = listOf(Source.SOUNDCLOUD, Source.YOUTUBE_MUSIC), defaultSearchSource = Source.YOUTUBE_MUSIC)
        val next = CloudMerge.keepDeviceSources(pulled, local)
        assertEquals(listOf(Source.DEEZER, Source.SOUNDCLOUD, Source.YOUTUBE_MUSIC), next.sourceOrder)
        assertEquals(Source.DEEZER, next.defaultSearchSource)
    }

    @Test
    fun neverLeftWithNoSource() {
        val next = CloudMerge.keepDeviceSources(Settings(enabledSources = setOf(Source.DEEZER)), Settings(enabledSources = setOf(Source.SPOTIFY)))
        assertEquals(setOf(Source.YOUTUBE_MUSIC), next.enabledSources)
    }
}
