package com.example.myapplication

import com.example.myapplication.sync.CircleCrypto
import com.example.myapplication.sync.CircleInvite
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class CircleCryptoTest {

    @Test
    fun encryptAndDecrypt_roundTripPreservesTurkishUtf8() {
        val key = CircleCrypto.generateSharedKeyBase64()
        val plain = """{"authorName":"Annem","systolic":125,"diastolic":82,"note":"Sabah ölçümü"}"""

        val cipher1 = CircleCrypto.encrypt(plain, key)
        val cipher2 = CircleCrypto.encrypt(plain, key)

        assertThat(cipher1).isNotEqualTo(cipher2)
        assertThat(CircleCrypto.decrypt(cipher1, key)).isEqualTo(plain)
        assertThat(CircleCrypto.decrypt(cipher2, key)).isEqualTo(plain)
    }

    @Test
    fun decryptWithWrongKey_throwsException() {
        val keyA = CircleCrypto.generateSharedKeyBase64()
        val keyB = CircleCrypto.generateSharedKeyBase64()
        val cipher = CircleCrypto.encrypt("secret measurement", keyA)

        assertThrows(Exception::class.java) {
            CircleCrypto.decrypt(cipher, keyB)
        }
    }

    @Test
    fun inviteUri_buildAndParseRoundTrip() {
        val invite = CircleInvite(
            circleId = CircleCrypto.generateCircleId(),
            circleName = "Bizim Aile",
            sharedKeyBase64 = CircleCrypto.generateSharedKeyBase64(),
            relays = listOf("wss://relay.damus.io", "wss://nos.lol")
        )

        val uri = CircleCrypto.buildInviteUri(invite)
        val parsed = CircleCrypto.parseInviteUri(uri)

        assertThat(parsed).isNotNull()
        assertThat(parsed!!.circleId).isEqualTo(invite.circleId)
        assertThat(parsed.circleName).isEqualTo("Bizim Aile")
        assertThat(parsed.sharedKeyBase64).isEqualTo(invite.sharedKeyBase64)
        assertThat(parsed.relays).containsExactly("wss://relay.damus.io", "wss://nos.lol").inOrder()
    }

    @Test
    fun parseInviteUri_invalidQr_returnsNull() {
        assertThat(CircleCrypto.parseInviteUri("https://example.com")).isNull()
        assertThat(CircleCrypto.parseInviteUri("saglik://join?v=1&id=short&k=bad")).isNull()
    }
}
