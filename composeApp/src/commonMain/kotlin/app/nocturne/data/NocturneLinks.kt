package app.nocturne.data

import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Our own share links: https://lenny-akumu.github.io/Nocturne/l#t/y/<id> (track / album / playlist on a source).
 * The page hands it to the app as nocturne://open/…; pasted into search it plays or opens right away.
 */
object NocturneLinks {
    const val PAGE = "https://lenny-akumu.github.io/Nocturne/l"
    val pending = MutableStateFlow<String?>(null)

    private val sources = mapOf(Source.YOUTUBE_MUSIC to "y", Source.SPOTIFY to "s", Source.SOUNDCLOUD to "c", Source.APPLE_MUSIC to "m", Source.DEEZER to "d")

    private fun build(kind: Char, source: Source, id: String): String? {
        val s = sources[source] ?: return null
        if (id.isBlank() || id.startsWith("me:")) return null
        return "$PAGE#$kind/$s/${encode(id)}"
    }

    fun of(t: Track): String? = build('t', t.source, t.url?.takeIf { t.source == Source.SOUNDCLOUD } ?: t.id)

    fun of(r: CollectionRef): String? = when (r.type) {
        CollectionType.ALBUM -> build('a', r.source, r.id)
        CollectionType.PLAYLIST -> build('p', r.source, r.id)
        else -> null
    }

    fun isOurs(url: String): Boolean = url.trim().let { it.startsWith(PAGE, true) || it.startsWith("nocturne://open", true) }

    /** The source's own url for one of our links, or null if it isn't one. */
    fun target(url: String): String? {
        val u = url.trim()
        val rest = when {
            u.startsWith("$PAGE#", true) -> u.substring(PAGE.length + 1)
            u.startsWith("$PAGE.html#", true) -> u.substring(PAGE.length + 6)
            u.startsWith("nocturne://open/", true) -> u.substring(16)
            else -> return null
        }
        val parts = rest.split('/', limit = 3)
        if (parts.size < 3) return null
        val (kind, src, raw) = parts
        val id = decode(raw.substringBefore('?')).ifBlank { return null }
        return when (src) {
            "y" -> when (kind) {
                "t" -> "https://music.youtube.com/watch?v=$id"
                "a" -> if (id.startsWith("MPREb")) "https://music.youtube.com/browse/$id" else "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
                "p" -> "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
                else -> null
            }
            "s" -> when (kind) {
                "t" -> "https://open.spotify.com/track/$id"
                "a" -> "https://open.spotify.com/album/$id"
                "p" -> "https://open.spotify.com/playlist/$id"
                else -> null
            }
            "m" -> id.takeIf { it.all(Char::isDigit) }?.let {
                when (kind) {
                    "t" -> "https://music.apple.com/song/$it"
                    "a" -> "https://music.apple.com/album/$it"
                    else -> null
                }
            }
            "d" -> id.takeIf { it.all(Char::isDigit) }?.let {
                when (kind) {
                    "t" -> "https://www.deezer.com/track/$it"
                    "a" -> "https://www.deezer.com/album/$it"
                    "p" -> "https://www.deezer.com/playlist/$it"
                    else -> null
                }
            }
            "c" -> id.takeIf { it.startsWith("https://soundcloud.com/") || it.startsWith("https://on.soundcloud.com/") }
            else -> null
        }
    }

    fun handle(url: String): Boolean {
        val t = target(url) ?: return false
        pending.value = t
        return true
    }

    private fun encode(s: String) = buildString {
        s.encodeToByteArray().forEach { b ->
            val c = b.toInt().toChar()
            if (c.isLetterOrDigit() && c.code < 128 || c in "-_.~:") append(c)
            else append('%').append(((b.toInt() and 0xff) or 0x100).toString(16).substring(1).uppercase())
        }
    }

    private fun decode(s: String): String {
        if ('%' !in s) return s
        val out = ArrayList<Byte>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                s.substring(i + 1, i + 3).toIntOrNull(16)?.let { out += it.toByte(); i += 3; continue }
            }
            c.toString().encodeToByteArray().forEach { out += it }
            i++
        }
        return out.toByteArray().decodeToString()
    }
}
