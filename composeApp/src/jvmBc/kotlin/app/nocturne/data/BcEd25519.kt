package app.nocturne.data

import org.bouncycastle.math.ec.rfc8032.Ed25519

// Android's own crypto only has Ed25519 from API 33, so BouncyCastle does it there.
// Also compiled into desktopTest so this exact code is tested.
internal object BcEd25519 {
    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != Ed25519.PUBLIC_KEY_SIZE || signature.size != Ed25519.SIGNATURE_SIZE) return false
        return runCatching { Ed25519.verify(signature, 0, publicKey, 0, message, 0, message.size) }.getOrDefault(false)
    }
}
