package app.nocturne.data

import java.io.File
import java.security.MessageDigest

internal fun fileSha256(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val buf = ByteArray(1 shl 16)
        while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** Throws (and deletes the file) unless it matches the signed hash; null = signatures are off. */
internal fun checkSignedHash(f: File, sha256: String?) {
    if (sha256 == null) return
    if (!fileSha256(f).equals(sha256, ignoreCase = true)) {
        f.delete()
        throw UpdateSignatureException()
    }
}
