package app.nocturne.data

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp

// OkHttp quietly retries a request whose connection dropped, POSTs included; appNetwork decides instead
actual fun platformHttpClient(block: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp) {
    engine { config { retryOnConnectionFailure(false) } }
    block()
}
