package app.nocturne.source

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun JsonElement?.path(vararg keys: Any): JsonElement? {
    var cur: JsonElement? = this
    for (k in keys) {
        cur = when (k) {
            is String -> (cur as? JsonObject)?.get(k)
            is Int -> (cur as? JsonArray)?.getOrNull(k)
            else -> null
        } ?: return null
    }
    return cur
}

val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
val JsonElement?.num: Long? get() = (this as? JsonPrimitive)?.content?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
val JsonElement?.arr: JsonArray? get() = this as? JsonArray
val JsonElement?.obj: JsonObject? get() = this as? JsonObject

fun JsonElement?.runsText(): String? =
    path("runs").arr?.joinToString("") { it.path("text").str.orEmpty() }?.takeIf { it.isNotBlank() }
        ?: path("simpleText").str

fun JsonElement.findAll(key: String, out: MutableList<JsonElement> = mutableListOf()): List<JsonElement> {
    when (this) {
        is JsonObject -> for ((k, v) in this) {
            if (k == key) out += v else v.findAll(key, out)
        }
        is JsonArray -> for (v in this) v.findAll(key, out)
        else -> Unit
    }
    return out
}

fun JsonElement?.bestThumbnail(): String? {
    val list = this.arr ?: return null
    val url = list.lastOrNull().path("url").str ?: return null
    return upscaleArtwork(url)
}

private val ytThumb = Regex("https?://i\\d*\\.ytimg\\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/[^?]*")

fun upscaleArtwork(url: String): String {
    ytThumb.find(url)?.let { return "https://i.ytimg.com/vi/${it.groupValues[1]}/hq720.jpg" }
    return when {
        url.contains("googleusercontent.com") || url.contains("ggpht.com") -> when {
            Regex("=[ws]\\d+").containsMatchIn(url) -> url.replace(Regex("=[ws]\\d+[^/]*$"), "=w800-h800-l90-rj")
            !url.contains('=') -> "$url=w800-h800-l90-rj"
            else -> url
        }
        url.contains("sndcdn.com") -> url.replace(Regex("-(large|t\\d+x\\d+|small|badge|tiny|mini|crop)\\."), "-t500x500.")
        else -> url
    }
}

fun artworkFallbacks(url: String): List<String> {
    val id = ytThumb.find(url)?.groupValues?.get(1) ?: return emptyList()
    return listOf("sddefault", "hqdefault", "mqdefault").map { "https://i.ytimg.com/vi/$id/$it.jpg" }
}

fun parseClock(text: String?): Long {
    if (text.isNullOrBlank()) return 0
    val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
    if (parts.isEmpty()) return 0
    return parts.fold(0L) { acc, v -> acc * 60 + v } * 1000
}

/** The same artwork at a size close to [px] (only for hosts that serve sizes), so list thumbnails don't decode 800 px covers. */
fun artworkForSize(url: String, px: Int): String {
    if (px <= 0) return url
    return when {
        url.contains("googleusercontent.com") || url.contains("ggpht.com") -> {
            val side = listOf(120, 240, 360, 544).firstOrNull { it >= px } ?: return url
            url.replace(Regex("=w\\d+-h\\d+(-l90-rj)?$"), "=w$side-h$side-l90-rj")
        }
        url.contains("i.ytimg.com/vi/") && url.endsWith("/hq720.jpg") && px <= 320 -> url.removeSuffix("hq720.jpg") + "mqdefault.jpg"
        url.contains("sndcdn.com") && url.contains("-t500x500.") && px <= 300 -> url.replace("-t500x500.", "-t300x300.")
        else -> url
    }
}
