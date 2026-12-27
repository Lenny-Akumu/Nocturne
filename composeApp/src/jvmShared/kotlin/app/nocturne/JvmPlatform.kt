package app.nocturne

import java.io.File
import java.time.LocalTime

object AppDirs {
    lateinit var root: File
}

actual fun nowMillis(): Long = System.currentTimeMillis()

actual fun currentHour(): Int = LocalTime.now().hour

actual fun currentMonthDay(): Pair<Int, Int> = java.time.LocalDate.now().let { it.monthValue to it.dayOfMonth }

actual fun minuteOfDay(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

actual object FileStore {
    private val lock = Any()

    private fun file(name: String) = File(AppDirs.root, name)

    actual fun read(name: String): String? = synchronized(lock) {
        file(name).takeIf { it.exists() }?.readText()
    }

    actual fun write(name: String, content: String) {
        synchronized(lock) {
            AppDirs.root.mkdirs()
            // a second copy of the app (or anything else) may write the same file: never let that become an error dialog
            runCatching { replaceFile(AppDirs.root, name, content) }
                .onFailure { runCatching { app.nocturne.data.AppLog.w("files", "couldn't save $name: $it") } }
        }
    }

    actual fun delete(name: String) {
        synchronized(lock) { file(name).delete() }
    }
}

/**
 * Writes [content] to [dir]/[name] through a temp file of its own, so two writers never rename each
 * other's temp file away. Windows can refuse ATOMIC_MOVE (or briefly lock the target): fall back to
 * a plain replace and try a few times before giving up.
 */
internal fun replaceFile(dir: File, name: String, content: String) {
    val tmp = File(dir, "$name.${java.util.UUID.randomUUID().toString().take(8)}.tmp")
    try {
        tmp.writeText(content)
        val from = tmp.toPath()
        val to = File(dir, name).toPath()
        var last: Exception? = null
        for (attempt in 0 until 10) {
            try {
                java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (e: Exception) {
                last = e
            }
            try {
                java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                return
            } catch (e: Exception) {
                last = e
            }
            // jitter so two writers stop colliding in lockstep
            Thread.sleep(10L * (attempt + 1) + kotlin.random.Random.nextLong(20))
        }
        // Windows' plain replace is delete + rename: losing that race means another writer just saved a newer copy
        if (last is java.nio.file.FileAlreadyExistsException && File(dir, name).exists()) return
        throw last ?: IllegalStateException("can't replace $name")
    } finally {
        tmp.delete()
    }
}

actual fun sha1Hex(text: String): String =
    java.security.MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

actual fun sha256(bytes: ByteArray): ByteArray = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)

actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { java.security.SecureRandom().nextBytes(it) }

fun downloadFile(url: String, target: File, onProgress: (Float) -> Unit) {
    target.parentFile?.mkdirs()
    val conn = java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection
    conn.instanceFollowRedirects = true
    conn.connectTimeout = 15_000
    conn.readTimeout = 30_000
    conn.setRequestProperty("User-Agent", "Nocturne/${BuildInfo.VERSION}")
    try {
        if (conn.responseCode !in 200..299) error("Download failed: HTTP ${conn.responseCode}")
        val total = conn.contentLengthLong
        val tmp = File(target.path + ".part")
        conn.inputStream.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0) onProgress(done.toFloat() / total)
                }
                // a dropped connection can look like a normal end
                if (total > 0 && done < total) throw java.io.IOException("Download cut off at $done of $total")
            }
        }
        target.delete()
        if (!tmp.renameTo(target)) error("Can't save the update")
    } finally {
        conn.disconnect()
    }
}

actual fun systemLocale(): Pair<String, String> = java.util.Locale.getDefault().let { it.language.ifBlank { "en" } to it.country.ifBlank { "US" } }

actual fun aesEncrypt(key: ByteArray, plain: ByteArray): ByteArray {
    val iv = secureRandomBytes(12)
    val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.GCMParameterSpec(128, iv))
    return iv + c.doFinal(plain)
}

actual fun aesDecrypt(key: ByteArray, data: ByteArray): ByteArray {
    val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    c.init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.GCMParameterSpec(128, data, 0, 12))
    return c.doFinal(data, 12, data.size - 12)
}
