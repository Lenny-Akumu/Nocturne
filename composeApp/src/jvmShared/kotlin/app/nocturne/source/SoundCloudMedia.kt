package app.nocturne.source

/** What SoundCloud offers for a track, read from its track JSON (media.transcodings). */
internal data class SoundCloudMedia(
    /** Only DRM streams: nothing we may play, another service has to stand in. */
    val encryptedOnly: Boolean,
    /** Only the 30 s snippet (Go+ track), not the whole song. */
    val previewOnly: Boolean,
) {
    companion object {
        fun of(track: Map<*, *>): SoundCloudMedia {
            val list = ((track["media"] as? Map<*, *>)?.get("transcodings") as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
            fun protocol(t: Map<*, *>) = ((t["format"] as? Map<*, *>)?.get("protocol") as? String).orEmpty()
            val open = list.filter { "encrypted" !in protocol(it) }
            val duration = (track["duration"] as? Number)?.toLong() ?: 0L
            val full = (track["full_duration"] as? Number)?.toLong() ?: 0L
            val snipped = open.isNotEmpty() && open.all { it["snipped"] == true }
            return SoundCloudMedia(
                encryptedOnly = list.isNotEmpty() && open.isEmpty(),
                previewOnly = snipped || (duration > 0 && full - duration > 5_000),
            )
        }

        /** NewPipe keeps the track JSON private; null when it can't be read. */
        fun read(extractor: Any): SoundCloudMedia? = runCatching {
            val field = extractor.javaClass.getDeclaredField("track").apply { isAccessible = true }
            (field.get(extractor) as? Map<*, *>)?.let { of(it) }
        }.getOrNull()
    }
}
