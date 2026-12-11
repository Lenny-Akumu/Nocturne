package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.FileStore
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.nowMillis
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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

data class SocialState(
    val status: SocialStatus = SocialStatus.SIGNED_OUT,
    val me: SocialUser? = null,
    val code: String? = null,
    val friends: List<Friend> = emptyList(),
    val requests: List<FriendRequest> = emptyList(),
    /** Unread messages by friend id. */
    val unread: Map<String, Int> = emptyMap(),
    /** Newest message with each friend. */
    val last: Map<String, ChatMessage> = emptyMap(),
    val error: String? = null,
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
    private var lastSent: String? = null
    private val heartbeat = MutableStateFlow(0)

    /** Chat on screen right now, so its messages don't pop a toast. */
    var openChat: String? = null

    val ready get() = _state.value.status == SocialStatus.READY

    fun start() {
        scope.launch {
            graph.cloud.state.map { it.session?.userId }.distinctUntilChanged().collect { uid ->
                profileSent = null; lastSent = null
                _state.value = SocialState(status = if (uid == null) SocialStatus.SIGNED_OUT else SocialStatus.LOADING)
                if (uid != null) poke.trySend(Unit)
            }
        }
        scope.launch {
            delay(6000)
            while (true) {
                if (myId != null) runCatching { refresh() }
                val wait = if (_state.value.status == SocialStatus.NOT_SET_UP) 10 * 60_000L else 45_000L
                withTimeoutOrNull(wait) { poke.receive() }
            }
        }
        scope.launch { while (true) { delay(4 * 60_000L); if (graph.player.state.value.isPlaying) heartbeat.update { it + 1 } } }
        scope.launch {
            combine(
                graph.player.state.map { it.current?.key to it.isPlaying }.distinctUntilChanged(),
                graph.settings.state.map { it.shareListening && !it.pauseHistory }.distinctUntilChanged(),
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
            while (true) {
                runCatching { publishDna() }
                delay(6 * 3600_000L)
            }
        }
    }

    fun refreshAsync() { poke.trySend(Unit) }

    /** Screenshot tests only: show a made-up state. */
    internal fun showForQa(s: SocialState) { _state.value = s }

    // --- calls ---

    private fun missing(e: Cloud.CloudError) =
        e.status == 404 || e.code in setOf("PGRST205", "PGRST202", "PGRST204", "42P01", "42883", "42703")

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
        AppLog.w("social", e.message ?: "error")
        if (_state.value.status == SocialStatus.LOADING) _state.update { it.copy(status = SocialStatus.OFFLINE) }
        null
    }

    private suspend fun rest(method: HttpMethod, path: String, body: JsonElement? = null, prefer: String? = null) =
        graph.cloud.rest(method, path, body, prefer)

    /** Same as [call] but tells the screen why it failed. */
    private suspend fun act(block: suspend () -> Unit): String? = try {
        block(); null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Cloud.CloudError) {
        if (missing(e)) { _state.update { it.copy(status = SocialStatus.NOT_SET_UP) }; t("Friends aren't available yet") }
        else e.message?.takeIf { it.length < 120 } ?: t("Something went wrong")
    } catch (e: Exception) {
        e.message ?: t("No connection")
    }

    // --- profile & friends ---

    private fun myHandle(): String {
        val cloudName = graph.cloud.state.value.profile?.username.orEmpty()
        val nick = graph.settings.value.nickname.trim().lowercase().replace(' ', '_').filter { it.isLetterOrDigit() || it == '_' || it == '.' }
        return cloudName.ifBlank { nick }.take(24)
    }

    private fun myName(): String =
        graph.settings.value.nickname.trim().ifBlank { graph.cloud.state.value.profile?.displayName.orEmpty() }.take(40)

    private suspend fun ensureProfile() {
        val uid = myId ?: return
        val avatar = graph.cloud.state.value.profile?.avatar?.takeIf { it.startsWith("https://") }?.take(500)
        val sig = "$uid|${myHandle()}|${myName()}|$avatar"
        if (sig == profileSent && _state.value.code != null) return
        // never the email: only the handle, the shown name and the photo link
        val row = rest(HttpMethod.Post, "social_profiles?on_conflict=user_id", buildJsonObject {
            put("user_id", uid); put("handle", myHandle()); put("display_name", myName().ifBlank { null })
            put("avatar_url", avatar)
        }, prefer = "resolution=merge-duplicates,return=representation").arr?.firstOrNull()
        profileSent = sig
        _state.update { it.copy(code = row.path("friend_code").str ?: it.code, me = SocialUser(uid, myHandle(), myName(), avatar)) }
    }

    private fun userFrom(e: JsonElement?) = SocialUser(
        id = e.path("user_id").str.orEmpty(),
        handle = e.path("handle").str.orEmpty(),
        name = e.path("display_name").str.orEmpty(),
        avatar = e.path("avatar_url").str,
    )

    private fun trackFrom(e: JsonElement?): Track? =
        if (e == null || e is JsonNull) null else runCatching { json.decodeFromJsonElement(Track.serializer(), e) }.getOrNull()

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
                    r.path("user_id").str.orEmpty() to d
                }.toMap()
            val friends = accepted.map { id -> Friend(users[id] ?: SocialUser(id), now[id], dna[id]) }
                .sortedWith(compareByDescending<Friend> { it.now?.live() == true }.thenByDescending { it.now?.at ?: 0 })
            val unread = rest(HttpMethod.Get, "messages?select=sender&recipient=eq.$me&read_ms=is.null&limit=500").arr.orEmpty()
                .groupingBy { it.path("sender").str.orEmpty() }.eachCount().filterKeys { it != openChat }
            val last = rest(HttpMethod.Get, "messages?select=id,sender,recipient,kind,body,track,created_ms,read_ms&or=(sender.eq.$me,recipient.eq.$me)&order=id.desc&limit=200").arr.orEmpty()
                .map(::messageFrom).groupBy { if (it.from == me) it.to else it.from }.mapValues { it.value.first() }
            val before = _state.value
            _state.update { it.copy(status = SocialStatus.READY, friends = friends, requests = pending, unread = unread, last = last, error = null) }
            // a gentle nudge for new things that came while we weren't looking
            if (before.status == SocialStatus.READY) {
                val newMsg = unread.entries.firstOrNull { (id, n) -> n > (before.unread[id] ?: 0) }
                if (newMsg != null) graph.toast(t("New message from %s", (users[newMsg.key] ?: SocialUser(newMsg.key)).label))
                else if (pending.count { it.incoming } > before.pendingIn) graph.toast(t("New friend request"))
            }
        }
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

    suspend fun resetCode(): String? = act {
        val c = rest(HttpMethod.Post, "rpc/social_reset_code", buildJsonObject { }).str
        _state.update { it.copy(code = c ?: it.code) }
    }

    // --- now listening ---

    private suspend fun publishNowPlaying() {
        val me = myId ?: return
        if (_state.value.status != SocialStatus.READY) return
        val s = graph.settings.value
        if (!s.shareListening || s.pauseHistory) {
            if (lastSent != "off") {
                rest(HttpMethod.Delete, "now_playing?user_id=eq.$me")
                lastSent = "off"; lastWrite = nowMillis()
            }
            return
        }
        val p = graph.player.state.value
        val track = p.current?.forFriends() ?: return
        val sig = "${track.key}|${p.isPlaying}|${heartbeat.value}"
        if (sig == lastSent) return
        rest(HttpMethod.Post, "now_playing?on_conflict=user_id", buildJsonObject {
            put("user_id", me)
            put("track", json.encodeToJsonElement(Track.serializer(), track))
            put("playing", p.isPlaying)
        }, prefer = "resolution=merge-duplicates,return=minimal")
        lastSent = sig; lastWrite = nowMillis()
    }

    // --- Music DNA ---

    fun myDna(): MusicDna {
        val d = graph.library.state.value
        return Dna.compute(d.plays.take(8000), d.liked, graph.blend.picks(), d.history.map { it.track }, app.nocturne.ui.screens.tzOffsetMin())
    }

    private suspend fun publishDna() {
        val me = myId ?: return
        if (_state.value.status != SocialStatus.READY) return
        val dna = myDna()
        if (dna.artists.isEmpty()) return
        val body = json.encodeToJsonElement(MusicDna.serializer(), dna)
        val h = sha1Hex("$me$body")
        if (FileStore.read(DNA_MARK) == h) return
        rest(HttpMethod.Post, "music_dna?on_conflict=user_id", buildJsonObject { put("user_id", me); put("data", body) },
            prefer = "resolution=merge-duplicates,return=minimal")
        runCatching { FileStore.write(DNA_MARK, h) }
    }

    fun publishDnaAsync() { scope.launch { runCatching { FileStore.delete(DNA_MARK); publishDna() } } }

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

    fun sendAsync(friend: String, track: Track) {
        scope.launch {
            if (send(friend, track = track) != null) graph.toast(t("Sent to %s", _state.value.user(friend)?.label ?: ""))
        }
    }

    suspend fun markRead(friend: String) {
        if ((_state.value.unread[friend] ?: 0) == 0) return
        _state.update { it.copy(unread = it.unread - friend) }
        call { rest(HttpMethod.Post, "rpc/social_mark_read", buildJsonObject { put("other", friend) }) }
    }

    /** Starts a Blend and sends its code to [friend] in the chat. */
    suspend fun sendBlend(friend: String): Boolean {
        val code = graph.blend.create() ?: return false
        return send(friend, code, kind = "blend") != null
    }

    private companion object { const val DNA_MARK = "social_dna_mark.txt" }
}
