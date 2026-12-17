package app.nocturne.data

import app.nocturne.model.words
import app.nocturne.model.CollectionRef
import app.nocturne.model.MediaEntry
import app.nocturne.model.Track

/**
 * "No Russian content": spots Russian by letters Ukrainian doesn't have (ы э ё), common Russian-only words,
 * and well-known Russian artists that go by Latin names. Plain shared Cyrillic is left alone,
 * so Ukrainian songs without і/ї/є still pass.
 */
object RuFilter {
    private val ruOnly = Regex("[ыэёЫЭЁ]")
    // Belarusian, Kazakh, Mongolian and others share ы/э/ё but always bring letters of their own
    private val notRu = Regex("[ўЎіІїЇєЄґҐәӘғҒқҚңҢөӨұҰүҮһҺ]")
    private val words = setOf(
        "что", "чтобы", "меня", "тебя", "себя", "любовь", "когда", "только", "сердце", "нет",
        "ночь", "город", "сейчас", "почему", "теперь", "всегда", "никогда",
        "тобой", "мной", "россия", "русский", "русская", "пацаны", "девочка",
    )
    private val artists = setOf(
        "morgenshtern", "моргенштерн", "instasamka", "инстасамка", "kizaru", "big baby tape", "obladaet",
        "zivert", "little big", "shaman", "шаман", "egor kreed", "егор крид", "timati", "тимати", "basta", "баста",
        "oxxxymiron", "оксимирон", "face", "pharaoh", "boulevard depo", "slava marlow", "platina", "mayot",
        "scally milano", "gone.fludd", "monetochka", "монеточка", "polina gagarina", "полина гагарина",
        "philipp kirkorov", "филипп киркоров", "dima bilan", "дима билан", "leningrad", "ленинград",
        "zemfira", "земфира", "splean", "сплин", "ddt", "ддт", "lyube", "любэ", "kino", "кино", "t.a.t.u.",
        "тату", "mumiy troll", "мумий тролль", "macan", "jony", "hammali & navai", "hammali", "navai",
        "miyagi & andy panda", "andy panda", "anna asti", "анна асти", "dzharakhov", "джарахов", "cream soda",
        "lida", "dora", "дора", "kunteynir", "алла пугачева", "alla pugacheva", "григорий лепс", "grigory leps",
        "стас михайлов", "stas mikhaylov", "ваня дмитриенко", "vanya dmitrienko", "soda luv", "lovv66",
        "aarne", "toxi\$", "uglystephan", "markul", "noize mc", "кровосток", "krovostok", "ic3peak",
    )

    private fun russianText(s: String): Boolean {
        if (s.isBlank() || notRu.containsMatchIn(s)) return false
        if (ruOnly.containsMatchIn(s)) return true
        return s.lowercase().words().any { it in words }
    }

    private fun russianArtist(name: String) = name.lowercase().trim() in artists

    fun russian(t: Track): Boolean =
        t.artists.any { russianArtist(it.name) } || russianText(t.title) || t.artists.any { russianText(it.name) }

    fun russian(r: CollectionRef): Boolean =
        russianArtist(r.title) || russianText(r.title) || r.subtitle?.split(" · ", ", ", " & ")?.any { russianArtist(it) || russianText(it) } == true

    fun russian(e: MediaEntry): Boolean = when (e) {
        is MediaEntry.Song -> russian(e.track)
        is MediaEntry.Collection -> russian(e.ref)
    }
}
