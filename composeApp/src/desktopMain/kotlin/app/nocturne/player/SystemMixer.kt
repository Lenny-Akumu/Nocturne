package app.nocturne.player

import app.nocturne.AppGraph
import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.ptr.FloatByReference
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/** Nocturne's own slider in the system volume mixer (Windows sessions, PipeWire/PulseAudio streams). */
interface SystemMixer {
    /** 0..1, or null while the system has no stream of ours. */
    fun get(): Float?
    fun set(v: Float)

    /** Which output / stream the last get() looked at; a new one starts at its own remembered level. */
    val where: String? get() = null

    companion object {
        fun create(): SystemMixer? {
            val os = System.getProperty("os.name").orEmpty()
            return when {
                os.startsWith("Windows", true) -> WindowsMixer
                os.startsWith("Linux", true) -> PulseMixer.takeIf { it.usable() }
                else -> null
            }
        }
    }
}

/**
 * Keeps the app's volume and the system mixer's "Nocturne" slider the same, both ways.
 * The mixer holds the user's volume; fades (crossfade, DJ transitions, sleep timer) stay inside the app,
 * so the mixer slider doesn't jump on every song change.
 */
object MixerSync {
    /** The user's volume as the system mixer applies it; null when the mixer isn't in charge. */
    @Volatile var userVolume: Float? = null
        private set

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "mixer").apply { isDaemon = true } }.asCoroutineDispatcher()

    fun start(graph: AppGraph, engine: VlcAudioEngine?) {
        engine?.onExternalVolume = { v -> if (userVolume == null) graph.settings.update { it.copy(volume = v) } }
        if (engine != null) graph.scope.launch { graph.settings.state.map { it.volume }.distinctUntilChanged().collect { engine.userLevel = it } }
        val mixer = SystemMixer.create() ?: return
        graph.scope.launch(io) {
            var synced = -1f
            var setAt = 0L
            // the app's slider moved: hand it to the system
            launch {
                graph.settings.state.map { it.volume.coerceIn(0f, 1f) }.distinctUntilChanged().collect { v ->
                    if (userVolume != null && abs(v - synced) > 0.004f) {
                        synced = v
                        setAt = System.currentTimeMillis()
                        runCatching { mixer.set(v) }
                        userVolume = v
                        engine?.refreshGain()
                    }
                }
            }
            var lastWhere: String? = null
            var seen: Float? = null
            while (true) {
                val os = if (engine?.mixerReady == true) runCatching { mixer.get() }.getOrNull() else null
                if (os == null) {
                    // our stream is gone (or not there yet): the app does the volume itself again
                    if (userVolume != null) { userVolume = null; engine?.refreshGain() }
                } else if (userVolume == null || mixer.where != lastWhere) {
                    // stream found: the app's volume wins once, then they follow each other
                    val v = graph.settings.value.volume.coerceIn(0f, 1f)
                    synced = v
                    setAt = System.currentTimeMillis()
                    runCatching { mixer.set(v) }
                    userVolume = v
                    engine?.refreshGain()
                } else if (abs(os - synced) <= 0.015f) {
                    seen = null
                } else if (engine?.settling == true || engine?.overlapping == true) {
                    // a song just started: the stream was rebuilt and came back at some restored level, put ours back
                    seen = null
                    setAt = System.currentTimeMillis()
                    runCatching { mixer.set(synced) }
                } else if (System.currentTimeMillis() - setAt > 1500 && (seen == null || abs(os - seen!!) > 0.005f)) {
                    // first look at a new level: only believe it if it's still there next time
                    seen = os
                } else if (System.currentTimeMillis() - setAt > 1500) {
                    // moved in the system mixer (right after our own change it may still report the old level)
                    seen = null
                    synced = os
                    userVolume = os
                    graph.settings.update { it.copy(volume = os) }
                    engine?.refreshGain()
                }
                lastWhere = if (os == null) null else mixer.where
                // pactl is a process per look, so Linux checks once a second; WASAPI is cheap
                delay(if (os == null) 5000 else if (mixer === WindowsMixer) 300 else 1000)
            }
        }
    }
}

/** Linux: our sink input in PipeWire / PulseAudio, through pactl. */
private object PulseMixer : SystemMixer {
    private val pid = ProcessHandle.current().pid().toString()

    fun usable() = runCatching { run("pactl", "info") != null }.getOrDefault(false)

    private fun run(vararg cmd: String): String? {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        return if (p.waitFor() == 0) out else null
    }

    private data class Input(val index: String, val level: Float)

    // "Sink Input #12 … Volume: front-left: 30934 /  47% / … application.process.id = "1234""
    private fun ours(): List<Input> {
        val text = run("pactl", "list", "sink-inputs") ?: return emptyList()
        return text.split("Sink Input #").drop(1).mapNotNull { block ->
            if (!block.contains("application.process.id = \"$pid\"")) return@mapNotNull null
            val index = block.substringBefore('\n').trim()
            // the raw value (65536 = 100%), not the rounded percent next to it
            val m = Regex("Volume:[^\\n]*?(\\d+)\\s*/\\s*(\\d+)%").find(block) ?: return@mapNotNull null
            val raw = m.groupValues[1].toIntOrNull()
            Input(index, raw?.let { it / 65536f } ?: (m.groupValues[2].toInt() / 100f))
        }
    }

    @Volatile private var input: String? = null
    override val where: String? get() = input

    override fun get(): Float? = ours().minByOrNull { it.index.toIntOrNull() ?: Int.MAX_VALUE }?.let { input = it.index; it.level }

    override fun set(v: Float) {
        val raw = (v.coerceIn(0f, 1f) * 65536).roundToInt().toString()
        ours().forEach { run("pactl", "set-sink-input-volume", it.index, raw) }
    }
}

/** Windows: our audio session on the default output (the row in the Volume mixer), through WASAPI. */
private object WindowsMixer : SystemMixer {
    private val pid = ProcessHandle.current().pid().toInt()
    private var comReady = false
    @Volatile private var device: String? = null
    override val where: String? get() = device

    private val CLSID_MMDeviceEnumerator = Guid.GUID("{BCDE0395-E52F-467C-8E3D-C4579291692E}")
    private val IID_IMMDeviceEnumerator = Guid.GUID("{A95664D2-9614-4F35-A746-DE8DB63617E6}")
    private val IID_IAudioSessionManager2 = Guid.GUID("{77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F}")
    private val IID_IAudioSessionControl2 = Guid.GUID("{BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D}")
    private val IID_ISimpleAudioVolume = Guid.GUID("{87CE5498-68D6-44E5-9215-6DA47EF883D8}")
    private const val CLSCTX_ALL = 23

    // COM by hand: method [index] of the object's vtable
    private fun call(obj: Pointer, index: Int, vararg args: Any?): Int {
        val vtbl = obj.getPointer(0)
        val fn = Function.getFunction(vtbl.getPointer(index.toLong() * Native.POINTER_SIZE), Function.ALT_CONVENTION)
        return fn.invokeInt(arrayOf<Any?>(obj, *args))
    }

    private fun release(obj: Pointer?) { if (obj != null) runCatching { call(obj, 2) } }

    /** Every volume control of our process's sessions, active ones first; the caller releases them. */
    private fun volumes(): List<Pointer> {
        if (!comReady) { Ole32.INSTANCE.CoInitializeEx(null, 0); comReady = true }
        val out = ArrayList<Pointer>()
        val en = PointerByReference()
        if (Ole32.INSTANCE.CoCreateInstance(CLSID_MMDeviceEnumerator, null, CLSCTX_ALL, IID_IMMDeviceEnumerator, en).toInt() != 0) return out
        val enumerator = en.value
        val dev = PointerByReference()
        try {
            if (call(enumerator, 4, 0, 1, dev) != 0) return out // GetDefaultAudioEndpoint(eRender, eMultimedia)
            val idRef = PointerByReference()
            if (call(dev.value, 5, idRef) == 0 && idRef.value != null) { // GetId
                device = runCatching { idRef.value.getWideString(0) }.getOrNull()
                Ole32.INSTANCE.CoTaskMemFree(idRef.value)
            }
            val mgr = PointerByReference()
            if (call(dev.value, 3, IID_IAudioSessionManager2, CLSCTX_ALL, null, mgr) != 0) return out // Activate
            val sessions = PointerByReference()
            try {
                if (call(mgr.value, 5, sessions) != 0) return out // GetSessionEnumerator
                val count = IntByReference()
                call(sessions.value, 3, count)
                for (i in 0 until count.value) {
                    val ctl = PointerByReference()
                    if (call(sessions.value, 4, i, ctl) != 0) continue
                    val ctl2 = PointerByReference()
                    try {
                        if (call(ctl.value, 0, IID_IAudioSessionControl2, ctl2) != 0) continue
                        val id = IntByReference()
                        call(ctl2.value, 14, id) // GetProcessId
                        if (id.value != pid) continue
                        val state = IntByReference()
                        call(ctl.value, 3, state) // GetState: 1 = active
                        val vol = PointerByReference()
                        if (call(ctl.value, 0, IID_ISimpleAudioVolume, vol) == 0) { if (state.value == 1) out.add(0, vol.value) else out += vol.value }
                    } finally {
                        release(ctl2.value); release(ctl.value)
                    }
                }
            } finally {
                release(sessions.value); release(mgr.value)
            }
        } finally {
            release(dev.value); release(enumerator)
        }
        return out
    }

    override fun get(): Float? {
        val vs = volumes()
        try {
            val f = FloatByReference()
            return vs.firstOrNull()?.let { if (call(it, 4, f) == 0) f.value else null } // GetMasterVolume
        } finally { vs.forEach(::release) }
    }

    override fun set(v: Float) {
        val vs = volumes()
        try { vs.forEach { call(it, 3, v.coerceIn(0f, 1f), null) } } // SetMasterVolume
        finally { vs.forEach(::release) }
    }
}
