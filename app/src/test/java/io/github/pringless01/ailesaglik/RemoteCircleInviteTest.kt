package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.sync.CircleCrypto
import io.github.pringless01.ailesaglik.sync.CircleInvite
import io.github.pringless01.ailesaglik.sync.NostrProtocol
import io.github.pringless01.ailesaglik.sync.RemoteCircleInvite
import io.github.pringless01.ailesaglik.sync.RemoteCircleInvite.Code
import io.github.pringless01.ailesaglik.sync.RemoteCircleInvite.PairingKey
import io.github.pringless01.ailesaglik.sync.RemoteInviteException
import io.github.pringless01.ailesaglik.sync.RemoteInviteStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCircleInviteTest {
    private val sender = PairingKey.generate()
    private val recipient = PairingKey.generate()
    private val token = CircleCrypto.generateSharedKeyBase64()
    private val code = Code(expiresAt = 1_600L, sender.publicKey, token)

    @Test
    fun codeRoundTripsAndRejectsMalformedOrExcessivelyLongLivedCodes() {
        val encoded = code.encode()
        assertEquals(encoded, Code.parse("  $encoded\n", nowSeconds = 1_000L)?.encode())
        assertNull(Code.parse(encoded.replace("AS1", "AS2"), nowSeconds = 1_000L))
        assertNull(Code.parse(encoded.replace("1600", "3000"), nowSeconds = 1_000L))
        assertNull(Code.parse(encoded.dropLast(1), nowSeconds = 1_000L))
    }

    @Test
    fun expiredCodeIsRejectedBeforeContactingRelays() = runBlocking {
        val failure = runCatching { RemoteCircleInvite().redeem(code.encode()) }.exceptionOrNull()
        assertEquals(RemoteInviteStatus.EXPIRED, (failure as? RemoteInviteException)?.status)
    }

    @Test
    fun requestMustHaveTheMatchingTopicAndRecipientKey() {
        val content = CircleCrypto.encrypt(recipient.publicKey, token)
        val valid = recipient.sign(code.requestTopic, code.expiresAt, content)
        assertTrue(NostrProtocol.verifyEvent(valid))
        assertEquals(recipient.publicKey, code.readRequest(valid))
        assertNull(code.readRequest(sender.sign(code.requestTopic, code.expiresAt, content)))
        assertNull(code.readRequest(recipient.sign("wrong-topic", code.expiresAt, content)))
        assertNull(code.readRequest(recipient.sign(code.requestTopic, code.expiresAt, "bad ciphertext")))
    }

    @Test
    fun inviteCanBeOpenedOnlyWithThePairingKey() {
        val invite = CircleInvite(
            CircleCrypto.generateCircleId(),
            "Aile",
            CircleCrypto.generateSharedKeyBase64(),
            FamilyCircleEntity.DEFAULT_NOSTR_RELAYS
        )
        val senderKey = sender.agreeWith(recipient.publicKey)
        val recipientKey = recipient.agreeWith(sender.publicKey)
        val encrypted = CircleCrypto.encrypt(CircleCrypto.buildInviteUri(invite), senderKey)

        assertEquals(invite, CircleCrypto.parseInviteUri(CircleCrypto.decrypt(encrypted, recipientKey)))
        assertNotEquals(senderKey, sender.agreeWith(PairingKey.generate().publicKey))
        assertTrue(runCatching { CircleCrypto.decrypt(encrypted, token) }.isFailure)
    }
}
