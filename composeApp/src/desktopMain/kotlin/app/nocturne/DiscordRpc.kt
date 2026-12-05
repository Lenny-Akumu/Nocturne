package app.nocturne

import app.nocturne.data.Settings
import app.nocturne.player.PlayerState
import app.nocturne.ui.components.shareUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.abs

object DiscordRpc {
    private var started = false
    private var pipe: Ipc? = null
    private var appId = ""
    private var lastKey: String? = null
    private var lastStart = 0L
    private var retryAt = 0L
    private val windows = System.getProperty("os.name").lowercase().contains("win")

    fun start() {
        if (started) return
        started = true
        thread(isDaemon = true, name = "discord-rpc") {
            while (true) {
                runCatching { tick() }.onFailure {
                    close()
                    DiscordPresence.status = it.message ?: "Discord isn't running"
                }
                Thread.sleep(2000)
            }
        }
    }

    private fun tick() {
        val graph = AppGraph.instance
        val s = graph.settings.state.value
        if (!s.discordRpc) {
            close()
            DiscordPresence.status = ""
            return
        }
        val id = s.discordAppId.ifBlank { BuildInfo.DISCORD_APP_ID }
        if (pipe == null || appId != id) {
            close()
            if (System.currentTimeMillis() < retryAt) return
            retryAt = System.currentTimeMillis() + 10_000
            connect(id)
        }
        val p = graph.player.state.value
        val activity = activity(s, p)
        val start = System.currentTimeMillis() - p.positionMs
        // duration often lands a moment after the track starts; without it Discord drops the bar
        val key = activity.toString() + "|" + (if (s.discordShowTime && p.isPlaying) p.durationMs / 1000 else -1)
        if (key == lastKey && (!s.discordShowTime || !p.isPlaying || abs(start - lastStart) < 3000)) return
        val payload = buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            put("nonce", UUID.randomUUID().toString())
            putJsonObject("args") {
                put("pid", ProcessHandle.current().pid())
                put("activity", withTime(activity, s, p, start))
            }
        }
        send(1, payload.toString())
        val reply = read()
        if (reply.contains("\"evt\":\"ERROR\"")) {
            val msg = runCatching { Json.parseToJsonElement(reply).jsonObject["data"]!!.jsonObject["message"]!!.jsonPrimitive.content }.getOrNull()
            DiscordPresence.status = "Discord: ${msg ?: "error"}"
        } else {
            DiscordPresence.status = "Connected to Discord"
        }
        lastKey = key
        lastStart = start
    }

    private fun activity(s: Settings, p: PlayerState): JsonElement {
        val track = p.current ?: return JsonNull
        if (!p.isPlaying && !s.discordShowPaused) return JsonNull
        fun line(tpl: String) = DiscordPresence.fill(tpl, track).take(128).takeIf { it.isNotEmpty() }?.padEnd(2, '​')
        val art = track.artworkUrl?.takeIf { s.discordShowArtwork && it.startsWith("https://") && it.length <= 256 }
        val icon = DiscordPresence.sourceIcon(track.source).takeIf { s.discordShowSource }
        return buildJsonObject {
            put("type", s.discordActivityType)
            put("status_display_type", s.discordStatusDisplay)
            line(s.discordDetails)?.let { put("details", it) }
            line(s.discordState)?.let { put("state", it) }
            putJsonObject("assets") {
                val large = art ?: icon
                if (large != null) {
                    put("large_image", large)
                    line(s.discordLargeText)?.let { put("large_text", it) }
                }
                if (art != null && icon != null) {
                    put("small_image", icon)
                    (if (p.isPlaying) line(s.discordSmallText) else app.nocturne.i18n.t("Paused"))?.let { put("small_text", it) }
                }
            }
            val url = track.shareUrl()
            val label = DiscordPresence.fill(s.discordButton, track).take(32)
            // Listen-together invite: https page that opens nocturne://join (Discord buttons must be https, max 2, label <= 32).
            val invite = AppGraph.instance.party.discordInvite
            val buttons = buildList<Pair<String, String>> {
                invite?.let { add(app.nocturne.i18n.t("Listen together").take(32) to app.nocturne.party.PartyLinks.joinUrl(it)) }
                if (s.discordShowButton && label.isNotEmpty() && url.startsWith("http")) add(label to url.take(512))
            }.take(2)
            if (buttons.isNotEmpty()) putJsonArray("buttons") { buttons.forEach { (l, u) -> addJsonObject { put("label", l); put("url", u) } } }
            invite?.let { putJsonObject("party") { put("id", "nocturne-${it.lowercase()}") } }
        }
    }

    private fun withTime(activity: JsonElement, s: Settings, p: PlayerState, start: Long): JsonElement {
        if (activity !is JsonObject || !s.discordShowTime || !p.isPlaying) return activity
        return JsonObject(activity + ("timestamps" to buildJsonObject {
            put("start", start)
            if (p.durationMs > 0) put("end", start + p.durationMs)
        }))
    }

    private fun connect(id: String) {
        val file = (if (windows) (0..9).firstNotNullOfOrNull { i ->
            runCatching { RandomAccessFile("\\\\.\\pipe\\discord-ipc-$i", "rw") }.getOrNull()?.let(::PipeIpc)
        } else unixSocket()) ?: throw IllegalStateException(if (windows) "Discord isn't running" else "Discord isn't running (no discord-ipc socket in $lastSearched). The browser version of Discord can't show activity — use the desktop app or Vesktop")
        pipe = file
        send(0, buildJsonObject { put("v", 1); put("client_id", id) }.toString())
        val reply = read()
        if (!reply.contains("\"READY\"")) {
            close()
            throw IllegalStateException(if (reply.contains("4000") || reply.contains("Invalid")) "Invalid Application ID" else "Discord refused the connection")
        }
        appId = id
        lastKey = null
        DiscordPresence.status = "Connected to Discord"
    }

    private fun send(op: Int, json: String) {
        val body = json.toByteArray()
        val buf = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(body.size).put(body)
        pipe!!.write(buf.array())
    }

    private fun read(): String {
        val f = pipe!!
        val head = ByteArray(8)
        f.readFully(head)
        val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        val op = bb.int
        val len = bb.int
        val body = ByteArray(len)
        f.readFully(body)
        val text = body.decodeToString()
        if (op == 2) throw IllegalStateException(if (text.contains("4000")) "Invalid Application ID" else "Discord closed the connection")
        return text
    }

    // Linux/macOS: discord-ipc-N in the runtime dir, also inside Flatpak/Snap sandboxes (Discord, Vesktop, arRPC)
    private fun unixSocket(): Ipc? {
        val bases = listOfNotNull(System.getenv("XDG_RUNTIME_DIR"), "/run/user/" + uid(), System.getenv("TMPDIR"), "/tmp").distinct().map(::File).filter { it.isDirectory }
        // any client (Discord, Canary, PTB, Vesktop, Equibop, Legcord, arRPC) in Flatpak/Snap sandboxes too
        val sockets = mutableListOf<File>()
        fun scan(dir: File, depth: Int) {
            // unreadable dirs (systemd/inaccessible) just return null here
            val list = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in list) {
                if (f.name.matches(Regex("discord-ipc-\\d"))) sockets += f
                else if (depth > 0 && runCatching { f.isDirectory && !java.nio.file.Files.isSymbolicLink(f.toPath()) }.getOrDefault(false)) scan(f, depth - 1)
            }
        }
        bases.forEach { scan(it, if (it.path.startsWith("/run/user") || it.path == System.getenv("XDG_RUNTIME_DIR")) 4 else 1) }
        for (f in sockets.distinctBy { it.absolutePath }.sortedBy { it.name }) {
            runCatching {
                java.nio.channels.SocketChannel.open(java.net.UnixDomainSocketAddress.of(f.toPath()))
            }.getOrNull()?.let { return SocketIpc(it) }
        }
        lastSearched = bases.joinToString { it.path }
        return null
    }

    private var lastSearched = ""

    private fun uid(): String = runCatching {
        java.nio.file.Files.getAttribute(File(System.getProperty("user.home")).toPath(), "unix:uid").toString()
    }.getOrDefault("1000")

    private interface Ipc {
        fun write(b: ByteArray)
        fun readFully(b: ByteArray)
        fun close()
    }

    private class PipeIpc(val f: RandomAccessFile) : Ipc {
        override fun write(b: ByteArray) = f.write(b)
        override fun readFully(b: ByteArray) = f.readFully(b)
        override fun close() = f.close()
    }

    private class SocketIpc(val ch: java.nio.channels.SocketChannel) : Ipc {
        override fun write(b: ByteArray) {
            val buf = ByteBuffer.wrap(b)
            while (buf.hasRemaining()) ch.write(buf)
        }
        override fun readFully(b: ByteArray) {
            val buf = ByteBuffer.wrap(b)
            while (buf.hasRemaining()) if (ch.read(buf) < 0) throw java.io.EOFException("Discord closed the connection")
        }
        override fun close() = ch.close()
    }

    private fun close() {
        runCatching { pipe?.close() }
        pipe = null
        appId = ""
        lastKey = null
    }
}
