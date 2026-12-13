package app.nocturne.data

import app.nocturne.AppGraph
import app.nocturne.BuildInfo
import app.nocturne.FileStore
import app.nocturne.deviceName
import app.nocturne.nowMillis
import app.nocturne.platformKind
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Recent things the app did, kept small so a report can carry them. */
object AppLog {
    private const val FILE = "app.log"
    private const val MAX = 400
    private val lines = MutableStateFlow(FileStore.read(FILE)?.lines()?.takeLast(150)?.plus("—— restart ——").orEmpty())
    private val saver = Persist(FILE, 3000) { lines.value.joinToString("\n") }

    private fun stamp(): String {
        val ms = nowMillis()
        val s = (ms / 1000) % 86400
        return "UTC ${(s / 3600).toString().padStart(2, '0')}:${(s / 60 % 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}"
    }

    fun add(level: Char, tag: String, msg: String) {
        val line = "${stamp()} $level/$tag: ${msg.take(400).replace('\n', ' ')}"
        lines.update { (it + line).takeLast(MAX) }
        saver.schedule()
    }

    fun i(tag: String, msg: String) = add('I', tag, msg)
    fun w(tag: String, msg: String) = add('W', tag, msg)
    fun e(tag: String, msg: String, t: Throwable? = null) = add('E', tag, msg + (t?.let { " — ${it::class.simpleName}: ${it.message}" } ?: ""))

    fun recent(n: Int = 120): String = lines.value.takeLast(n).joinToString("\n")
}

data class ErrorReport(val title: String, val details: String, val crash: Boolean = false, val sig: String = title)

object Errors {
    /** For scopes of their own: log and offer a report instead of crashing (cancellation stays quiet). */
    val handler = kotlinx.coroutines.CoroutineExceptionHandler { _, e -> report(e, "background") }

    private const val CRASH = "last_crash.txt"
    private val _pending = MutableStateFlow<ErrorReport?>(null)
    val pending: StateFlow<ErrorReport?> = _pending.asStateFlow()
    private val asked = mutableSetOf<String>()
    private var lastAsk = 0L
    private val playFails = ArrayDeque<Pair<Long, String>>()

    // the service's own limits, not bugs: nothing a report could fix
    private val known = listOf(
        "go+", "age-restricted", "age restricted", "age gate", "inappropriate", "sign in", "login_required", "not a bot",
        "region", "country", "not available", "unavailable", "private", "removed", "copyright", "no audio stream",
        "no exact copy",
        // no internet / flaky network
        "unable to resolve host", "failed to connect", "timeout", "timed out", "network is unreachable", "connection reset",
        "connection refused", "connection abort", "software caused connection", "no address associated",
    )
    internal fun expected(why: String) = why.lowercase().let { w ->
        known.any { it in w } || exactCopyPrefix().let { p -> p.length > 3 && w.startsWith(p) }
    }
    private fun exactCopyPrefix() = runCatching {
        app.nocturne.i18n.t("No exact copy of “%s” to play").substringBefore("%s").lowercase()
    }.getOrDefault("")

    /** Called by the platform crash handlers; must not touch the UI. */
    fun crashed(t: Throwable) {
        runCatching { FileStore.write(CRASH, "${t::class.simpleName}: ${t.message}\n${t.stackTraceToString().take(6000)}") }
        runCatching { AppLog.e("crash", "app closed", t) }
        runCatching { Persist.flushAll() }
    }

    /** After launch: offer to send what made the app close last time. */
    fun checkLastCrash() {
        val text = FileStore.read(CRASH) ?: return
        FileStore.delete(CRASH)
        val title = text.lineSequence().first().take(160)
        ask(ErrorReport(title, text, crash = true, sig = signature("crash", title, text)))
    }

    fun report(t: Throwable, where: String) {
        if (t.isCancellation()) return
        AppLog.e(where, "unexpected error", t)
        val title = "${t::class.simpleName}: ${t.message ?: ""}".take(160)
        val details = "$where\n${t.stackTraceToString().take(6000)}"
        ask(ErrorReport(title, details, sig = signature("error", title, details)))
    }

    /** One song failing is normal (removed video, region lock); several in a row is worth a look. */
    fun playbackFailed(track: String, why: String) {
        AppLog.w("player", "can't play $track: $why")
        if (expected(why)) return
        val now = nowMillis()
        playFails.addLast(now to track)
        while (playFails.isNotEmpty() && now - playFails.first().first > 5 * 60_000) playFails.removeFirst()
        // retrying one song isn't "several songs"
        if (playFails.map { it.second }.distinct().size >= 3) {
            playFails.clear()
            ask(ErrorReport("Several songs failed to play: $why".take(160), "player\n$why", sig = "playback|${why.take(40)}"))
        }
    }

    private fun ask(r: ErrorReport) {
        if (!r.crash) {
            if (runCatching { !AppGraph.instance.settings.value.offerErrorReports }.getOrDefault(false)) return
            if (r.sig in asked || nowMillis() - lastAsk < 90_000 || _pending.value != null) return
        }
        asked += r.sig
        lastAsk = nowMillis()
        _pending.value = r
    }

    fun dismiss() { _pending.value = null }

    fun info(): String {
        val s = runCatching { AppGraph.instance.settings.value }.getOrNull()
        return "Nocturne ${BuildInfo.VERSION} · ${platformKind.name.lowercase()} · ${deviceName()}" + (s?.let { " · ${it.designStyle.name.lowercase()} · ${it.uiLanguage}" } ?: "")
    }

    private val exClass = Regex("^([A-Za-z_$][A-Za-z0-9_$]*):")
    private val appFrame = Regex("at app\\.nocturne\\.([A-Za-z0-9_$.]+)")
    private val lambdaNo = Regex("\\$[0-9]+")
    private val digits = Regex("[0-9]+")

    /**
     * Groups reports of the same problem across versions: exception class plus the first app frame,
     * no line numbers or lambda indices. Same rule as private.report_sig() on the server (v3-security.sql),
     * so old apps that don't send it land in the same group.
     */
    fun signature(kind: String, title: String, details: String): String {
        val cls = if (kind == "bug") null else exClass.find(title)?.groupValues?.get(1)?.takeIf { it != "null" }
        val sig = if (cls != null) {
            val frame = appFrame.find(details)?.groupValues?.get(1)?.replace(lambdaNo, "").orEmpty()
            "$cls|$frame"
        } else "$kind|" + title.take(120).replace(digits, "#")
        return sig.take(200)
    }

    enum class Sent { OK, TOO_OFTEN, FAILED }

    /** How the server answered a report: over the limit is not worth retrying soon. */
    internal fun outcome(status: Int, body: String): Sent = when {
        status in 200..299 -> Sent.OK
        status == 429 || "slow down" in body -> Sent.TOO_OFTEN
        else -> Sent.FAILED
    }

    /** An older server without the sig column says so; then the report goes without it. */
    internal fun unknownColumn(status: Int, body: String) = status == 400 && ("PGRST204" in body || "'sig'" in body)

    /** Straight to the developer: no account needed. */
    suspend fun send(graph: AppGraph, kind: String, title: String, note: String, details: String, sig: String? = null): Sent = runCatching {
        suspend fun post(withSig: Boolean): Pair<Int, String> {
            val body = buildJsonObject {
                put("kind", kind)
                put("title", title.take(200))
                put("note", note.take(4000))
                put("details", details.take(20_000))
                put("log", AppLog.recent(150).take(40_000))
                put("app", info().take(300))
                if (withSig && !sig.isNullOrBlank()) put("sig", sig.take(200))
                if (graph.cloud.bearer() != null) graph.cloud.state.value.session?.userId?.let { put("user_id", it) }
            }
            val token = graph.cloud.bearer()
            val r = graph.http.post("${Cloud.URL}/rest/v1/reports") {
                header("apikey", Cloud.KEY)
                header("Authorization", "Bearer ${token ?: Cloud.KEY}")
                header("Prefer", "return=minimal")
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            return r.status.value to runCatching { r.bodyAsText() }.getOrDefault("")
        }
        var (code, text) = post(withSig = true)
        if (!sig.isNullOrBlank() && unknownColumn(code, text)) post(withSig = false).let { code = it.first; text = it.second }
        outcome(code, text).also { if (it != Sent.OK) AppLog.w("report", "not sent: $code ${text.take(200)}") }
    }.getOrDefault(Sent.FAILED)
}
