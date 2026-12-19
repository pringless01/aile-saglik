package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.sync.CircleCrypto
import io.github.pringless01.ailesaglik.sync.CircleInvite
import io.github.pringless01.ailesaglik.sync.NoOpSecretProtector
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

    @Test
    fun isValidPublicWssRelay_rejectsCleartextAndPrivateHosts() {
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://relay.damus.io")).isTrue()
        assertThat(CircleCrypto.isValidPublicWssRelay("ws://relay.example.com")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://127.0.0.1")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://localhost")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://192.168.1.10")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://10.0.0.5")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://172.16.0.1")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://169.254.1.1")).isFalse()
        assertThat(CircleCrypto.isValidPublicWssRelay("wss://intranet")).isFalse()
    }

    @Test
    fun parseInviteUri_filtersInvalidRelaysAndCapsAtMaxRelays() {
        val relays = listOf(
            "ws://insecure.example.com",
            "wss://127.0.0.1",
            "wss://localhost",
            "wss://192.168.1.10",
            "wss://r1.example.com",
            "wss://r2.example.com",
            "wss://r3.example.com",
            "wss://r4.example.com",
            "wss://r5.example.com",
            "wss://r6.example.com",
            "wss://r7.example.com"
        )
        val invite = CircleInvite(
            circleId = CircleCrypto.generateCircleId(),
            circleName = "A".repeat(120),
            sharedKeyBase64 = CircleCrypto.generateSharedKeyBase64(),
            relays = relays
        )
        val parsed = CircleCrypto.parseInviteUri(CircleCrypto.buildInviteUri(invite))!!

        assertThat(parsed.relays).hasSize(CircleCrypto.MAX_RELAYS)
        assertThat(parsed.relays).containsExactly(
            "wss://r1.example.com",
            "wss://r2.example.com",
            "wss://r3.example.com",
            "wss://r4.example.com",
            "wss://r5.example.com",
            "wss://r6.example.com"
        ).inOrder()
        assertThat(parsed.circleName).hasLength(CircleCrypto.MAX_CIRCLE_NAME_LENGTH)
    }

    @Test
    fun parseInviteUri_allInvalidRelays_fallsBackToDefaults() {
        val invite = CircleInvite(
            circleId = CircleCrypto.generateCircleId(),
            circleName = "Test",
            sharedKeyBase64 = CircleCrypto.generateSharedKeyBase64(),
            relays = listOf("ws://bad.example.com", "wss://127.0.0.1")
        )
        val parsed = CircleCrypto.parseInviteUri(CircleCrypto.buildInviteUri(invite))!!

        assertThat(parsed.relays).isEqualTo(FamilyCircleEntity.DEFAULT_NOSTR_RELAYS)
    }

    @Test
    fun noOpSecretProtector_preservesPlaintext() {
        val sample = "0123456789abcdef"
        assertThat(NoOpSecretProtector.protect(sample)).isEqualTo(sample)
        assertThat(NoOpSecretProtector.unprotect(sample)).isEqualTo(sample)
    }
}
