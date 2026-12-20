package io.github.pringless01.ailesaglik.sync

import fr.acinq.secp256k1.Secp256k1
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.io.encoding.Base64

internal enum class RemoteInviteStatus { SENT, INVALID, EXPIRED, UNAVAILABLE }

internal class RemoteInviteException(val status: RemoteInviteStatus) : Exception()

@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
internal class RemoteCircleInvite {
    private val relays = FamilyCircleEntity.DEFAULT_NOSTR_RELAYS

    suspend fun offer(inviteUri: String, onCode: suspend (String) -> Unit): RemoteInviteStatus = coroutineScope {
        val sender = PairingKey.generate()
        val invitation = Code(now() + LIFETIME_SECONDS, sender.publicKey, CircleCrypto.generateSharedKeyBase64())
        val pool = NostrRelayPool()
        try {
            withTimeoutOrNull(LIFETIME_SECONDS * 1000) {
                val request = async(start = CoroutineStart.UNDISPATCHED) {
                    pool.incomingEvents.mapNotNull { incoming ->
                        val event = incoming.event
                        invitation.readRequest(event)?.let { event to it }
                    }.first()
                }
                pool.connectAndSubscribe(relays, invitation.requestTopic)
                onCode(invitation.encode())
                val (event, recipientKey) = request.await()
                if (now() >= invitation.expiresAt) return@withTimeoutOrNull RemoteInviteStatus.EXPIRED

                val response = sender.sign(
                    topic = responseTopic(event.id),
                    expiresAt = invitation.expiresAt,
                    content = CircleCrypto.encrypt(inviteUri, sender.agreeWith(recipientKey))
                )
                // Once a response is sent, stop listening even if the relay's acknowledgement is lost.
                if (pool.publishOneShot(response, relays)) RemoteInviteStatus.SENT
                else RemoteInviteStatus.UNAVAILABLE
            } ?: RemoteInviteStatus.EXPIRED
        } finally {
            pool.disconnect()
        }
    }

    suspend fun redeem(rawCode: String): CircleInvite = coroutineScope {
        val invitation = Code.parse(rawCode) ?: throw RemoteInviteException(RemoteInviteStatus.INVALID)
        val remainingMs = (invitation.expiresAt - now()) * 1000
        if (remainingMs <= 0) throw RemoteInviteException(RemoteInviteStatus.EXPIRED)

        val recipient = PairingKey.generate()
        val request = recipient.sign(
            topic = invitation.requestTopic,
            expiresAt = invitation.expiresAt,
            content = CircleCrypto.encrypt(recipient.publicKey, invitation.token)
        )
        val key = recipient.agreeWith(invitation.issuerKey)
        val topic = responseTopic(request.id)
        val pool = NostrRelayPool()
        try {
            val invite = withTimeoutOrNull(minOf(remainingMs, RESPONSE_TIMEOUT_MS)) {
                val response = async(start = CoroutineStart.UNDISPATCHED) {
                    pool.incomingEvents.mapNotNull { incoming ->
                        val event = incoming.event
                        if (event.pubkey != invitation.issuerKey.drop(2) || event.firstTagValue("t") != topic) {
                            return@mapNotNull null
                        }
                        runCatching {
                            CircleCrypto.parseInviteUri(CircleCrypto.decrypt(event.content, key))
                        }.getOrNull()
                    }.first()
                }
                pool.connectAndSubscribe(relays, topic)
                pool.publishOneShot(request, relays)
                response.await()
            }
            if (now() >= invitation.expiresAt) throw RemoteInviteException(RemoteInviteStatus.EXPIRED)
            invite ?: throw RemoteInviteException(RemoteInviteStatus.UNAVAILABLE)
        } finally {
            pool.disconnect()
        }
    }

    internal class Code(val expiresAt: Long, val issuerKey: String, val token: String) {
        val requestTopic: String
            get() = "as-invite-req-" + CircleCrypto.sha256Hex(token)

        fun encode(): String = "AS1.$expiresAt.$issuerKey.$token"

        fun readRequest(event: NostrEvent): String? {
            if (event.firstTagValue("t") != requestTopic) return null
            return runCatching {
                CircleCrypto.decrypt(event.content, token).takeIf {
                    PUBLIC_KEY.matches(it) && it.drop(2) == event.pubkey
                }
            }.getOrNull()
        }

        companion object {
            fun parse(raw: String, nowSeconds: Long = now()): Code? {
                val text = raw.trim()
                if (text.length > MAX_CODE_LENGTH) return null
                val parts = text.split('.')
                if (parts.size != 4 || parts[0] != "AS1") return null
                val expiresAt = parts[1].toLongOrNull()
                    ?.takeIf { it > 0 && it <= nowSeconds + LIFETIME_SECONDS + CLOCK_TOLERANCE_SECONDS }
                    ?: return null
                val issuer = parts[2].takeIf { PUBLIC_KEY.matches(it) } ?: return null
                val token = parts[3].takeIf { TOKEN.matches(it) } ?: return null
                return runCatching {
                    Secp256k1.pubkeyParse(issuer.hexToByteArray())
                    val bytes = Base64.UrlSafe.decode(token)
                    require(bytes.size == 32 && Base64.UrlSafe.encode(bytes) == token)
                    Code(expiresAt, issuer, token)
                }.getOrNull()
            }
        }
    }

    internal class PairingKey private constructor(private val privateKey: String, val publicKey: String) {
        fun agreeWith(peerKey: String): String = Base64.UrlSafe.encode(
            Secp256k1.ecdh(privateKey.hexToByteArray(), peerKey.hexToByteArray())
        )

        fun sign(topic: String, expiresAt: Long, content: String): NostrEvent =
            NostrProtocol.createSignedEvent(
                privateKeyHex = privateKey,
                publicKeyHex = publicKey.drop(2),
                tags = listOf(listOf("d", topic), listOf("t", topic), listOf("expiration", expiresAt.toString())),
                content = content
            )

        companion object {
            fun generate(): PairingKey {
                val (secret, _) = NostrProtocol.generateKeyPair()
                val publicKey = Secp256k1.pubKeyCompress(Secp256k1.pubkeyCreate(secret.hexToByteArray()))
                return PairingKey(secret, publicKey.toHexString())
            }
        }
    }

    companion object {
        const val MAX_CODE_LENGTH = 140
        private const val LIFETIME_SECONDS = 600L
        private const val CLOCK_TOLERANCE_SECONDS = 60L
        private const val RESPONSE_TIMEOUT_MS = 25_000L
        private val PUBLIC_KEY = Regex("0[23][0-9a-f]{64}")
        private val TOKEN = Regex("[A-Za-z0-9_-]{43}=")

        private fun now(): Long = System.currentTimeMillis() / 1000
        private fun responseTopic(requestId: String): String = "as-invite-res-$requestId"
    }
}

private fun NostrEvent.firstTagValue(name: String): String? =
    tags.firstOrNull { it.firstOrNull() == name }?.getOrNull(1)
