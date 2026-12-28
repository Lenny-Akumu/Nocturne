package app.nocturne.data

import app.nocturne.AppForeground
import app.nocturne.AppGraph
import app.nocturne.FileStore
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.nowMillis
import app.nocturne.secureRandomBytes
import app.nocturne.sha1Hex
import app.nocturne.source.arr
import app.nocturne.source.bool
import app.nocturne.source.num
import app.nocturne.source.path
import app.nocturne.source.str
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** System notification about friends. [tag]: the friend's id, or [REQUESTS_TAG]. */
expect fun notifySocial(tag: String, title: String, text: String)
expect fun clearSocialNotice(tag: String)
/** Asks for the notification permission where that has to happen on screen. */
expect fun askSocialNotices()

const val REQUESTS_TAG = "requests"

enum class SocialStatus { SIGNED_OUT, LOADING, READY, NOT_SET_UP, OFFLINE }

data class SocialUser(val id: String, val handle: String = "", val name: String = "", val avatar: String? = null) {
    val label: String get() = name.ifBlank { handle.ifBlank { "?" } }
}

data class NowPlaying(val track: Track, val playing: Boolean, val at: Long) {
    /** Still playing, not a row left behind by a closed app. */
    fun live(now: Long = nowMillis()) = playing && now - at < 7 * 60_000L
}

data class Friend(val user: SocialUser, val now: NowPlaying? = null, val dna: MusicDna? = null)

data class FriendRequest(val user: SocialUser, val incoming: Boolean)

data class ChatMessage(
    val id: Long,
    val from: String,
    val to: String,
    val kind: String,
    val body: String,
    val track: Track?,
    val at: Long,
    val read: Boolean,
)

/** One line for the chat list and notifications. */
fun ChatMessage.summary(): String = when (kind) {
    "track" -> "♪ " + (track?.let { "${it.title} · ${it.artistNames}" } ?: t("Song"))
    "blend" -> t("Blend invite")
    else -> ChatLinks.only(body)?.let { ChatLinks.cached(it) }?.let { "♪ ${it.title} · ${it.artistNames}" } ?: body
}

data class SocialState(
    val status: SocialStatus = SocialStatus.SIGNED_OUT,
    val me: SocialUser? = null,
    val code: String? = null,
    val friends: List<Friend> = emptyList(),
    val requests: List<FriendRequest> = emptyList(),
    /** Unread messages by friend id, as the badges show them (not the chat on screen). */
    val unread: Map<String, Int> = emptyMap(),
    /** Newest message with each friend. */
    val last: Map<String, ChatMessage> = emptyMap(),
    /** People I blocked (loaded while the friends page is open). */
    val blocked: List<SocialUser> = emptyList(),
    val error: String? = null,
    /** Unread by friend id as the server counts them, the open chat included. */
    val serverUnread: Map<String, Int> = emptyMap(),
) {
    val pendingIn: Int get() = requests.count { it.incoming }
    val unreadTotal: Int get() = unread.values.sum()
    fun user(id: String): SocialUser? = friends.firstOrNull { it.user.id == id }?.user ?: requests.firstOrNull { it.user.id == id }?.user
}

/** Friends, what they play, Music DNA and chat, on top of the Nocturne account. */
class Social(private val graph: AppGraph, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }
    private val _state = MutableStateFlow(SocialState())
    val state: StateFlow<SocialState> = _state.asStateFlow()
    private val poke = Channel<Unit>(Channel.CONFLATED)
    private val myId get() = graph.cloud.state.value.session?.userId
    private var profileSent: String? = null
    private var lastWrite = 0L
    private var lastSent: NowPlayingRule.Sent? = null
    private val heartbeat = MutableStateFlow(0)
    /** Tells this app's rows apart from the same account on another device. */
    private val device = sha1Hex(secureRandomBytes(16).joinToString(",")).take(12)
    private val watchers = MutableStateFlow(0)
    private var idleRounds = 0
    private val backoff = NetBackoff()
    private var netError: Throwable? = null
    private var polling = false

    /** Chat on screen right now: its messages don't pop a toast or a badge. */
    var openChat: String? = null
        set(v) {
            field = v
            _state.update { it.copy(unread = Unread.display(it.serverUnread, v)) }
        }

    val ready get() = _state.value.status == SocialStatus.READY

    fun start() {
        scope.launch {
            graph.cloud.state.map { it.session?.userId }.distinctUntilChanged().collect { uid ->
                profileSent = null; lastSent = null; idleRounds = 0
                _state.value = SocialState(status = if (uid == null) SocialStatus.SIGNED_OUT else SocialStatus.LOADING)
                loadOutbox(uid)
                if (uid != null) poke.trySend(Unit)
            }
        }
        scope.launch {
            delay(6000)
            while (true) {
                if (!AppForeground.visible.value) {
                    // out of sight: only look for news to notify about
                    if (!alerts || _state.value.status == SocialStatus.NOT_SET_UP) AppForeground.awaitVisible()
                    else {
                        poll { checkNews() }
                        withTimeoutOrNull(maxOf(SocialPoll.AWAY_MS, if (backoff.active) backoff.delayMs() else 0)) { AppForeground.awaitVisible() }
                    }
                    continue
                }
                if (myId != null) poll { refresh() }
                val st = _state.value
                val wait = SocialPoll.delayMs(st.status, st.friends.size, st.requests.size, watchers.value > 0, idleRounds)
                nap(if (backoff.active) maxOf(wait, backoff.delayMs()) else wait)
            }
        }
        // back on screen or back online: catch up right away
        scope.launch { AppForeground.visible.drop(1).filter { it }.collect { idleRounds = 0; backoff.reset(); poke.trySend(Unit) } }
        scope.launch { NetState.offline.drop(1).filter { !it }.collect { backoff.reset(); poke.trySend(Unit) } }
        scope.launch { while (true) { delay(4 * 60_000L); if (graph.player.state.value.isPlaying) heartbeat.update { it + 1 } } }
        scope.launch {
            combine(
                graph.player.state.map { it.current?.key to it.isPlaying }.distinctUntilChanged(),
                graph.settings.state.map { DnaRule.sharing(it) }.distinctUntilChanged(),
                _state.map { it.status == SocialStatus.READY }.distinctUntilChanged(),
                heartbeat,
            ) { a, b, c, d -> listOf(a, b, c, d) }.collectLatest {
                // at most one write every 20 s; a newer change replaces a waiting one
                val wait = lastWrite + 20_000L - nowMillis()
                if (wait > 0) delay(wait)
                runCatching { publishNowPlaying() }
            }
        }
        scope.launch {
            delay(25_000)
            combine(
                graph.settings.state.map { DnaRule.sharing(it) }.distinctUntilChanged(),
                _state.map { it.status == SocialStatus.READY }.distinctUntilChanged(),
            ) { sharing, ready -> sharing to ready }.collectLatest { (sharing, ready) ->
                if (!ready) return@collectLatest
                while (true) {
                    runCatching { syncDna(sharing) }
                    if (!sharing) break
                    delay(6 * 3600_000L)
                }
            }
        }
    }

    private val alerts get() = graph.settings.value.socialAlerts && myId != null

    private suspend fun poll(block: suspend () -> Unit) {
        netError = null
        polling = true
        try { runCatching { block() } } finally { polling = false }
        val e = netError
        if (e == null) backoff.reset()
        // offline: one line per backoff step, not one per poll
        else if (backoff.failed()) AppLog.w("social", "${e.message ?: "offline"} (next try in ${minutes(backoff.delayMs())})")
    }

    /** Sleeps until the next full refresh; a long sleep still peeks for news and ends early if there is some. */
    private suspend fun nap(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, SocialPoll.CHECK_MS)
            if (withTimeoutOrNull(step) { poke.receive() } != null) return
            left -= step
            if (!AppForeground.visible.value) return
            if (left <= 0 || backoff.active || !ready || myId == null) continue
            var news = false
            poll { news = checkNews() }
            if (news) return
        }
    }

    fun refreshAsync() { idleRounds = 0; poke.trySend(Unit) }

    /** A friends page is open: keep the list fresh. Call the returned function when it closes. */
    fun watch(): () -> Unit {
        watchers.update { it + 1 }
        if (graph.settings.value.socialAlerts) askSocialNotices()
        refreshAsync()
        return { watchers.update { (it - 1).coerceAtLeast(0) } }
    }

    /** Screenshot tests only: show a made-up state. */
    internal fun showForQa(s: SocialState) { _state.value = s.copy(serverUnread = s.serverUnread.ifEmpty { s.unread }) }

    // --- calls ---

    private fun missing(e: Cloud.CloudError) = SocialErrors.missing(e)

    /** Runs [block]; a missing table means the account side isn't set up yet. */
    private suspend fun <T> call(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Cloud.CloudError) {
        if (missing(e)) _state.update { it.copy(status = SocialStatus.NOT_SET_UP) }
        else AppLog.w("social", "${e.status} ${e.code}: ${e.message}")
        null
    } catch (e: Exception) {
        if (e.isCancellation()) throw e
        // the poll loop logs these once per backoff step; other calls only before it starts backing off
        if (!NetErrors.unreachable(e)) AppLog.w("social", e.message ?: "error")
        else { netError = e; if (!polling && !backoff.active) AppLog.w("social", e.message ?: "offline") }
        if (_state.value.status == SocialStatus.LOADING) _state.update { it.copy(status = SocialStatus.OFFLINE) }
        null
    }

    private suspend fun rest(method: HttpMethod, path: String, body: JsonElement? = null, prefer: String? = null) =
        graph.cloud.rest(method, path, body, prefer)

    /** Same as [call] but tells the screen why it failed, in friendly words. */
    private suspend fun act(block: suspend () -> Unit): String? = try {
        block(); null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.isCancellation()) throw e
        if (e is Cloud.CloudError) {
            if (missing(e)) _state.update { it.copy(status = SocialStatus.NOT_SET_UP) }
            AppLog.w("social", "${e.status} ${e.code}: ${e.message}")
        } else AppLog.w("social", e.message ?: "error")
        SocialErrors.message(e)
    }

    // --- profile & friends ---

    private fun myName(): String =
        graph.settings.value.nickname.trim().ifBlank { graph.cloud.state.value.profile?.displayName.orEmpty() }.take(40)

    private suspend fun ensureProfile() {
        val uid = myId ?: return
        val avatar = graph.cloud.state.value.profile?.avatar.httpsOnly()?.take(500)
        // the handle comes from the account's username on the server; listed here so a rename re-reads it
        val sig = "$uid|${graph.cloud.state.value.profile?.username}|${myName()}|$avatar"
        if (sig == profileSent && _state.value.code != null) return
        // never the email: only the shown name and the photo link
        val row = rest(HttpMethod.Post, "rpc/social_ensure_profile", buildJsonObject {
            put("p_name", myName().ifBlank { null }); put("p_avatar", avatar)
        }).arr?.firstOrNull()
        profileSent = sig
        _state.update {
            it.copy(code = row.path("friend_code").str ?: it.code, me = SocialUser(uid, row.path("handle").str.orEmpty(), myName(), avatar))
        }
    }

    private fun userFrom(e: JsonElement?) = SocialUser(
        id = e.path("user_id").str.orEmpty(),
        handle = e.path("handle").str.orEmpty(),
        name = e.path("display_name").str.orEmpty(),
        avatar = e.path("avatar_url").str.httpsOnly(),
    )

    private fun trackFrom(e: JsonElement?): Track? =
        if (e == null || e is JsonNull) null else runCatching { json.decodeFromJsonElement(Track.serializer(), e).fromFriend() }.getOrNull()

    private fun messageFrom(e: JsonElement?) = ChatMessage(
        id = e.path("id").num ?: 0,
        from = e.path("sender").str.orEmpty(),
        to = e.path("recipient").str.orEmpty(),
        kind = e.path("kind").str ?: "text",
        body = e.path("body").str.orEmpty(),
        track = trackFrom(e.path("track")),
        at = e.path("created_ms").num ?: 0,
        read = e.path("read_ms").num != null,
    )

    suspend fun refresh() {
        val me = myId ?: return
        call {
            ensureProfile()
            val links = rest(HttpMethod.Get, "friendships?select=requester,addressee,status").arr.orEmpty()
            val others = links.map { l -> l.path("requester").str.orEmpty().let { if (it == me) l.path("addressee").str.orEmpty() else it } }.filter { it.isNotEmpty() }.distinct()
            val users = if (others.isEmpty()) emptyMap() else
                rest(HttpMethod.Get, "social_profiles?select=user_id,handle,display_name,avatar_url&user_id=in.(${others.joinToString(",")})").arr.orEmpty()
                    .map(::userFrom).associateBy { it.id }
            val accepted = links.filter { it.path("status").str == "accepted" }
                .map { l -> l.path("requester").str.orEmpty().let { if (it == me) l.path("addressee").str.orEmpty() else it } }
            val pending = links.filter { it.path("status").str == "pending" }.map { l ->
                val incoming = l.path("addressee").str == me
                val other = if (incoming) l.path("requester").str.orEmpty() else l.path("addressee").str.orEmpty()
                FriendRequest(users[other] ?: SocialUser(other), incoming)
            }
            val ids = accepted.joinToString(",")
            val now = if (accepted.isEmpty()) emptyMap() else
                rest(HttpMethod.Get, "now_playing?select=user_id,track,playing,updated_ms&user_id=in.($ids)").arr.orEmpty().mapNotNull { r ->
                    val tr = trackFrom(r.path("track")) ?: return@mapNotNull null
                    r.path("user_id").str.orEmpty() to NowPlaying(tr, r.path("playing").bool ?: false, r.path("updated_ms").num ?: 0)
                }.toMap()
            val dna = if (accepted.isEmpty()) emptyMap() else
                rest(HttpMethod.Get, "music_dna?select=user_id,data&user_id=in.($ids)").arr.orEmpty().mapNotNull { r ->
                    val d = runCatching { json.decodeFromJsonElement(MusicDna.serializer(), r.path("data")!!) }.getOrNull() ?: return@mapNotNull null
                    r.path("user_id").str.orEmpty() to d.fromFriend()
                }.toMap()
            val friends = accepted.map { id -> Friend(users[id] ?: SocialUser(id), now[id], dna[id]) }
                .sortedWith(compareByDescending<Friend> { it.now?.live() == true }.thenByDescending { it.now?.at ?: 0 })
            // one row per person: their newest message and how many I haven't read
            val lastRows = rest(HttpMethod.Post, "rpc/social_last_messages", buildJsonObject { }).arr.orEmpty()
            val last = lastRows.associate { it.path("other").str.orEmpty() to messageFrom(it) }
            val server = lastRows.associate { it.path("other").str.orEmpty() to (it.path("unread").num ?: 0).toInt() }.filterValues { it > 0 }
            val blocked = if (watchers.value > 0) rest(HttpMethod.Post, "rpc/social_blocked", buildJsonObject { }).arr.orEmpty().map(::userFrom) else _state.value.blocked
            val before = _state.value
            val display = Unread.display(server, openChat)
            _state.update {
                it.copy(status = SocialStatus.READY, friends = friends, requests = pending, unread = display, serverUnread = server,
                    last = last, blocked = blocked, error = null)
            }
            val changed = before.friends != friends || before.requests != pending || before.last != last || before.serverUnread != server
            idleRounds = if (changed) 0 else idleRounds + 1
            // the open chat got something while the poll there was asleep
            lookedAt?.let { if ((server[it] ?: 0) > 0) markRead(it) }
            announce(me, last, server, pending.filter { it.incoming }.map { it.user.id }.toSet())
        }
    }

    // --- news ---

    private val lookedAt get() = openChat?.takeIf { AppForeground.visible.value && app.nocturne.ui.Perf.focused }
    private var seen: SocialSeen? = null
    private val newsLock = Mutex()

    /** Two small requests: new messages and friend requests. True when there was something to tell. */
    suspend fun checkNews(): Boolean {
        val me = myId ?: return false
        return call {
            val incoming = rest(HttpMethod.Get, "friendships?select=requester&status=eq.pending&addressee=eq.$me").arr.orEmpty()
                .mapNotNull { it.path("requester").str }.toSet()
            val rows = rest(HttpMethod.Post, "rpc/social_last_messages", buildJsonObject { }).arr.orEmpty()
            announce(me, rows.associate { it.path("other").str.orEmpty() to messageFrom(it) },
                rows.associate { it.path("other").str.orEmpty() to (it.path("unread").num ?: 0).toInt() }, incoming)
        } ?: false
    }

    /** A toast while the app is in front, a system notification otherwise. */
    private suspend fun announce(me: String, last: Map<String, ChatMessage>, unread: Map<String, Int>, incoming: Set<String>): Boolean = newsLock.withLock {
        val old = seen ?: FileStore.read(SEEN)?.let { runCatching { json.decodeFromString(SocialSeen.serializer(), it) }.getOrNull() }
        val news = SocialNews.next(old, me, last, unread, incoming, lookedAt)
        if (news.any) {
            val names = names((news.messages.map { it.from } + news.requests).distinct())
            fun label(id: String) = (names[id] ?: SocialUser(id)).label
            val inFront = AppForeground.visible.value && app.nocturne.ui.Perf.focused
            if (inFront) {
                graph.toast(news.messages.firstOrNull()?.let { t("New message from %s", label(it.from)) } ?: t("New friend request"))
            } else if (graph.settings.value.socialAlerts) {
                news.messages.take(5).forEach { m -> notifySocial(m.from, label(m.from), m.summary().take(300)) }
                if (news.requests.isNotEmpty()) notifySocial(REQUESTS_TAG, t("New friend request"), news.requests.take(5).joinToString(", ") { label(it) })
            }
        }
        if (news.seen != old) runCatching { FileStore.write(SEEN, json.encodeToString(SocialSeen.serializer(), news.seen)) }
        seen = news.seen
        news.any
    }

    private suspend fun names(ids: List<String>): Map<String, SocialUser> {
        val known = ids.mapNotNull { id -> _state.value.user(id)?.takeIf { it.label != "?" } }.associateBy { it.id }
        val rest = ids - known.keys
        if (rest.isEmpty()) return known
        return known + rest(HttpMethod.Get, "social_profiles?select=user_id,handle,display_name,avatar_url&user_id=in.(${rest.joinToString(",")})").arr.orEmpty()
            .map(::userFrom).associateBy { it.id }
    }

    suspend fun find(query: String): Pair<List<SocialUser>, String?> {
        val q = query.trim().removePrefix("@").trim()
        if (q.length < 3) return emptyList<SocialUser>() to t("Type a friend code or @name")
        var out = emptyList<SocialUser>()
        val err = act {
            out = rest(HttpMethod.Post, "rpc/social_find", buildJsonObject { put("q", q) }).arr.orEmpty().map(::userFrom)
        }
        return out to (err ?: if (out.isEmpty()) t("Nobody found. Check the code or name.") else null)
    }

    suspend fun request(id: String): String? = act {
        val r = rest(HttpMethod.Post, "rpc/social_request", buildJsonObject { put("target", id) }).str
        graph.toast(t(if (r == "accepted" || r == "friends") "You're friends now" else "Friend request sent"))
        refresh()
    }

    suspend fun respond(id: String, accept: Boolean): String? = act {
        rest(HttpMethod.Post, "rpc/social_respond", buildJsonObject { put("other", id); put("accept", accept) })
        refresh()
    }

    suspend fun remove(id: String): String? = act {
        rest(HttpMethod.Post, "rpc/social_remove", buildJsonObject { put("other", id) })
        refresh()
    }

    /** Ends the friendship or request and keeps them from asking or writing again. */
    suspend fun block(user: SocialUser): String? = act {
        rest(HttpMethod.Post, "rpc/social_block", buildJsonObject { put("other", user.id) })
        _state.update { s -> s.copy(blocked = (listOf(user) + s.blocked).distinctBy { it.id }) }
        graph.toast(t("%s is blocked", user.label))
        refresh()
    }

    suspend fun unblock(user: SocialUser): String? = act {
        rest(HttpMethod.Post, "rpc/social_unblock", buildJsonObject { put("other", user.id) })
        _state.update { s -> s.copy(blocked = s.blocked.filter { it.id != user.id }) }
        graph.toast(t("%s is unblocked", user.label))
    }

    suspend fun resetCode(): String? = act {
        val c = rest(HttpMethod.Post, "rpc/social_reset_code", buildJsonObject { }).str
        _state.update { it.copy(code = c ?: it.code) }
    }

    // --- now listening ---

    private suspend fun publishNowPlaying() {
        val me = myId ?: return
        if (_state.value.status != SocialStatus.READY) return
        val p = graph.player.state.value
        val track = p.current?.forFriends()
        val beat = heartbeat.value
        when (val step = NowPlayingRule.next(DnaRule.sharing(graph.settings.value), track?.key, p.isPlaying, beat, lastSent)) {
            NowPlayingRule.Step.Nothing -> return
            NowPlayingRule.Step.Delete -> {
                rest(HttpMethod.Delete, "now_playing?user_id=eq.$me")
                lastSent = NowPlayingRule.OFF
            }
            is NowPlayingRule.Step.Publish -> {
                track ?: return
                // a paused write from here is dropped by the server if another device of mine is playing
                rest(HttpMethod.Post, "now_playing?on_conflict=user_id", buildJsonObject {
                    put("user_id", me)
                    put("track", json.encodeToJsonElement(Track.serializer(), track))
                    put("playing", step.playing)
                    put("device", device)
                }, prefer = "resolution=merge-duplicates,return=minimal")
                lastSent = NowPlayingRule.Sent(track.key, step.playing, beat)
            }
        }
        lastWrite = nowMillis()
    }

    /** Before the session goes: friends shouldn't keep seeing a song from a signed-out device. */
    suspend fun signingOut() {
        val me = myId ?: return
        withTimeoutOrNull(4000) { runCatching { rest(HttpMethod.Delete, "now_playing?user_id=eq.$me") } }
        lastSent = null
    }

    // --- Music DNA ---

    fun myDna(): MusicDna {
        val d = graph.library.state.value
        return Dna.compute(d.plays.take(8000), d.liked, graph.blend.picks(), d.history.map { it.track }, app.nocturne.ui.screens.tzOffsetMin())
    }

    /** Publishes the card while sharing is on, removes it when it goes off. */
    private suspend fun syncDna(sharing: Boolean) {
        val me = myId ?: return
        if (_state.value.status != SocialStatus.READY) return
        // "off" is kept per account, so another account on this device still cleans up its own card
        val mark = FileStore.read(DNA_MARK)?.trim()?.let { if (it == "off:$me") DnaRule.OFF else it.takeUnless { m -> m.startsWith("off") } }
        var body: JsonElement? = null
        val hash = if (!sharing) null else myDna().takeIf { it.artists.isNotEmpty() }?.let {
            json.encodeToJsonElement(MusicDna.serializer(), it).also { b -> body = b }.let { b -> sha1Hex("$me$b") }
        }
        when (DnaRule.action(sharing, mark, hash)) {
            DnaRule.Action.NOTHING -> {}
            DnaRule.Action.DELETE -> {
                rest(HttpMethod.Delete, "music_dna?user_id=eq.$me")
                runCatching { FileStore.write(DNA_MARK, "off:$me") }
            }
            DnaRule.Action.PUBLISH -> {
                rest(HttpMethod.Post, "music_dna?on_conflict=user_id", buildJsonObject { put("user_id", me); put("data", body!!) },
                    prefer = "resolution=merge-duplicates,return=minimal")
                runCatching { FileStore.write(DNA_MARK, hash!!) }
            }
        }
    }

    // --- chat ---

    suspend fun messages(friend: String, after: Long = 0): List<ChatMessage>? {
        val me = myId ?: return null
        return call {
            rest(HttpMethod.Get, "messages?select=id,sender,recipient,kind,body,track,created_ms,read_ms" +
                "&or=(and(sender.eq.$me,recipient.eq.$friend),and(sender.eq.$friend,recipient.eq.$me))" +
                (if (after > 0) "&id=gt.$after" else "") + "&order=id.desc&limit=100").arr.orEmpty().map(::messageFrom).reversed()
        }
    }

    suspend fun send(friend: String, text: String = "", track: Track? = null, kind: String = if (track != null) "track" else "text"): ChatMessage? {
        if (text.isBlank() && track == null) return null
        var out: ChatMessage? = null
        val err = act {
            out = rest(HttpMethod.Post, "messages", buildJsonObject {
                put("recipient", friend); put("kind", kind); put("body", text.trim().take(2000))
                track?.let { put("track", json.encodeToJsonElement(Track.serializer(), it.forFriends())) }
            }, prefer = "return=representation").arr?.firstOrNull()?.let(::messageFrom)
        }
        if (err != null) graph.toast(err)
        out?.let { m -> _state.update { it.copy(last = it.last + (friend to m)) } }
        return out
    }

    /** Everything written in a chat goes through here, so it keeps its order and survives leaving the chat or losing the network. */
    val outbox = Outbox(scope, ::saveOutbox) { o ->
        // a bare song link goes as the song
        val song = o.track ?: ChatLinks.only(o.text)?.let { withTimeoutOrNull(4000) { ChatLinks.resolve(it) } }
        if (song != null) send(o.to, track = song) else send(o.to, o.text)
    }

    private fun outboxFile(user: String) = "social_outbox_$user.json"

    private fun saveOutbox(items: List<Outgoing>) {
        val file = outboxFile(myId ?: return)
        runCatching { if (items.isEmpty()) FileStore.delete(file) else FileStore.write(file, json.encodeToString(ListSerializer(Outgoing.serializer()), items)) }
    }

    private fun loadOutbox(me: String?) {
        outbox.restore(me?.let { FileStore.read(outboxFile(it)) }?.let { runCatching { json.decodeFromString(ListSerializer(Outgoing.serializer()), it) }.getOrNull() }.orEmpty())
    }

    fun sendAsync(friend: String, track: Track) {
        scope.launch {
            if (send(friend, track = track) != null) graph.toast(t("Sent to %s", _state.value.user(friend)?.label ?: ""))
        }
    }

    /** [freshIncoming]: new messages from them just showed up in the open chat, so mark even if the counts haven't caught up. */
    suspend fun markRead(friend: String, freshIncoming: Boolean = false) {
        clearSocialNotice(friend)
        if (!Unread.shouldMark(_state.value.serverUnread, friend, freshIncoming)) return
        _state.update { it.copy(serverUnread = it.serverUnread - friend, unread = it.unread - friend) }
        call { rest(HttpMethod.Post, "rpc/social_mark_read", buildJsonObject { put("other", friend) }) }
    }

    /** Starts a Blend and sends its code to [friend] in the chat. */
    suspend fun sendBlend(friend: String): Boolean {
        val code = graph.blend.create() ?: return false
        return send(friend, code, kind = "blend") != null
    }

    private companion object { const val DNA_MARK = "social_dna_mark.txt"; const val SEEN = "social_seen.json" }
}
