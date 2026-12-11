package app.nocturne.data

import app.nocturne.i18n.t
import app.nocturne.source.SourceUnavailableException

class HttpStatusError(val status: Int, message: String) : SourceUnavailableException(message)

/** Turns network failures into something a person can act on; anything else keeps its own message. */
object NetErrors {
    fun message(e: Throwable): String {
        var c: Throwable? = e
        repeat(6) {
            val x = c ?: return@repeat
            known(x)?.let { return it }
            c = x.cause
        }
        return e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
    }

    private fun known(e: Throwable): String? {
        if (e is HttpStatusError) return when (e.status) {
            429 -> t("Too many requests from your network. Try again later or turn off VPN")
            401, 403 -> t("The server refused access (%s)", e.status)
            in 500..599 -> t("The server is having trouble (%s). Try again later", e.status)
            else -> e.message
        }
        val n = e::class.simpleName.orEmpty()
        return when {
            n == "ReCaptchaException" -> t("Too many requests from your network. Try again later or turn off VPN")
            n == "UnknownHostException" || n == "UnresolvedAddressException" ->
                t("Can't find the server. Check your connection, Private DNS or ad blocker")
            n.contains("Timeout") -> t("The server took too long to answer. Check your connection")
            n.startsWith("SSL") || n.contains("Certificate") ->
                t("Secure connection failed. Check the date and time, VPN or DNS filter")
            n == "ConnectException" || n == "NoRouteToHostException" || n == "SocketException" ->
                t("No connection. Check your internet")
            else -> null
        }
    }
}
