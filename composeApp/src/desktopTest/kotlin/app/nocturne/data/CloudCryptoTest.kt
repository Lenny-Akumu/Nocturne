package app.nocturne.data

import kotlin.test.Test
import kotlin.test.assertEquals

class CloudCryptoTest {
    @Test
    fun pbkdf2MatchesRfc7914() {
        val out = Cloud.pbkdf2("passwd".encodeToByteArray(), "salt".encodeToByteArray(), 1)
        assertEquals("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc", out.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') })
    }
}
