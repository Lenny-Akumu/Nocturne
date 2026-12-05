package app.nocturne.data

import app.nocturne.model.ArtistRef
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuFilterTest {
    private fun t(title: String, artist: String) = Track(id = title, source = Source.YOUTUBE_MUSIC, title = title, artists = listOf(ArtistRef(artist)))

    @Test fun russian() {
        assertTrue(RuFilter.russian(t("Группа крови", "Кино")))
        assertTrue(RuFilter.russian(t("Ты моя", "Someone")))
        assertTrue(RuFilter.russian(t("Что такое осень", "ДДТ")))
        assertTrue(RuFilter.russian(t("Cadillac", "MORGENSHTERN")))
    }

    @Test fun notRussian() {
        assertFalse(RuFilter.russian(t("Стефанія", "Kalush Orchestra")))
        assertFalse(RuFilter.russian(t("Мама", "Скрябін")))
        assertFalse(RuFilter.russian(t("Я тебе люблю", "Океан Ельзи")))
        assertFalse(RuFilter.russian(t("Друже", "Без обмежень")))
        assertFalse(RuFilter.russian(t("Обичам те", "Bulgarian artist")))
        assertFalse(RuFilter.russian(t("Numb", "Linkin Park")))
        assertFalse(RuFilter.russian(t("Купала", "ONUKA")))
    }
}
