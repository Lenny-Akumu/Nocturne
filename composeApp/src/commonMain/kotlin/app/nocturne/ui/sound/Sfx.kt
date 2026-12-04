package app.nocturne.ui.sound

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Plays a short WAV clip on top of whatever is playing. */
expect fun playClip(name: String, wav: ByteArray, volume: Float = 1f)

object Sfx {
    @OptIn(ExperimentalEncodingApi::class)
    private fun decode(parts: Array<String>) = Base64.decode(parts.joinToString(""))

    private val startup by lazy { decode(SfxData.startup) }
    private val voice by lazy { decode(SfxData.voice) }
    private val choir by lazy { decode(SfxData.choir) }
    private val glory by lazy { decode(SfxData.glory) }
    private val santa by lazy { decode(SfxData.santa) }

    fun startup() = runCatching {
        val c = app.nocturne.ui.christian.Christian
        val s = app.nocturne.AppGraph.instance.settings.value
        if (!c.active && s.santaSound && app.nocturne.ui.winterNow()) playClip("santa", santa, 0.9f)
        else if (!c.active) playClip("startup", startup, 0.7f)
        else if (c.choir) playClip("choir", choir, 0.8f)
        else playClip("glory", glory, 0.9f)
    }
    fun voice() = runCatching { playClip("voice", voice, 1f) }
}
