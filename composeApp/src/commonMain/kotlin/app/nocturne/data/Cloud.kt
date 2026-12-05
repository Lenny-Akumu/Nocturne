package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.FileStore
import app.nocturne.authorizeInBrowser
import app.nocturne.cloudRedirectUri
import app.nocturne.deviceName
import app.nocturne.i18n.t
import app.nocturne.nowMillis
import app.nocturne.secureRandomBytes
import app.nocturne.sha256
import app.nocturne.sha1Hex
import app.nocturne.source.path
import app.nocturne.source.str
import app.nocturne.source.num
import app.nocturne.source.arr
import app.nocturne.sync.ChaChaPoly
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

@Serializable
data class CloudSession(
    val access: String,
    val refresh: String,
    val expiresAt: Long,
    val userId: String,
    val email: String? = null,
    val name: String? = null,
    val avatar: String? = null,
)

data class CloudProfile(val username: String, val displayName: String?, val avatar: String?)

data class CloudState(
    val session: CloudSession? = null,
    val profile: CloudProfile? = null,
    val syncing: Boolean = false,
    val lastSync: Long = 0,
    val error: String? = null,
    /** Logins are in the cloud, but this device doesn't have the passphrase yet. */
    val vaultLocked: Boolean = false,
    val vaultOn: Boolean = false,
)

@Serializable
private data class SyncMarks(val seen: Map<String, Long> = emptyMap(), val pushed: Map<String, String> = emptyMap(), val last: Long = 0)

@Serializable
private data class LibraryPart(
    val liked: List<app.nocturne.model.Track> = emptyList(),
    val saved: List<app.nocturne.model.CollectionRef> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val folders: Map<String, List<String>> = emptyMap(),
    val notInterested: List<app.nocturne.model.Track> = emptyList(),
    val dislikedArtists: Map<String, Int> = emptyMap(),
)

@Serializable
private data class HistoryPart(
    val history: List<HistoryEntry> = emptyList(),
    val plays: List<PlayEvent> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val recapArchive: Map<String, MonthSnap> = emptyMap(),
)

@Serializable
private data class VaultData(
    val accounts: Accounts,
    val spotifyClientId: String = "",
    val spotifyClientSecret: String = "",
    val lastfmKey: String = "",
    val lastfmSecret: String = "",
    val lastfmUser: String = "",
    val auddToken: String = "",
)

class Cloud(private val graph: AppGraph, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val full = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(CloudState(session = loadSession(), vaultOn = vaultKey() != null))
    val state: StateFlow<CloudState> = _state.asStateFlow()
    val signedIn get() = _state.value.session != null

    private val authLock = Mutex()
    private val syncLock = Mutex()
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    private var marks = FileStore.read(MARKS)?.let { runCatching { json.decodeFromString<SyncMarks>(it) }.getOrNull() } ?: SyncMarks()

    fun start() {
        scope.launch { graph.library.state.drop(1).collect { nudge.trySend(Unit) } }
        scope.launch { graph.settings.state.drop(1).collect { nudge.trySend(Unit) } }
        scope.launch { graph.accounts.state.drop(1).collect { nudge.trySend(Unit) } }
        scope.launch {
            delay(5000)
            if (signedIn) runCatching { loadProfile() }
            while (true) {
                if (signedIn) syncNow(quiet = true)
                withTimeoutOrNull(120_000) { nudge.receive(); delay(15_000) }
            }
        }
    }

    // --- auth ---

    suspend fun signInGoogle() {
        val verifier = b64(secureRandomBytes(48))
        val challenge = b64(sha256(verifier.encodeToByteArray()))
        FileStore.write(PKCE, verifier)
        val url = "$URL/auth/v1/authorize?provider=google&redirect_to=${cloudRedirectUri.encodeURLParameter()}" +
            "&code_challenge=$challenge&code_challenge_method=s256"
        val back = try {
            authorizeInBrowser(url, 43822, "/auth")
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException(t("Sign-in timed out. Try again."))
        }
        completeGoogle(back)
    }

    suspend fun completeGoogle(redirect: String) {
        val verifier = FileStore.read(PKCE)?.trim() ?: throw IllegalStateException(t("Sign-in expired, try again"))
        val q = parseQueryString(redirect.substringAfter('?', "").substringBefore('#'))
        val frag = parseQueryString(redirect.substringAfter('#', ""))
        (q["error_description"] ?: frag["error_description"])?.let { FileStore.delete(PKCE); throw IllegalStateException(it) }
        val code = q["code"] ?: throw IllegalStateException(t("Sign-in was cancelled"))
        FileStore.delete(PKCE)
        val body = auth("token?grant_type=pkce", buildJsonObject { put("auth_code", code); put("code_verifier", verifier) })
        signedIn(body)
    }

    suspend fun sendCode(email: String) {
        auth("otp", buildJsonObject { put("email", email.trim()); put("create_user", true) })
    }

    suspend fun verifyCode(email: String, code: String) {
        val body = auth("verify", buildJsonObject { put("type", "email"); put("email", email.trim()); put("token", code.filter { it.isDigit() }) })
        signedIn(body)
    }

    private suspend fun signedIn(body: JsonElement) {
        saveSession(sessionFrom(body, null))
        marks = SyncMarks()
        saveMarks()
        runCatching { loadProfile() }
        syncNow()
    }

    private fun sessionFrom(body: JsonElement, old: CloudSession?): CloudSession {
        val access = body.path("access_token").str ?: throw IllegalStateException(t("Sign-in failed"))
        val user = body.path("user")
        val meta = user.path("user_metadata")
        return CloudSession(
            access = access,
            refresh = body.path("refresh_token").str ?: old?.refresh.orEmpty(),
            expiresAt = nowMillis() + ((body.path("expires_in").num ?: 3600) - 60) * 1000,
            userId = user.path("id").str ?: old?.userId ?: throw IllegalStateException(t("Sign-in failed")),
            email = user.path("email").str ?: old?.email,
            name = meta.path("full_name").str ?: meta.path("name").str ?: old?.name,
            avatar = meta.path("avatar_url").str ?: meta.path("picture").str ?: old?.avatar,
        )
    }

    suspend fun signOut() {
        val s = _state.value.session ?: return
        runCatching { raw(HttpMethod.Post, "$URL/auth/v1/logout", s.access, null) }
        clearLocal()
    }

    suspend fun deleteAccount() {
        rest(HttpMethod.Post, "rpc/delete_me", buildJsonObject { })
        clearLocal()
    }

    private fun clearLocal() {
        SecureStore.write(SESSION, "")
        FileStore.delete(SESSION)
        SecureStore.write(VAULT_KEY, "")
        FileStore.delete(MARKS)
        marks = SyncMarks()
        _state.value = CloudState()
    }

    private suspend fun token(): String = authLock.withLock {
        val s = _state.value.session ?: throw IllegalStateException(t("Not signed in"))
        if (nowMillis() < s.expiresAt) return s.access
        val body = auth("token?grant_type=refresh_token", buildJsonObject { put("refresh_token", s.refresh) }, signOutOnFail = true)
        val fresh = sessionFrom(body, s)
        saveSession(fresh)
        fresh.access
    }

    private suspend fun auth(path: String, body: JsonObject, signOutOnFail: Boolean = false): JsonElement {
        val (code, text) = raw(HttpMethod.Post, "$URL/auth/v1/$path", null, body.toString())
        val parsed = runCatching { json.parseToJsonElement(text) }.getOrNull()
        if (code in 200..299) return parsed ?: JsonObject(emptyMap())
        if (signOutOnFail && code in 400..499) clearLocal()
        throw IllegalStateException(authError(code, parsed))
    }

    private fun authError(code: Int, body: JsonElement?): String {
        val err = body.path("error_code").str ?: body.path("error").str
        val msg = body.path("msg").str ?: body.path("error_description").str ?: body.path("message").str
        return when {
            code == 429 || err == "over_email_send_rate_limit" -> t("Too many tries. Wait a minute and try again.")
            err == "otp_expired" || (msg?.contains("expired", true) == true) -> t("The code is wrong or expired")
            err == "validation_failed" || err == "email_address_invalid" -> t("Check the email address")
            else -> msg ?: t("Sign-in failed")
        }
    }

    private suspend fun raw(method: HttpMethod, url: String, bearer: String?, body: String?, prefer: String? = null): Pair<Int, String> =
        withContext(Dispatchers.Default) {
            val r = graph.http.request(url) {
                this.method = method
                header("apikey", KEY)
                header("Authorization", "Bearer ${bearer ?: KEY}")
                prefer?.let { header("Prefer", it) }
                if (body != null) { contentType(ContentType.Application.Json); setBody(body) }
            }
            r.status.value to r.bodyAsText()
        }

    private suspend fun rest(method: HttpMethod, path: String, body: JsonElement? = null, prefer: String? = null): JsonElement? {
        var (code, text) = raw(method, "$URL/rest/v1/$path", token(), body?.toString(), prefer)
        if (code == 401) {
            authLock.withLock { _state.value.session?.let { saveSession(it.copy(expiresAt = 0)) } }
            val again = raw(method, "$URL/rest/v1/$path", token(), body?.toString(), prefer)
            code = again.first; text = again.second
        }
        val parsed = runCatching { json.parseToJsonElement(text) }.getOrNull()
        if (code !in 200..299) throw CloudError(code, parsed.path("code").str, parsed.path("message").str ?: "Error $code")
        return parsed
    }

    class CloudError(val status: Int, val code: String?, message: String) : Exception(message)

    // --- profile ---

    suspend fun loadProfile() {
        val s = _state.value.session ?: return
        val row = rest(HttpMethod.Get, "profiles?id=eq.${s.userId}&select=username,display_name,avatar_url").arr?.firstOrNull() ?: return
        var p = CloudProfile(row.path("username").str.orEmpty(), row.path("display_name").str, row.path("avatar_url").str)
        if (p.displayName == null && (s.name != null || s.avatar != null)) {
            runCatching {
                rest(HttpMethod.Patch, "profiles?id=eq.${s.userId}", buildJsonObject {
                    s.name?.take(40)?.let { put("display_name", it) }
                    s.avatar?.take(500)?.let { put("avatar_url", it) }
                })
                p = p.copy(displayName = s.name?.take(40), avatar = p.avatar ?: s.avatar)
            }
        }
        _state.update { it.copy(profile = p) }
    }

    /** null when saved, else why not. */
    suspend fun updateProfile(username: String, displayName: String): String? {
        val s = _state.value.session ?: return t("Not signed in")
        val u = username.trim()
        if (!Regex("^[a-zA-Z0-9_.]{3,24}$").matches(u)) return t("3–24 letters, digits, _ or .")
        return try {
            rest(HttpMethod.Patch, "profiles?id=eq.${s.userId}", buildJsonObject { put("username", u); put("display_name", displayName.trim().take(40).ifBlank { null }) })
            _state.update { it.copy(profile = it.profile?.copy(username = u, displayName = displayName.trim().ifBlank { null })) }
            null
        } catch (e: CloudError) {
            if (e.code == "23505") t("This name is taken") else e.message
        }
    }

    // --- sync ---

    fun syncNowAsync() { scope.launch { syncNow() } }

    suspend fun syncNow(quiet: Boolean = false) {
        if (!signedIn || syncLock.isLocked) return
        syncLock.withLock {
            _state.update { it.copy(syncing = true, error = null) }
            try {
                val meta = rest(HttpMethod.Get, "cloud?select=kind,rev").arr.orEmpty()
                    .associate { it.path("kind").str.orEmpty() to (it.path("rev").num ?: 0) }
                for (kind in listOf(LIBRARY, SETTINGS, HISTORY, VAULT)) syncKind(kind, meta[kind] ?: 0)
                marks = marks.copy(last = nowMillis())
                saveMarks()
                _state.update { it.copy(lastSync = marks.last, vaultLocked = VAULT in meta && vaultKey() == null) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLog.w("cloud", "sync failed: ${e.message}")
                if (!quiet) _state.update { it.copy(error = e.message ?: t("Couldn't sync")) }
            } finally {
                _state.update { it.copy(syncing = false, lastSync = marks.last) }
            }
        }
    }

    private suspend fun syncKind(kind: String, remoteRev: Long) {
        if (kind == VAULT && vaultKey() == null) return
        val seen = marks.seen[kind] ?: 0
        if (remoteRev > seen) {
            val row = rest(HttpMethod.Get, "cloud?kind=eq.$kind&select=data,rev").arr?.firstOrNull()
            val data = row.path("data").str
            if (data != null) {
                val firstTime = seen == 0L
                val dirty = payload(kind)?.let { hash(it) != marks.pushed[kind] } ?: false
                if (!apply(kind, data, merge = firstTime || dirty)) return
                marks = marks.copy(seen = marks.seen + (kind to remoteRev))
                if (!firstTime && !dirty) payload(kind)?.let { marks = marks.copy(pushed = marks.pushed + (kind to hash(it))) }
            }
        }
        val now = payload(kind) ?: return
        val h = hash(now)
        if (h == marks.pushed[kind] && (marks.seen[kind] ?: 0) > 0) return
        if (now.length >= 2_900_000) throw IllegalStateException(t("Too much to sync: %s", kind))
        val rev = maxOf(nowMillis(), (marks.seen[kind] ?: 0) + 1)
        val s = _state.value.session ?: return
        rest(HttpMethod.Post, "cloud?on_conflict=user_id,kind", buildJsonArray {
            add(buildJsonObject {
                put("user_id", s.userId); put("kind", kind); put("data", now); put("rev", rev)
                put("device", deviceLabel()); put("updated_at", "now")
            })
        }, prefer = "resolution=merge-duplicates,return=minimal")
        marks = marks.copy(seen = marks.seen + (kind to rev), pushed = marks.pushed + (kind to h))
    }

    private fun deviceLabel() = graph.settings.value.deviceName.ifBlank { deviceName() }.take(80)

    private fun payload(kind: String): String? {
        val d = graph.library.state.value
        return when (kind) {
            LIBRARY -> json.encodeToString(LibraryPart.serializer(), LibraryPart(d.liked, d.saved, d.playlists, d.folders, d.notInterested, d.dislikedArtists))
            HISTORY -> json.encodeToString(HistoryPart.serializer(), HistoryPart(d.history.take(1500), d.plays.take(8000), d.playCounts, d.recapArchive))
            SETTINGS -> {
                val o = full.encodeToJsonElement(Settings.serializer(), graph.settings.value).jsonObject
                JsonObject(o.filterKeys { it !in LOCAL_SETTINGS && !it.startsWith("christian") && !it.startsWith("window") && !it.startsWith("floating") }).toString()
            }
            VAULT -> {
                val key = vaultKey() ?: return null
                val s = graph.settings.value
                val a = graph.accounts.value.copy(spotifyAccessToken = "", spotifyExpiresAt = 0)
                val plain = full.encodeToString(VaultData.serializer(), VaultData(a, s.spotifyClientId, s.spotifyClientSecret, s.lastfmKey, s.lastfmSecret, s.lastfmUser, s.auddToken))
                vaultPlainHash = hash(plain)
                if (vaultPlainHash == lastVaultPlain && lastVaultSealed != null) return lastVaultSealed
                val nonce = secureRandomBytes(ChaChaPoly.NONCE)
                ("1." + Base64.encode(nonce + ChaChaPoly.seal(key, nonce, plain.encodeToByteArray()))).also {
                    lastVaultPlain = vaultPlainHash; lastVaultSealed = it
                }
            }
            else -> null
        }
    }

    private var vaultPlainHash: String? = null
    private var lastVaultPlain: String? = null
    private var lastVaultSealed: String? = null

    private suspend fun apply(kind: String, data: String, merge: Boolean): Boolean = runCatching {
        when (kind) {
            LIBRARY -> {
                val r = json.decodeFromString<LibraryPart>(data)
                if (merge) {
                    graph.library.merge(LibraryData(liked = r.liked, saved = r.saved, playlists = r.playlists, notInterested = r.notInterested))
                    graph.library.applySync { d -> d.copy(folders = r.folders + d.folders, dislikedArtists = r.dislikedArtists + d.dislikedArtists) }
                } else graph.library.applySync { d ->
                    d.copy(liked = r.liked, saved = r.saved, playlists = r.playlists, folders = r.folders, notInterested = r.notInterested, dislikedArtists = r.dislikedArtists)
                }
            }
            HISTORY -> {
                val r = json.decodeFromString<HistoryPart>(data)
                if (merge) graph.library.merge(LibraryData(history = r.history, plays = r.plays, recapArchive = r.recapArchive))
                else graph.library.applySync { d -> d.copy(history = r.history, plays = r.plays, playCounts = r.playCounts, recapArchive = r.recapArchive + d.recapArchive) }
            }
            SETTINGS -> {
                val remote = json.parseToJsonElement(data).jsonObject
                val local = full.encodeToJsonElement(Settings.serializer(), graph.settings.value).jsonObject
                val keep = local.filterKeys { it in LOCAL_SETTINGS || it.startsWith("christian") || it.startsWith("window") || it.startsWith("floating") }
                val next = full.decodeFromJsonElement(Settings.serializer(), JsonObject(local + remote.filterKeys { it !in keep } ))
                graph.settings.update { next }
                app.nocturne.i18n.I18n.apply(next.uiLanguage)
            }
            VAULT -> {
                val key = vaultKey() ?: return false
                val v = openVault(key, data) ?: return false
                app.nocturne.data.Sync.apply(graph, SyncBundle(accounts = v.accounts, spotifyClientId = v.spotifyClientId))
                graph.settings.update { s ->
                    s.copy(
                        spotifyClientSecret = s.spotifyClientSecret.ifBlank { v.spotifyClientSecret },
                        lastfmKey = s.lastfmKey.ifBlank { v.lastfmKey },
                        lastfmSecret = s.lastfmSecret.ifBlank { v.lastfmSecret },
                        lastfmUser = s.lastfmUser.ifBlank { v.lastfmUser },
                        auddToken = s.auddToken.ifBlank { v.auddToken },
                    )
                }
            }
        }
        true
    }.getOrElse { false }

    // --- vault ---

    private fun openVault(key: ByteArray, data: String): VaultData? = runCatching {
        val raw = Base64.decode(data.substringAfter("1."))
        val plain = ChaChaPoly.open(key, raw.copyOfRange(0, ChaChaPoly.NONCE), raw.copyOfRange(ChaChaPoly.NONCE, raw.size)) ?: return null
        full.decodeFromString<VaultData>(plain.decodeToString())
    }.getOrNull()

    private fun vaultKey(): ByteArray? = SecureStore.read(VAULT_KEY)?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Base64.decode(it) }.getOrNull() }?.takeIf { it.size == 32 }

    /** Turns on the encrypted logins, or unlocks them on a new device. null when done, else why not. */
    suspend fun setPassphrase(pass: String): String? {
        val s = _state.value.session ?: return t("Not signed in")
        if (pass.length < 8) return t("At least 8 characters")
        val key = withContext(Dispatchers.Default) { pbkdf2(pass.encodeToByteArray(), sha256("nocturne-vault:${s.userId}".encodeToByteArray()), 120_000) }
        val row = runCatching { rest(HttpMethod.Get, "cloud?kind=eq.$VAULT&select=data,rev").arr?.firstOrNull() }.getOrNull()
        row.path("data").str?.let { if (openVault(key, it) == null) return t("Wrong passphrase") }
        SecureStore.write(VAULT_KEY, Base64.encode(key))
        marks = marks.copy(seen = marks.seen - VAULT, pushed = marks.pushed - VAULT)
        _state.update { it.copy(vaultOn = true, vaultLocked = false) }
        syncNow()
        return null
    }

    suspend fun vaultOff(removeFromCloud: Boolean) {
        SecureStore.write(VAULT_KEY, "")
        if (removeFromCloud) runCatching { rest(HttpMethod.Delete, "cloud?kind=eq.$VAULT") }
        marks = marks.copy(seen = marks.seen - VAULT, pushed = marks.pushed - VAULT)
        saveMarks()
        _state.update { it.copy(vaultOn = false, vaultLocked = !removeFromCloud && it.vaultLocked) }
    }

    // --- storage ---

    private fun loadSession(): CloudSession? {
        val text = SecureStore.read(SESSION)?.takeIf { it.isNotBlank() } ?: FileStore.read(SESSION) ?: return null
        return runCatching { json.decodeFromString<CloudSession>(text) }.getOrNull()
    }

    private fun saveSession(s: CloudSession) {
        val text = json.encodeToString(CloudSession.serializer(), s)
        if (SecureStore.write(SESSION, text)) FileStore.delete(SESSION) else FileStore.write(SESSION, text)
        _state.update { it.copy(session = s) }
    }

    private fun saveMarks() = runCatching { FileStore.write(MARKS, json.encodeToString(SyncMarks.serializer(), marks)) }

    private fun hash(s: String) = sha1Hex(s)

    companion object {
        const val URL = "https://posfxghntyrwlptsrntk.supabase.co"
        const val KEY = "sb_publishable_o-JtXxBaCK2Gar1Qd9BGhA_pPquyOxk"
        private const val SESSION = "cloud_session.json"
        private const val MARKS = "cloud_marks.json"
        private const val PKCE = "cloud_pkce.txt"
        private const val VAULT_KEY = "cloud_vault_key"
        const val LIBRARY = "library"
        const val SETTINGS = "settings"
        const val HISTORY = "history"
        const val VAULT = "vault"

        private val LOCAL_SETTINGS = setOf(
            "localeConfigured", "uiScale", "refreshRate", "customTitleBar", "downloadFolder", "localFolders", "volume",
            "bluetoothDelayMs", "cacheSizeMb", "spotifyClientId", "spotifyClientSecret", "globalHotkeys", "closeToTray",
            "trayHintShown", "lastSeenVersion", "skippedVersion", "deviceName", "connectedDevice", "stayConnected", "remoteControl",
            "auddToken", "lastfmKey", "lastfmSecret", "lastfmUser", "onboarded", "episodePositions", "alarmOn", "alarmMinute",
            "lyricsWidgetCorner", "lyricsWidgetOnTop", "discordAppId", "halloweenIcon", "winterIcon",
        )

        private fun b64(bytes: ByteArray) = Base64.UrlSafe.encode(bytes).trimEnd('=')

        private fun hmac(key: ByteArray, msg: ByteArray): ByteArray {
            val k = if (key.size > 64) sha256(key) else key
            val pad = k.copyOf(64)
            val inner = ByteArray(64) { (pad[it].toInt() xor 0x36).toByte() }
            val outer = ByteArray(64) { (pad[it].toInt() xor 0x5c).toByte() }
            return sha256(outer + sha256(inner + msg))
        }

        fun pbkdf2(pass: ByteArray, salt: ByteArray, rounds: Int): ByteArray {
            var u = hmac(pass, salt + byteArrayOf(0, 0, 0, 1))
            val out = u.copyOf()
            repeat(rounds - 1) {
                u = hmac(pass, u)
                for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
            }
            return out
        }
    }
}
