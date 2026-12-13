package app.nocturne.data

import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateSigningTest {
    private val version = "9.9.9"
    private val hash = "ab".repeat(32)

    // a throwaway key made for this test run
    private val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val publicKey = Base64.encode(keys.public.encoded.takeLast(32).toByteArray())

    private fun sign(version: String, hash: String): String {
        val sig = Signature.getInstance("Ed25519").run {
            initSign(keys.private)
            update(UpdateSigning.message(version, hash))
            sign()
        }
        return "$hash ${Base64.encode(sig)}\n"
    }

    @Test
    fun validSignatureGivesTheHash() {
        assertEquals(UpdateSigning.Result.Valid(hash), UpdateSigning.check(sign(version, hash), version, publicKey))
    }

    @Test
    fun tamperedSignaturesAreRejected() {
        val good = sign(version, hash)
        // another file's hash under the same signature
        val otherHash = good.replaceFirst(hash, "cd".repeat(32))
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check(otherHash, version, publicKey))
        // an old release's file passed off as a newer version
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check(good, "10.0.0", publicKey))
        // a flipped bit in the signature
        val raw = Base64.decode(good.trim().substringAfter(' ')).also { it[5] = (it[5].toInt() xor 1).toByte() }
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check("$hash ${Base64.encode(raw)}", version, publicKey))
        // signed with some other key
        val stranger = Base64.encode(KeyPairGenerator.getInstance("Ed25519").generateKeyPair().public.encoded.takeLast(32).toByteArray())
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check(good, version, stranger))
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check("garbage", version, publicKey))
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check("$hash not-base64!", version, publicKey))
    }

    @Test
    fun missingSignatureIsRejected() {
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check(null, version, publicKey))
        assertEquals(UpdateSigning.Result.Invalid, UpdateSigning.check("", version, publicKey))
    }

    @Test
    fun noBuiltInKeyMeansNoCheck() {
        assertEquals(UpdateSigning.Result.Unchecked, UpdateSigning.check(null, version, ""))
        assertEquals(UpdateSigning.Result.Unchecked, UpdateSigning.check("garbage", version, ""))
        // shipping state until the owner sets a key
        assertEquals(UPDATE_PUBLIC_KEY.isNotBlank(), UpdateSigning.required)
    }

    @Test
    fun signatureFromTheCiScriptVerifies() {
        // packaging/sign_update.py sign 9.9.9 <file containing "hello update">, with the test seed bytes 0..31
        val testPublicKey = "A6EHv/POEL4dcN0Y50vAmWfk1jCbpQ1fHdyGZBJVMbg="
        val sig = "ed70ed98d448ff57ee2b137e52bfcc54729095de8dd049f8432c1bbc06581687 " +
            "SpDS7sinVjerG/c6XfGzdGWNvGTINPIEtWNWANexOOPoXwmJnfKTy/kEN7IWQZ5EhhXgIPtU5+PWE87NJlnTAw==\n"
        val result = UpdateSigning.check(sig, "9.9.9", testPublicKey)
        assertEquals(UpdateSigning.Result.Valid("ed70ed98d448ff57ee2b137e52bfcc54729095de8dd049f8432c1bbc06581687"), result)
        val file = File.createTempFile("nocturne-sig", ".bin").apply { writeText("hello update"); deleteOnExit() }
        checkSignedHash(file, (result as UpdateSigning.Result.Valid).sha256)
    }

    @Test
    fun androidVerifierAgreesWithTheJdk() {
        // RFC 8032, test 1
        val pk = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
        val sig = hex("e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b")
        assertTrue(BcEd25519.verify(pk, ByteArray(0), sig))
        assertTrue(ed25519Verify(pk, ByteArray(0), sig))
        assertFalse(BcEd25519.verify(pk, byteArrayOf(1), sig))
        assertFalse(ed25519Verify(pk, byteArrayOf(1), sig))
        assertFalse(BcEd25519.verify(pk.copyOf(31), ByteArray(0), sig))
        assertFalse(ed25519Verify(pk, ByteArray(0), sig.copyOf(63)))

        val msg = UpdateSigning.message(version, hash)
        val good = Base64.decode(sign(version, hash).trim().substringAfter(' '))
        val raw = Base64.decode(publicKey)
        assertTrue(BcEd25519.verify(raw, msg, good))
        assertFalse(BcEd25519.verify(raw, UpdateSigning.message("1.0", hash), good))
    }

    @Test
    fun downloadMustMatchTheSignedHash() {
        val file = File.createTempFile("nocturne-sig", ".bin").apply { writeText("hello update"); deleteOnExit() }
        checkSignedHash(file, null) // signatures off: anything goes
        assertTrue(file.exists())
        assertFailsWith<UpdateSignatureException> { checkSignedHash(file, hash) }
        assertFalse(file.exists(), "a file that fails the check is deleted")
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
