package app.nocturne.data

import kotlin.io.encoding.Base64

/**
 * Ed25519 public key (base64, raw 32 bytes) that release files are signed with; see docs/UPDATE_SIGNING.md.
 * Empty = updates are installed unchecked, as before. Once set, an update without a valid signature is refused.
 */
const val UPDATE_PUBLIC_KEY = ""

/** Plain Ed25519 check; false for a malformed key or signature. */
expect fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean

class UpdateSignatureException : Exception("Update signature check failed")

/**
 * Each signed file `X` has a `X.sig` next to it: one line, `<sha256 hex of X> <base64 signature>`.
 * The signature covers "nocturne-update:<version>:<sha256 hex>", so an old signed file can't pose as a newer version.
 * packaging/sign_update.py writes these.
 */
object UpdateSigning {
    sealed interface Result {
        /** No key built in: nothing to check. */
        data object Unchecked : Result
        data class Valid(val sha256: String) : Result
        data object Invalid : Result
    }

    val required: Boolean get() = UPDATE_PUBLIC_KEY.isNotBlank()

    fun message(version: String, sha256: String): ByteArray = "nocturne-update:$version:$sha256".encodeToByteArray()

    /** [sig] is the .sig file's text, null when it couldn't be fetched. */
    fun check(sig: String?, version: String, publicKey: String = UPDATE_PUBLIC_KEY): Result {
        if (publicKey.isBlank()) return Result.Unchecked
        val parts = sig?.trim()?.split(Regex("\\s+")) ?: return Result.Invalid
        if (parts.size != 2) return Result.Invalid
        val hash = parts[0].lowercase()
        if (!Regex("[0-9a-f]{64}").matches(hash)) return Result.Invalid
        val ok = runCatching {
            ed25519Verify(Base64.decode(publicKey.trim()), message(version, hash), Base64.decode(parts[1]))
        }.getOrDefault(false)
        return if (ok) Result.Valid(hash) else Result.Invalid
    }
}
