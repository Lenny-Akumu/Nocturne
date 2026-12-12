package app.nocturne.data

import app.nocturne.BuildInfo
import app.nocturne.PlatformKind
import app.nocturne.platformKind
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

data class UpdateInfo(val version: String, val notes: String, val url: String, val fileName: String, val size: Long, val patchUrl: String? = null, val mandatory: Boolean = false)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Failed(val info: UpdateInfo, val message: String) : UpdateState
}

expect suspend fun downloadAndInstall(url: String, fileName: String, onProgress: (Float) -> Unit)

/** Release asset listing every file with its hash, for patch updates; null where only full installs exist. */
expect val patchListName: String?

/** Downloads only the files that changed and restarts into them; false means "do the full install instead". */
expect suspend fun applyPatch(listUrl: String, onProgress: (Float) -> Unit): Boolean

expect fun notifyUpdateAvailable(version: String, notes: String)

expect fun notifyUpdateProgress(version: String, progress: Float?)

class Updater(private val http: HttpClient, private val settings: SettingsStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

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
        if (!manual && !mandatory && settings.value.skippedVersion == version) return null
        val asset = release.path("assets").arr.orEmpty().firstOrNull { a ->
            val name = a.path("name").str.orEmpty()
            isUpdateAsset(name)
        } ?: return null
        val patchList = patchListName?.let { name ->
            release.path("assets").arr.orEmpty().firstOrNull { it.path("name").str == name }?.path("browser_download_url").str
                // since 1.14.1 the list sits next to the pieces, off the release page
                ?: "https://raw.githubusercontent.com/${BuildInfo.REPO}/update-files-${if ("windows" in name) "windows" else "linux"}/${name.removeSuffix(".json")}-$version.json"
        }
        val info = UpdateInfo(
            version = version,
            notes = body.replace(MIN_VERSION, "").trim(),
            url = asset.path("browser_download_url").str ?: return null,
            fileName = asset.path("name").str ?: "Nocturne-update",
            size = asset.path("size").num ?: 0,
            patchUrl = patchList,
            mandatory = mandatory,
        )
        val wasIdle = _state.value is UpdateState.Idle
        _state.value = UpdateState.Available(info)
        if (wasIdle && !manual) runCatching { notifyUpdateAvailable(info.version, info.notes) }
        return info
    }

    suspend fun install(info: UpdateInfo) {
        _state.value = UpdateState.Downloading(info, 0f)
        var lastStep = -1
        runCatching {
            // a few MB of changed files when possible, the whole installer otherwise
            val patched = info.patchUrl?.let { list ->
                runCatching { applyPatch(list) { p -> _state.value = UpdateState.Downloading(info, p) } }.getOrDefault(false)
            } ?: false
            if (patched) return@runCatching
            downloadAndInstall(info.url, info.fileName) { p ->
                _state.value = UpdateState.Downloading(info, p)
                val step = (p * 50).toInt()
                if (step != lastStep) {
                    lastStep = step
                    runCatching { notifyUpdateProgress(info.version, p) }
                }
            }
        }.onSuccess {
            runCatching { notifyUpdateProgress(info.version, null) }
            _state.value = UpdateState.Idle
        }.onFailure {
            runCatching { notifyUpdateProgress(info.version, null) }
            // cancelled (closed, app quitting): nothing failed
            if (it.isCancellation()) { _state.value = UpdateState.Idle; throw it }
            _state.value = UpdateState.Failed(info, it.userMessage() ?: app.nocturne.i18n.t("Download failed"))
        }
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
