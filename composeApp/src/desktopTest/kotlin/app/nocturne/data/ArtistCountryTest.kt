package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArtistCountryTest {
    @Test fun pickAgreesOrUsesHint() {
        assertEquals("UA", ArtistCountry.pick(listOf("a" to "UA"), null))
        assertEquals("UA", ArtistCountry.pick(listOf("a" to "UA", "b" to "UA"), null))
        assertNull(ArtistCountry.pick(listOf("a" to "UA", "b" to "US"), null))
        assertEquals("UA", ArtistCountry.pick(listOf("a" to "US", "b" to "UA"), "UA"))
        assertEquals("UA", ArtistCountry.pick(listOf("a" to "PL", "a" to "UA"), "UA"))
        assertNull(ArtistCountry.pick(emptyList(), "UA"))
    }

    @Test fun names() {
        assertEquals(ArtistCountry.norm("The Beatles"), ArtistCountry.norm("beatles"))
        assertEquals(ArtistCountry.norm("AC/DC"), ArtistCountry.norm("ac dc"))
    }

    @Test fun hints() {
        assertEquals("UA", ArtistCountry.scriptHint(listOf("Обійми", "Без бою")))
        assertEquals("KR", ArtistCountry.scriptHint(listOf("봄날")))
        assertEquals("JP", ArtistCountry.scriptHint(listOf("夜に駆ける", "あの夢をなぞって")))
        assertNull(ArtistCountry.scriptHint(listOf("FARTANIA", "Slowed")))
    }
}
