package app.nocturne.data

import app.nocturne.downloadFile
import app.nocturne.isWindows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.File
import kotlin.system.exitProcess

actual suspend fun downloadAndInstall(url: String, fileName: String, size: Long, sha256: String?, onProgress: (Float) -> Unit) {
    val file = File(File(System.getProperty("java.io.tmpdir"), "nocturne-update"), fileName)
    withContext(Dispatchers.IO) {
        downloadFile(url, file, onProgress)
        checkSignedHash(file, sha256)
    }
    if (isWindows) {
        // stays wherever the user moved it (the installer defaults to %LOCALAPPDATA%\Programs)
        val dir = appInstallDir()?.let { "/DIR=$it" }
        ProcessBuilder(listOfNotNull(file.absolutePath, "/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/CLOSEAPPLICATIONS", dir)).start()
        exitProcess(0)
    } else if (file.name.endsWith(".tar.gz")) {
        installLinux(file)
    } else if (app.nocturne.isLinux) {
        // .deb / .rpm: the distro's package installer takes it from here
        runCatching { ProcessBuilder("xdg-open", file.absolutePath).start() }.getOrElse { Desktop.getDesktop().open(file) }
    } else {
        Desktop.getDesktop().open(file)
    }
}

// how this copy got onto a Linux box: null = the tar.gz in a folder we can write to
private val linuxPackage: String? by lazy {
    val dir = appInstallDir()
    when {
        !app.nocturne.isLinux -> null
        File("/var/lib/dpkg/info/nocturne.list").exists() -> "deb"
        dir == "/opt/nocturne" && runCatching { ProcessBuilder("rpm", "-q", "nocturne").start().waitFor() == 0 }.getOrDefault(false) -> "rpm"
        dir != null && !File(dir).canWrite() -> "other"
        else -> null
    }
}

private object Tray {
    fun show(title: String, text: String) {
        app.nocturne.AppTray.ensureForNotify()
        app.nocturne.AppTray.notify(title, text)
    }
}

actual fun notifyUpdateAvailable(version: String, notes: String) {
    runCatching { Tray.show(app.nocturne.i18n.t("Nocturne %s is available", version), app.nocturne.i18n.t("Open Nocturne and click Update to install it.")) }
}

actual fun notifyUpdateProgress(version: String, progress: Float?) = Unit

actual fun notifyRelease(title: String, text: String) {
    runCatching { Tray.show(title, text) }
}

actual fun notifySocial(tag: String, title: String, text: String) {
    runCatching { Tray.show(title, text) }
}

actual fun clearSocialNotice(tag: String) = Unit
actual fun askSocialNotices() = Unit

actual fun isUpdateAsset(name: String): Boolean = when {
    isWindows -> name.contains("Setup", ignoreCase = true) && name.endsWith(".exe")
    app.nocturne.isMac -> name.endsWith("-macos-" + (if (System.getProperty("os.arch") == "aarch64") "arm64" else "x64") + ".dmg")
    else -> when (linuxPackage) {
        "deb" -> name == "Nocturne-linux-x64.deb"
        "rpm" -> name == "Nocturne-linux-x64.rpm"
        // pacman / AUR and other read-only installs update through the package manager
        "other" -> false
        else -> name.endsWith("-linux-x64.tar.gz")
    }
}

// Unpacks next to the running copy, swaps it in once we exit, then starts the new one.
private fun installLinux(archive: File) {
    val bin = ProcessHandle.current().info().command().orElse(null)?.let(::File) ?: error("Can't find the running app")
    val root = bin.parentFile?.parentFile ?: error("Unexpected install layout")
    val stage = File(root.parentFile, ".nocturne-update").apply { deleteRecursively(); mkdirs() }
    val tar = ProcessBuilder("tar", "-xzf", archive.absolutePath, "-C", stage.absolutePath).inheritIO().start()
    if (tar.waitFor() != 0) error("Couldn't unpack the update")
    val fresh = stage.listFiles()?.firstOrNull { it.isDirectory } ?: error("Empty update")
    val pid = ProcessHandle.current().pid()
    val script = """
        while kill -0 $pid 2>/dev/null; do sleep 0.3; done
        rm -rf '${root.absolutePath}.old'
        mv '${root.absolutePath}' '${root.absolutePath}.old' && mv '${fresh.absolutePath}' '${root.absolutePath}' && rm -rf '${root.absolutePath}.old' '${stage.absolutePath}'
        nohup '${File(root, "bin/" + bin.name).absolutePath}' >/dev/null 2>&1 &
    """.trimIndent()
    ProcessBuilder("sh", "-c", script).start()
    exitProcess(0)
}

// Windows list renamed after 1.13.1: those builds broke on non-Latin folder names and must take the installer
actual val patchListName: String? get() = when {
    isWindows -> "Nocturne-patch-windows.json"
    app.nocturne.isMac || linuxPackage != null -> null
    else -> "Nocturne-files-linux.json"
}

@kotlinx.serialization.Serializable
private class PatchFile(val p: String, val h: String, val s: Long, val u: String? = null, val x: Boolean = false)

@kotlinx.serialization.Serializable
private class PatchList(val version: String, val full: Long, val files: List<PatchFile>)

private fun sha256(f: File): String = fileSha256(f)

/**
 * Compares the release's file list with the installed files, downloads only what differs (checked against
 * its hash), then swaps those files in once the app has exited and starts it again.
 * Returns false whenever the full installer is the safer way: unknown layout, files without a link, or most of the app changed.
 * With [sha256] set the list must match it; the list's own hashes then vouch for every piece.
 */
actual suspend fun applyPatch(listUrl: String, sha256: String?, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
    val root = appInstallDir()?.let(::File)?.takeIf { it.isDirectory } ?: return@withContext false
    val listFile = File(File(System.getProperty("java.io.tmpdir"), "nocturne-update"), "files.json")
    downloadFile(listUrl, listFile) {}
    checkSignedHash(listFile, sha256)
    val list = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(PatchList.serializer(), listFile.readText())
    val need = list.files.filter { e ->
        val f = File(root, e.p)
        !(f.isFile && f.length() == e.s && sha256(f) == e.h)
    }
    if (need.isEmpty() || need.any { it.u == null }) return@withContext false
    val bytes = need.sumOf { it.s }
    if (bytes > list.full * 6 / 10) return@withContext false

    val stage = if (isWindows) File(System.getProperty("java.io.tmpdir"), "nocturne-patch") else File(root.parentFile, ".nocturne-patch")
    stage.deleteRecursively()
    var done = 0L
    for (e in need) {
        val target = File(stage, e.p)
        downloadFile(e.u!!, target) { p -> onProgress(((done + e.s * p) / bytes).toFloat().coerceIn(0f, 1f)) }
        if (target.length() != e.s || sha256(target) != e.h) { stage.deleteRecursively(); error("Damaged download: ${e.p}") }
        if (e.x) target.setExecutable(true, false)
        done += e.s
    }
    onProgress(1f)
    swapAndRestart(root, stage)
    true
}

// The running app holds its files open, so a small script waits for it to exit, copies the new files over and starts it again.
private fun swapAndRestart(root: File, stage: File): Nothing {
    val pid = ProcessHandle.current().pid()
    if (isWindows) {
        // cmd reads .cmd files in the OEM code page, so paths (Cyrillic user names) go in through the environment
        val script = File(System.getProperty("java.io.tmpdir"), "nocturne-patch.cmd")
        script.writeText(
            """
            @echo off
            :wait
            tasklist /FI "PID eq %NOC_PID%" 2>nul | find "%NOC_PID%" >nul && (timeout /t 1 /nobreak >nul & goto wait)
            robocopy "%NOC_STAGE%" "%NOC_ROOT%" /E /R:10 /W:1 /NFL /NDL /NJH /NJS /NP >nul
            rmdir /S /Q "%NOC_STAGE%"
            start "" "%NOC_ROOT%\Nocturne.exe"
            del "%~f0"
            """.trimIndent().replace("\n", "\r\n"),
            Charsets.US_ASCII,
        )
        ProcessBuilder("cmd", "/c", "start", "\"\"", "/min", script.absolutePath).apply {
            environment()["NOC_PID"] = pid.toString()
            environment()["NOC_STAGE"] = stage.absolutePath
            environment()["NOC_ROOT"] = root.absolutePath
        }.start()
    } else {
        val bin = File(root, "bin/Nocturne")
        val script = """
            while kill -0 $pid 2>/dev/null; do sleep 0.3; done
            cp -a '${stage.absolutePath}/.' '${root.absolutePath}/' && rm -rf '${stage.absolutePath}'
            chmod +x '${bin.absolutePath}'
            nohup '${bin.absolutePath}' >/dev/null 2>&1 &
        """.trimIndent()
        ProcessBuilder("sh", "-c", script).start()
    }
    exitProcess(0)
}

private val ED25519_X509_PREFIX = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)

// the JDK has Ed25519 since 15, and the bundled runtime carries all modules
actual fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean = publicKey.size == 32 && signature.size == 64 && runCatching {
    val key = java.security.KeyFactory.getInstance("Ed25519").generatePublic(java.security.spec.X509EncodedKeySpec(ED25519_X509_PREFIX + publicKey))
    java.security.Signature.getInstance("Ed25519").run {
        initVerify(key)
        update(message)
        verify(signature)
    }
}.getOrDefault(false)
