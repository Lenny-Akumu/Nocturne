package app.nocturne.data

import app.nocturne.i18n.t
import app.nocturne.source.SourceUnavailableException

class HttpStatusError(val status: Int, message: String) : SourceUnavailableException(message)

/** Turns network failures into something a person can act on; anything else keeps its own message. */
object NetErrors {
    fun message(e: Throwable): String {
        val text = chain(e).firstNotNullOfOrNull { known(it) } ?: e.message?.takeIf { it.isNotBlank() } ?: return generic()
        // raw library messages can carry URLs and hosts; those mean nothing to a person
        return if (leaksAddress(text)) generic() else text
    }

    /** "YouTube Music: …" once, even when the message already names the service. */
    fun labeled(label: String, e: Throwable): String = message(e).let { if (it.startsWith("$label:")) it else "$label: $it" }

    /** YouTube's "Sign in to confirm you're not a bot" (LOGIN_REQUIRED): it limits this network for a while. */
    fun botCheck(e: Throwable): Boolean = chain(e).any { x ->
        val m = x.message.orEmpty().replace('’', '\'')
        name(x) == "SignInConfirmNotBotException" || m.contains("confirm you're not a bot", ignoreCase = true) ||
            (m.contains("LOGIN_REQUIRED") && m.contains("bot", ignoreCase = true))
    }

    /** An age-gated upload. We don't get around those, another service may have the song. */
    fun ageRestricted(e: Throwable): Boolean = chain(e).any { x ->
        val m = x.message.orEmpty()
        name(x) == "AgeRestrictedContentException" || m.contains("age-restricted", ignoreCase = true) ||
            m.contains("age restricted", ignoreCase = true) || m.contains("confirm your age", ignoreCase = true)
    }

    fun botCheckMessage() = t("YouTube is temporarily limiting this network. Try again later or use a different network")

    /** No network at all (no DNS, no route): retrying right away can't help. */
    fun noNetwork(e: Throwable): Boolean = chain(e).any { name(it) in NO_NETWORK }

    /** Worth one more try: a dropped connection, not a timeout, a missing network or a bad certificate. */
    fun transient(e: Throwable): Boolean = chain(e).none { x ->
        val n = name(x)
        x is kotlin.coroutines.cancellation.CancellationException || n in NO_NETWORK || n.contains("Timeout") ||
            n.startsWith("SSL") || n.contains("Certificate")
    }

    private fun chain(e: Throwable): List<Throwable> {
        val out = mutableListOf<Throwable>()
        var c: Throwable? = e
        while (c != null && out.size < 6 && c !in out) { out += c; c = c.cause }
        return out
    }

    private fun name(e: Throwable) = e::class.simpleName.orEmpty()

    private val NO_NETWORK = setOf("UnknownHostException", "UnresolvedAddressException", "NoRouteToHostException", "ConnectException")

    private fun generic() = t("Something went wrong")

    private val url = Regex("https?://", RegexOption.IGNORE_CASE)
    private val ip = Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b")
    private val host = Regex(
        "\\b[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(com|net|org|io|co|me|app|dev|fm|be|tv|info|cloud|xyz|ru|ua|de|uk|us|jp|kr|cn|fr|es|it|pl|pt|cz|tr|eu|gg|ly|to|link|site|invalid|local|localhost)\\b",
        RegexOption.IGNORE_CASE,
    )
    // our own help text points people to this page on purpose
    private const val ALLOWED = "developer.spotify.com"

    internal fun leaksAddress(text: String): Boolean {
        val s = text.replace(ALLOWED, "")
        return url.containsMatchIn(s) || ip.containsMatchIn(s) || host.containsMatchIn(s) || s.contains("localhost", ignoreCase = true)
    }

    private fun known(e: Throwable): String? {
        if (e is HttpStatusError) return when (e.status) {
            429 -> t("Too many requests from your network. Try again later or turn off VPN")
            401, 403 -> t("The server refused access (%s)", e.status)
            in 500..599 -> t("The server is having trouble (%s). Try again later", e.status)
            else -> e.message
        }
        val n = name(e)
        val msg = e.message.orEmpty()
        if (botCheck(e)) return botCheckMessage()
        return when {
            n == "ReCaptchaException" -> t("Too many requests from your network. Try again later or turn off VPN")
            n == "UnknownHostException" || n == "UnresolvedAddressException" ->
                t("Can't find the server. Check your connection, Private DNS or ad blocker")
            n.contains("Timeout") || (n == "InterruptedIOException" && msg.contains("timeout", ignoreCase = true)) ->
                t("The server took too long to answer. Check your connection")
            n.startsWith("SSL") || n.contains("Certificate") ->
                t("Secure connection failed. Check the date and time, VPN or DNS filter")
            n == "ConnectException" || n == "NoRouteToHostException" || n == "SocketException" ||
                n == "EOFException" || n == "StreamResetException" || n == "ProtocolException" || n == "ConnectionShutdownException" ||
                msg.contains("unexpected end of stream", ignoreCase = true) || msg.contains("Connection reset", ignoreCase = true) ||
                msg.contains("Broken pipe", ignoreCase = true) ->
                t("No connection. Check your internet")
            else -> null
        }
    }
}
