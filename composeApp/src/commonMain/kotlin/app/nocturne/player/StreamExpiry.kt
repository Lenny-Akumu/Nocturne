package app.nocturne.player

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** How long a resolved stream link can still be used. Signed links (googlevideo, SoundCloud's CDN) say when they die. */
internal object StreamExpiry {
    /** Left over at the end, so a link isn't handed to the player a moment before it dies. */
    const val MARGIN_MS = 90_000L
    /** SoundCloud links that don't say: they live minutes, not hours. */
    const val SOUNDCLOUD_MS = 15 * 60_000L

    /** When the link stops working, in epoch ms, or null if it doesn't say. */
    fun expiresAt(url: String): Long? {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        // googlevideo: expire=, CloudFront canned: Expires=, others: expires=
        (params["expire"] ?: params["Expires"] ?: params["expires"])?.toLongOrNull()?.let { return seconds(it) }
        params["Policy"]?.let { policy(it) }?.let { return seconds(it) }
        return null
    }

    /** Until when a link resolved at [at] for [key] may be used from the cache. */
    fun validUntil(key: String, url: String, at: Long, ttl: Long): Long {
        if (!url.startsWith("http")) return at + ttl
        val dies = expiresAt(url)
        val cap = if (dies == null && key.startsWith("SOUNDCLOUD:")) minOf(ttl, SOUNDCLOUD_MS) else ttl
        return if (dies != null) minOf(at + cap, dies - MARGIN_MS) else at + cap
    }

    // some send ms already
    private fun seconds(v: Long) = if (v > 100_000_000_000L) v else v * 1000

    // CloudFront custom policy: base64 JSON with "AWS:EpochTime": N, using - _ ~ for + = /
    @OptIn(ExperimentalEncodingApi::class)
    private fun policy(raw: String): Long? = runCatching {
        val b64 = raw.replace('-', '+').replace('_', '=').replace('~', '/').replace("%3D", "=").replace("%2B", "+").replace("%2F", "/")
        val text = Base64.decode(b64).decodeToString()
        Regex("\"DateLessThan\"\\s*:\\s*\\{\\s*\"AWS:EpochTime\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toLong()
    }.getOrNull()
}
