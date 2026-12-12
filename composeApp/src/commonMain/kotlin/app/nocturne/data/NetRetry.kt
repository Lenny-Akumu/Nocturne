package app.nocturne.data

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpMethod
import io.ktor.util.AttributeKey
import io.ktor.util.Attributes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Put on a POST that is safe to send twice (InnerTube reads), so the client may retry it. */
val Idempotent = AttributeKey<Boolean>("Idempotent")

/** Whether the last request reached a server; false after a "no network" failure. */
object NetState {
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()
    fun reached() { if (_offline.value) _offline.value = false }
    fun unreachable() { if (!_offline.value) _offline.value = true }
}

private val NetWatch = createClientPlugin("NetWatch") {
    on(Send) { request ->
        try {
            proceed(request).also { NetState.reached() }
        } catch (e: Throwable) {
            if (NetErrors.noNetwork(e)) NetState.unreachable()
            throw e
        }
    }
}

internal fun retriable(method: HttpMethod, attributes: Attributes): Boolean =
    method == HttpMethod.Get || method == HttpMethod.Head || attributes.getOrNull(Idempotent) == true

/** The platform's HTTP client, with its own silent retries turned off (they resend POSTs too). */
expect fun platformHttpClient(block: HttpClientConfig<*>.() -> Unit): HttpClient

/** The app's client: [appNetwork] on the platform engine. */
fun appHttpClient(): HttpClient = platformHttpClient { appNetwork() }

/**
 * Timeouts and retries for the app's client. Only reads are retried: a POST that reached the
 * server once must not add the song or send the message again.
 */
fun HttpClientConfig<*>.appNetwork(requestTimeoutMs: Long = 20_000, connectTimeoutMs: Long = 10_000) {
    // installed first, so the request timeout covers the whole call, retries included
    install(HttpTimeout) {
        requestTimeoutMillis = requestTimeoutMs
        connectTimeoutMillis = connectTimeoutMs
    }
    install(HttpRequestRetry) {
        retryIf(maxRetries = 2) { request, response -> response.status.value in 500..599 && retriable(request.method, request.attributes) }
        // no network or a timeout won't get better in a second: fail at once
        retryOnExceptionIf(maxRetries = 2) { request, cause -> retriable(request.method, request.attributes) && NetErrors.transient(cause) }
        exponentialDelay(base = 2.0, baseDelayMs = 400, maxDelayMs = 3_000, randomizationMs = 150)
    }
    install(NetWatch)
}

/**
 * Wait between background tries (cloud sync, friends) while the server can't be reached:
 * [base], then doubled per failure in a row, up to [cap]. Success or a reset starts over.
 */
class NetBackoff(private val base: Long = 2 * 60_000L, private val cap: Long = 30 * 60_000L) {
    var failures = 0
        private set
    private var loggedWait = -1L

    val active get() = failures > 0

    /** How long to wait before the next try; [normal] while nothing is failing. */
    fun delayMs(normal: Long = base): Long {
        if (failures == 0) return normal
        var d = base
        repeat(failures - 1) { if (d < cap) d *= 2 }
        return d.coerceAtMost(cap)
    }

    /** Counts a failed try. True when the wait just grew, so it's worth one log line. */
    fun failed(): Boolean {
        failures++
        val d = delayMs()
        return (d != loggedWait).also { loggedWait = d }
    }

    fun reset() {
        failures = 0
        loggedWait = -1L
    }
}

/** "2 min" for a log line. */
internal fun minutes(ms: Long) = "${(ms + 30_000) / 60_000} min"
