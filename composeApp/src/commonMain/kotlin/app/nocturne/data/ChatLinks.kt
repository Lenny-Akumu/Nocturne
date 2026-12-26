package app.nocturne.data

import androidx.compose.runtime.mutableStateMapOf
import app.nocturne.AppGraph
import app.nocturne.model.MediaEntry
import app.nocturne.model.Track
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Song links in chat messages, shown as songs. */
object ChatLinks {
    private val any = Regex("""(?:https?://|nocturne://open/)\S+""", RegexOption.IGNORE_CASE)

    // exact hosts only: the text comes from someone else
    private val songs = listOf(
        """https?://(?:(?:www|music|m)\.)?youtube\.com/(?:watch\?(?:\S*&)?v=|shorts/)[A-Za-z0-9_-]{11}(?![A-Za-z0-9_-])\S*""",
        """https?://youtu\.be/[A-Za-z0-9_-]{11}(?![A-Za-z0-9_-])\S*""",
        """https?://open\.spotify\.com/(?:intl-[a-z-]+/)?track/[A-Za-z0-9]{22}(?:[?#]\S*)?""",
        """https?://music\.apple\.com/(?:\S*/)?song/\S+""",
        """https?://music\.apple\.com/\S+[?&]i=\d+\S*""",
        """https?://(?:www\.)?deezer\.com/(?:[a-z]{2}/)?track/\d+(?:[?#]\S*)?""",
        """https?://(?:(?:www|m)\.)?soundcloud\.com/[^/\s?#]+/(?!(?:sets|tracks|albums|likes|reposts|followers|following|popular-tracks)(?:[/?#]|$))[^/\s?#]+/?(?:[?#]\S*)?""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    private val cache = mutableStateMapOf<String, Track>()
    private val gate = Semaphore(3)

    /** The first song link in [text], as written there. */
    fun find(text: String): String? = any.findAll(text).map { it.value.trimEnd('.', ',', ')', '"', '!', ';') }.firstOrNull(::isSong)

    /** [text] is a song link and nothing else. */
    fun only(text: String): String? = find(text)?.takeIf { it == text.trim() }

    fun without(text: String, link: String): String = text.replaceFirst(link, "").replace(Regex("[ \\t]{2,}"), " ").trim()

    fun cached(link: String): Track? = cache[link]

    suspend fun resolve(link: String): Track? = cache[link] ?: gate.withPermit {
        cache[link] ?: try {
            (AppGraph.instance.openUrl(link) as? MediaEntry.Song)?.track?.also {
                if (cache.size >= 200) cache.clear()
                cache[link] = it
            }
        } catch (e: Exception) {
            if (e.isCancellation()) throw e
            null
        }
    }

    private fun isSong(link: String): Boolean {
        val url = if (NocturneLinks.isOurs(link)) NocturneLinks.target(link) ?: return false else link
        return songs.any { it.matches(url) }
    }
}
