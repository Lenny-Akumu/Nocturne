package app.nocturne.data

import app.nocturne.BuildInfo
import app.nocturne.PlatformKind
import app.nocturne.platformKind
import app.nocturne.nowMillis
import app.nocturne.source.path
import app.nocturne.source.str
import app.nocturne.source.num
import app.nocturne.source.arr
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

data class UpdateInfo(
    val version: String, val notes: String, val url: String, val fileName: String, val size: Long,
    val patchUrl: String? = null, val mandatory: Boolean = false,
    /** The installer's .sig asset; null when the release has none. */
    val sigUrl: String? = null,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Failed(val info: UpdateInfo, val message: String) : UpdateState
}

/** [sha256]: the signed hash the download must match before it's run; null = signatures are off. */
expect suspend fun downloadAndInstall(url: String, fileName: String, size: Long, sha256: String?, onProgress: (Float) -> Unit)

/** Release asset listing every file with its hash, for patch updates; null where only full installs exist. */
expect val patchListName: String?

/** Downloads only the files that changed and restarts into them; false means "do the full install instead". */
expect suspend fun applyPatch(listUrl: String, sha256: String?, onProgress: (Float) -> Unit): Boolean

expect fun notifyUpdateAvailable(version: String, notes: String)

expect fun notifyUpdateProgress(version: String, progress: Float?)

class Updater(private val http: HttpClient, private val settings: SettingsStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Screenshot tests only. */
    internal fun showForQa(s: UpdateState) { _state.value = s }

    suspend fun check(manual: Boolean): UpdateInfo? {
        val response = http.get("https://api.github.com/repos/${BuildInfo.REPO}/releases/latest") {
            header("Accept", "application/vnd.github+json")
            header("User-Agent", "Nocturne/${BuildInfo.VERSION}")
        }
        if (!response.status.isSuccess()) {
            if (manual) error("GitHub: ${response.status}")
            return null
        }
        val release = json.parseToJsonElement(response.bodyAsText())
        val version = release.path("tag_name").str?.removePrefix("v") ?: return null
        if (compare(version, BuildInfo.VERSION) <= 0) return null
        val body = release.path("body").str.orEmpty()
        val mandatory = mustUpdate(body, BuildInfo.VERSION)
        if (!offered(manual, mandatory, rolloutStart(body), publishedAt(release.path("published_at").str), nowMillis(), bucket())) return null
        if (!manual && !mandatory && settings.value.skippedVersion == version) return null
        val assets = release.path("assets").arr.orEmpty()
        val asset = assets.firstOrNull { a ->
            val name = a.path("name").str.orEmpty()
            isUpdateAsset(name)
        } ?: return null
        val sigUrl = assets.firstOrNull { it.path("name").str == asset.path("name").str + ".sig" }?.path("browser_download_url").str
        // CI signs once every build is up: until then, don't nag about an update that can't be installed yet
        if (checksSignatures && sigUrl == null && !manual) return null
        val patchList = patchListName?.let { name ->
            release.path("assets").arr.orEmpty().firstOrNull { it.path("name").str == name }?.path("browser_download_url").str
                // since 1.14.1 the list sits next to the pieces, off the release page
                ?: "https://raw.githubusercontent.com/${BuildInfo.REPO}/update-files-${if ("windows" in name) "windows" else "linux"}/${name.removeSuffix(".json")}-$version.json"
        }
        val info = UpdateInfo(
            version = version,
            notes = visibleNotes(body),
            url = asset.path("browser_download_url").str ?: return null,
            fileName = asset.path("name").str ?: "Nocturne-update",
            size = asset.path("size").num ?: 0,
            patchUrl = patchList,
            mandatory = mandatory,
            sigUrl = sigUrl,
        )
        val wasIdle = _state.value is UpdateState.Idle
        _state.value = UpdateState.Available(info)
        if (wasIdle && !manual) runCatching { notifyUpdateAvailable(info.version, info.notes) }
        return info
    }

    suspend fun install(info: UpdateInfo) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(info, 0f)
        var lastStep = -1
        runCatching {
            // a few MB of changed files when possible, the whole installer otherwise
            val patched = info.patchUrl?.let { list ->
                runCatching {
                    // an unsigned or bad list just means the (checked) installer instead
                    val hash = signedHash(list + ".sig", info.version)
                    applyPatch(list, hash) { p -> _state.value = UpdateState.Downloading(info, p) }
                }.getOrDefault(false)
            } ?: false
            if (patched) return@runCatching
            val hash = signedHash(info.sigUrl, info.version)
            downloadAndInstall(info.url, info.fileName, info.size, hash) { p ->
                _state.value = UpdateState.Downloading(info, p)
                val step = (p * 50).toInt()
                if (step != lastStep) {
                    lastStep = step
                    runCatching { notifyUpdateProgress(info.version, p) }
                }
            }
        }.onSuccess {
            runCatching { notifyUpdateProgress(info.version, null) }
            // a phone only opened its installer: whoever cancels there still needs the button
            _state.value = if (platformKind == PlatformKind.DESKTOP) UpdateState.Idle else UpdateState.Available(info)
        }.onFailure {
            runCatching { notifyUpdateProgress(info.version, null) }
            // cancelled (closed, app quitting): nothing failed
            if (it.isCancellation()) { _state.value = UpdateState.Idle; throw it }
            val message = if (it is UpdateSignatureException) app.nocturne.i18n.t("Update signature check failed") else it.userMessage()
            _state.value = UpdateState.Failed(info, message ?: app.nocturne.i18n.t("Download failed"))
        }
    }

    /** The hash the file at [sigUrl]'s twin must have; null when signatures are off. Throws when they're on and it doesn't check out. */
    private suspend fun signedHash(sigUrl: String?, version: String): String? {
        if (!checksSignatures) return null
        val text = sigUrl?.let { url ->
            runCatching {
                val r = http.get(url) { header("User-Agent", "Nocturne/${BuildInfo.VERSION}") }
                if (r.status.isSuccess()) r.bodyAsText() else null
            }.getOrNull()
        }
        return when (val result = UpdateSigning.check(text, version)) {
            is UpdateSigning.Result.Valid -> result.sha256
            UpdateSigning.Result.Unchecked -> null
            UpdateSigning.Result.Invalid -> throw UpdateSignatureException()
        }
    }

    // per install, never synced: decides who's in a staged rollout
    private fun bucket(): Int {
        settings.value.updateBucket.takeIf { it in 0..99 }?.let { return it }
        val b = Random.nextInt(100)
        settings.update { it.copy(updateBucket = b) }
        return b
    }

    fun later() {
        if (info()?.mandatory == true) return
        _state.value = UpdateState.Idle
    }

    private fun info() = when (val s = _state.value) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.Failed -> s.info
        UpdateState.Idle -> null
    }

    fun skip(info: UpdateInfo) {
        if (info.mandatory) return
        settings.update { it.copy(skippedVersion = info.version) }
        _state.value = UpdateState.Idle
    }

    companion object {
        // set from packaging/min_version by release_notes.py
        private val MIN_VERSION = Regex("<!--\\s*min-version:\\s*([0-9][0-9.\\-]*)\\s*-->")
        // set from packaging/rollout: the share of installs that get it at first
        private val ROLLOUT = Regex("<!--\\s*rollout:\\s*([0-9]+)\\s*-->")
        const val ROLLOUT_RAMP_MS = 48L * 3600 * 1000

        // the sideloader fetches iOS updates itself, so there's nothing for us to check there
        private val checksSignatures: Boolean get() = UpdateSigning.required && platformKind != PlatformKind.IOS

        /** The notes without the markers meant for the app. */
        fun visibleNotes(body: String): String = body.replace(MIN_VERSION, "").replace(ROLLOUT, "").trim()

        /** Starting percentage from the release notes; 100 when there's no marker. */
        fun rolloutStart(body: String): Int =
            ROLLOUT.find(body)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 100) ?: 100

        /** Grows linearly from [start] to 100 over 48 hours after publishing. */
        fun rolloutPercent(start: Int, publishedAtMs: Long?, nowMs: Long): Int {
            if (start >= 100 || publishedAtMs == null) return start.coerceIn(1, 100)
            val elapsed = (nowMs - publishedAtMs).coerceIn(0, ROLLOUT_RAMP_MS)
            return (start + (100 - start) * elapsed / ROLLOUT_RAMP_MS).toInt()
        }

        /** Whether this install sees the update now. A manual check or a mandatory update always does. */
        fun offered(manual: Boolean, mandatory: Boolean, start: Int, publishedAtMs: Long?, nowMs: Long, bucket: Int): Boolean =
            manual || mandatory || bucket < rolloutPercent(start, publishedAtMs, nowMs)

        @OptIn(ExperimentalTime::class)
        fun publishedAt(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() }

        fun mustUpdate(body: String, current: String): Boolean =
            MIN_VERSION.find(body)?.groupValues?.get(1)?.let { compare(current, it) < 0 } ?: false

        fun compare(a: String, b: String): Int {
            val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val d = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
                if (d != 0) return d
            }
            return 0
        }
    }
}

/** The release asset this build installs updates from. */
expect fun isUpdateAsset(name: String): Boolean
