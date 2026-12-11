package app.nocturne.player

import kotlin.math.ln

object Eq {
    val bands = listOf(60f, 150f, 400f, 1000f, 2400f, 15000f)
    const val MAX_DB = 12f

    val presets: Map<String, List<Float>> = linkedMapOf(
        "Default" to listOf(0f, 0f, 0f, 0f, 0f, 0f),
        "Bass Boost" to listOf(7f, 5f, 1f, 0f, 0f, 0f),
        "Treble Boost" to listOf(0f, 0f, 0f, 1f, 4f, 7f),
        "Vocal" to listOf(-2f, -1f, 2f, 4f, 3f, 0f),
        "Rock" to listOf(5f, 3f, -1f, 1f, 3f, 5f),
        "Pop" to listOf(-1f, 1f, 3f, 3f, 1f, -1f),
        "Electronic" to listOf(5f, 3f, 0f, -1f, 2f, 5f),
        "Hardstyle" to listOf(8f, 4f, -2f, 0f, 3f, 4f),
        "Hip-Hop" to listOf(6f, 4f, 0f, 1f, 1f, 2f),
        "Jazz" to listOf(3f, 2f, -1f, 1f, 2f, 3f),
        "Classical" to listOf(3f, 2f, 0f, 0f, 2f, 4f),
        "Loudness" to listOf(5f, 2f, 0f, 0f, 2f, 5f),
    )

    const val EXTRA_BASS = "Extra Bass Boost"
    val extraBass = listOf(12f, 10f, 3f, 0f, 0f, 0f)

    fun gainAt(freq: Float, gains: List<Float>): Float {
        if (gains.size != bands.size) return 0f
        if (freq <= bands.first()) return gains.first()
        if (freq >= bands.last()) return gains.last()
        val i = bands.indexOfLast { it <= freq }
        val f0 = ln(bands[i]); val f1 = ln(bands[i + 1])
        val t = ((ln(freq) - f0) / (f1 - f0)).coerceIn(0f, 1f)
        return gains[i] + (gains[i + 1] - gains[i]) * t
    }
}

// names stay English everywhere, that's how people search for them; only the hint is translated
enum class TrackVersion(val label: String, val hint: String, val speed: Float, val reverb: Float = 0f) {
    ORIGINAL("Original", "As recorded", 1f),
    SPEED_UP("Speed Up", "Brighter, quicker", 1.25f),
    SLOWED("Slowed", "Deeper, heavier", 0.8f),
    SLOWED_REVERB("Slowed + Reverb", "With a hall echo", 0.85f, 0.45f),
    NIGHTCORE("Nightcore", "Higher, faster", 1.3f);

    fun matches(speed: Float, reverb: Float) = kotlin.math.abs(speed - this.speed) < 0.01f && kotlin.math.abs(reverb - this.reverb) < 0.01f

    companion object {
        val slower = listOf(SLOWED, SLOWED_REVERB)
        val faster = listOf(SPEED_UP, NIGHTCORE)

        /** One of the versions (Slowed, Nightcore…): their sound is the pitch shift, so it stays even with Keep pitch. */
        fun isVersion(speed: Float, reverb: Float) = entries.any { it != ORIGINAL && it.matches(speed, reverb) }

        /**
         * Whether [speed] plays as a version: [presetSpeed] is the speed a version preset set, 0 once the speed
         * was set by hand. A plain 0.8x from a slider stays plain. Below 0 (settings from before) it's a guess by value.
         */
        fun playsAsVersion(speed: Float, reverb: Float, presetSpeed: Float) =
            if (presetSpeed < 0f) isVersion(speed, reverb) else speed != 1f && kotlin.math.abs(speed - presetSpeed) < 0.001f
    }
}
