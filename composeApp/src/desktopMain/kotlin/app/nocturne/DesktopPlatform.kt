package app.nocturne

actual val platformKind: PlatformKind = PlatformKind.DESKTOP

val isWindows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
val isMac: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)

actual fun deviceName(): String =
    System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
        ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: "PC"

// asked off the UI thread every few seconds: the answer is whatever the last look found
actual fun bluetoothOutput(): Boolean = BtOutput.on

private object BtOutput {
    @Volatile var on = false
    init {
        Thread({
            while (true) {
                on = runCatching { look() }.getOrDefault(false)
                Thread.sleep(8000)
            }
        }, "bt-output").apply { isDaemon = true }.start()
    }

    private fun run(vararg cmd: String): String? = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) { p.destroyForcibly(); null } else out
    }.getOrNull()

    private fun look(): Boolean = when {
        isWindows -> windows()
        isMac -> mac()
        else -> linux()
    }

    private fun linux(): Boolean {
        run("pactl", "get-default-sink")?.let { if (it.isNotBlank() && "not found" !in it) return "bluez" in it }
        return run("wpctl", "inspect", "@DEFAULT_AUDIO_SINK@")?.contains("bluez") == true
    }

    private fun mac(): Boolean {
        val out = run("/usr/sbin/system_profiler", "SPAudioDataType", "-json") ?: return false
        // the item that is the default output, and whether it travels over Bluetooth
        return Regex("\\{[^{}]*\"coreaudio_default_audio_output_device\"\\s*:\\s*\"spaudio_yes\"[^{}]*\\}").findAll(out)
            .any { "coreaudio_device_type_bluetooth" in it.value }
    }

    // the render endpoint made default last (its Role:0 stamp) among the active ones, and whether it hangs off Bluetooth
    private fun windows(): Boolean {
        val out = run("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\MMDevices\\Audio\\Render", "/s") ?: return false
        class Ep(var active: Boolean = false, var role: String = "", var bt: Boolean = false)
        val eps = HashMap<String, Ep>()
        var cur: Ep? = null
        for (line in out.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("HKEY_")) {
                val id = Regex("Render\\\\(\\{[^}]+\\})").find(t)?.groupValues?.get(1)
                cur = id?.let { eps.getOrPut(it) { Ep() } }
                continue
            }
            val e = cur ?: continue
            when {
                t.startsWith("DeviceState") -> e.active = t.endsWith("0x1")
                t.startsWith("Role:0") -> e.role = t.substringAfter("REG_BINARY").trim()
                "BTHENUM" in t.uppercase() || "BTHHFENUM" in t.uppercase() || "BTHLE" in t.uppercase() -> e.bt = true
            }
        }
        return eps.values.filter { it.active && it.role.isNotEmpty() }.maxByOrNull { stamp(it.role) }?.bt == true
    }

    // SYSTEMTIME, little-endian words: year, month, weekday, day, hour, minute, second, ms
    private fun stamp(hex: String): String {
        val b = hex.chunked(2).mapNotNull { it.toIntOrNull(16) }
        if (b.size < 16) return ""
        fun w(i: Int) = b[i * 2] or (b[i * 2 + 1] shl 8)
        return listOf(0, 1, 3, 4, 5, 6, 7).joinToString("") { w(it).toString().padStart(5, '0') }
    }
}
