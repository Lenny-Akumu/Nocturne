package app.nocturne.data

import app.nocturne.i18n.t
import kotlinx.serialization.Serializable

/** The messages of the open chat, kept in id order with one copy of each. */
class ChatTimeline {
    var messages: List<ChatMessage> = emptyList()
        private set

    /** Newest id a poll returned. Our own sends don't move it, so a reply that landed just before ours is still fetched. */
    var polled = 0L
        private set

    /** Polls in a row that brought nothing new (for backing off). */
    var quiet = 0
        private set

    /** Where the next poll starts: after [polled], or a bit earlier to see "Seen" on my recent messages. */
    fun nextAfter(me: String?): Long {
        val waiting = messages.takeLast(30).firstOrNull { it.from == me && !it.read }?.id
        return if (waiting != null) minOf(polled, waiting - 1) else polled
    }

    /** Returns the messages that weren't there before. */
    fun addPolled(fresh: List<ChatMessage>): List<ChatMessage> {
        fresh.maxOfOrNull { it.id }?.let { if (it > polled) polled = it }
        val have = messages.mapTo(HashSet()) { it.id }
        val added = fresh.filter { it.id !in have }
        messages = merge(messages, fresh)
        quiet = if (added.isEmpty()) quiet + 1 else 0
        return added
    }

    fun addSent(m: ChatMessage) {
        messages = merge(messages, listOf(m))
        quiet = 0
    }

    fun clear() { messages = emptyList(); polled = 0; quiet = 0 }

    /** How long to wait before the next poll: quick while talking, slower once it's been quiet a while. */
    fun pollDelayMs(): Long = when {
        quiet < 15 -> 4_000L
        quiet < 45 -> 10_000L
        else -> 20_000L
    }

    companion object {
        /** Newer copies win (read marks change); sorted by id. */
        fun merge(have: List<ChatMessage>, fresh: List<ChatMessage>): List<ChatMessage> {
            if (fresh.isEmpty()) return have
            val byId = LinkedHashMap<Long, ChatMessage>()
            have.forEach { byId[it.id] = it }
            fresh.forEach { byId[it.id] = it }
            return byId.values.sortedBy { it.id }
        }
    }
}

object Unread {
    /** What the badges show: the server's counts, minus the chat that's on screen. */
    fun display(server: Map<String, Int>, open: String?): Map<String, Int> =
        server.filter { (id, n) -> id != open && n > 0 }

    /** Tell the server when it still counts some as unread, or when new ones just showed up in the open chat. */
    fun shouldMark(server: Map<String, Int>, friend: String, freshIncoming: Boolean): Boolean =
        freshIncoming || (server[friend] ?: 0) > 0
}

/** What was already announced to this account on this device. */
@Serializable
data class SocialSeen(val user: String, val messages: Map<String, Long> = emptyMap(), val requests: Set<String> = emptySet())

object SocialNews {
    data class News(val messages: List<ChatMessage>, val requests: List<String>, val seen: SocialSeen) {
        val any get() = messages.isNotEmpty() || requests.isNotEmpty()
    }

    /** Each message and request is news once. The first look at an account only takes note of what's there. */
    fun next(seen: SocialSeen?, me: String, last: Map<String, ChatMessage>, unread: Map<String, Int>, incoming: Set<String>, open: String?): News {
        val old = seen?.takeIf { it.user == me }
        val now = SocialSeen(me, last.mapValues { (id, m) -> maxOf(m.id, old?.messages?.get(id) ?: 0) }, incoming)
        if (old == null) return News(emptyList(), emptyList(), now)
        val fresh = last.filter { (id, m) -> id != open && m.from != me && (unread[id] ?: 0) > 0 && m.id > (old.messages[id] ?: 0) }
        return News(fresh.values.sortedByDescending { it.id }, incoming.filter { it !in old.requests }, now)
    }
}

/** When to write the now-playing row. */
object NowPlayingRule {
    /** What this device last wrote; key null means the row was deleted. */
    data class Sent(val key: String?, val playing: Boolean, val beat: Int)

    val OFF = Sent(null, false, 0)

    sealed interface Step {
        data object Nothing : Step
        data object Delete : Step
        data class Publish(val playing: Boolean) : Step
    }

    fun next(sharing: Boolean, key: String?, playing: Boolean, beat: Int, last: Sent?): Step = when {
        !sharing -> if (last == OFF) Step.Nothing else Step.Delete
        key == null -> Step.Nothing
        playing -> if (last == Sent(key, true, beat)) Step.Nothing else Step.Publish(true)
        // paused: only the device that was playing says so; a song restored at launch stays quiet
        last != null && last.key != null && last.playing -> Step.Publish(false)
        else -> Step.Nothing
    }
}

/** When to write or remove the Music DNA row. */
object DnaRule {
    const val OFF = "off"

    enum class Action { NOTHING, PUBLISH, DELETE }

    /** [mark]: what was last written ([OFF] after a delete); [hash]: today's card, null when there's nothing to show yet. */
    fun action(sharing: Boolean, mark: String?, hash: String?): Action = when {
        !sharing -> if (mark == OFF) Action.NOTHING else Action.DELETE
        hash == null || mark == hash -> Action.NOTHING
        else -> Action.PUBLISH
    }

    fun sharing(s: Settings) = s.shareListening && !s.pauseHistory
}

/** How long the friends refresh sleeps. */
object SocialPoll {
    /** The small "anything new?" check between full refreshes, and while the app is out of sight. */
    const val CHECK_MS = 45_000L
    const val AWAY_MS = 90_000L

    fun delayMs(status: SocialStatus, friends: Int, requests: Int, watching: Boolean, idleRounds: Int): Long = when {
        status == SocialStatus.NOT_SET_UP -> 10 * 60_000L
        watching -> 45_000L
        friends == 0 && requests == 0 -> 5 * 60_000L
        idleRounds >= 3 -> 3 * 60_000L
        else -> 45_000L
    }
}

/** Friendly words for what went wrong; never the server's own text or address. */
object SocialErrors {
    fun missing(e: Cloud.CloudError) =
        e.status == 404 || e.code in setOf("PGRST205", "PGRST202", "PGRST204", "42P01", "42883", "42703")

    fun message(e: Throwable): String = when {
        e.isCancellation() -> t("Something went wrong")
        e is Cloud.CloudError -> cloud(e)
        // ours, already in the user's language ("Not signed in", "Sign-in failed")
        e is IllegalStateException -> e.message?.takeIf { safe(it) } ?: t("Something went wrong")
        else -> NetErrors.message(e).takeIf { it != e.message && it != e::class.simpleName && safe(it) } ?: t("No connection")
    }

    private fun cloud(e: Cloud.CloudError): String {
        val m = e.message.orEmpty()
        return when {
            missing(e) -> t("Friends aren't available yet")
            e.code == "P0001" -> when {
                m.contains("cooldown") -> t("You can send this person a new request tomorrow.")
                m.contains("open requests") -> t("You have too many open requests. Wait for some answers first.")
                m.contains("blocked") -> t("You blocked this person. Unblock them first.")
                else -> t("You're doing that too often. Wait a bit and try again.")
            }
            e.code == "42501" -> t("You can only do this with friends.")
            e.code == "23505" -> t("That's already done.")
            e.code == "22023" -> t("Nobody found. Check the code or name.")
            e.code?.startsWith("23") == true -> t("Something went wrong")
            e.status == 401 || e.status == 403 -> t("Sign in again to use friends.")
            e.status == 429 -> t("Too many tries. Wait a minute and try again.")
            e.status >= 500 -> t("The server is having trouble (%s). Try again later", e.status)
            else -> t("Something went wrong")
        }
    }

    private fun safe(s: String) = s.isNotBlank() && s.length < 160 && !s.contains("://") && !s.contains("supabase", ignoreCase = true)
}
