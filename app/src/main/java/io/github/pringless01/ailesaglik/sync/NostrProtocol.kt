package io.github.pringless01.ailesaglik.sync

import fr.acinq.secp256k1.Secp256k1
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.SecureRandom

@Serializable
data class NostrEvent(
    val id: String,
    val pubkey: String,
    @SerialName("created_at") val createdAt: Long,
    val kind: Int,
    val tags: List<List<String>>,
    val content: String,
    val sig: String
)

sealed interface RelayMessage {
    data class EventMsg(val subscriptionId: String, val event: NostrEvent) : RelayMessage
    data class OkMsg(val eventId: String, val accepted: Boolean, val message: String) : RelayMessage
    data class EoseMsg(val subscriptionId: String) : RelayMessage
    data class NoticeMsg(val message: String) : RelayMessage
    data object UnknownMsg : RelayMessage
}

/**
 * Minimal NIP-01 / NIP-78 Nostr protocol implementation using secp256k1 BIP-340 Schnorr signatures.
 * Runs identically on Android and JVM unit tests.
 */
object NostrProtocol {

    const val KIND_APP_DATA = 30078

    private val secureRandom = SecureRandom()
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun generateKeyPair(): Pair<String, String> {
        val privBytes = ByteArray(32)
        do {
            secureRandom.nextBytes(privBytes)
        } while (!Secp256k1.secKeyVerify(privBytes))

        val uncompressedPub = Secp256k1.pubkeyCreate(privBytes)
        // BIP-340 x-only public key is the 32-byte X coordinate (bytes 1..32 of uncompressed pubkey)
        val xOnlyPub = uncompressedPub.copyOfRange(1, 33)
        return privBytes.toHexString() to xOnlyPub.toHexString()
    }

    fun createSignedEvent(
        privateKeyHex: String,
        publicKeyHex: String,
        kind: Int = KIND_APP_DATA,
        tags: List<List<String>>,
        content: String,
        createdAtSec: Long = System.currentTimeMillis() / 1000L
    ): NostrEvent {
        val serializedForId = serializeCanonicalForId(
            pubkey = publicKeyHex,
            createdAt = createdAtSec,
            kind = kind,
            tags = tags,
            content = content
        )
        val idBytes = CircleCrypto.sha256(serializedForId.toByteArray(Charsets.UTF_8))
        val privBytes = privateKeyHex.hexToByteArray()
        val auxRand = ByteArray(32).also { secureRandom.nextBytes(it) }
        val sigBytes = Secp256k1.signSchnorr(idBytes, privBytes, auxRand)

        return NostrEvent(
            id = idBytes.toHexString(),
            pubkey = publicKeyHex,
            createdAt = createdAtSec,
            kind = kind,
            tags = tags,
            content = content,
            sig = sigBytes.toHexString()
        )
    }

    fun verifyEvent(event: NostrEvent): Boolean {
        return runCatching {
            val serializedForId = serializeCanonicalForId(
                pubkey = event.pubkey,
                createdAt = event.createdAt,
                kind = event.kind,
                tags = event.tags,
                content = event.content
            )
            val expectedIdBytes = CircleCrypto.sha256(serializedForId.toByteArray(Charsets.UTF_8))
            if (expectedIdBytes.toHexString() != event.id.lowercase()) {
                return false
            }
            val sigBytes = event.sig.hexToByteArray()
            val pubBytes = event.pubkey.hexToByteArray()
            if (sigBytes.size != 64 || pubBytes.size != 32) return false
            Secp256k1.verifySchnorr(sigBytes, expectedIdBytes, pubBytes)
        }.getOrDefault(false)
    }

    fun buildEventMessage(event: NostrEvent): String {
        val array = buildJsonArray {
            add(JsonPrimitive("EVENT"))
            add(json.encodeToJsonElement(NostrEvent.serializer(), event))
        }
        return json.encodeToString(JsonArray.serializer(), array)
    }

    fun buildSubscribeMessage(
        subscriptionId: String,
        topicTag: String,
        sinceEpochSec: Long? = null,
        limit: Int = 200
    ): String = buildSubscribeMessage(
        subscriptionId = subscriptionId,
        topicTags = listOf(topicTag),
        sinceEpochSec = sinceEpochSec,
        limit = limit
    )

    fun buildSubscribeMessage(
        subscriptionId: String,
        topicTags: List<String>,
        sinceEpochSec: Long? = null,
        limit: Int = 300
    ): String {
        val cleanTopics = topicTags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val filter = buildJsonObject {
            put("kinds", buildJsonArray { add(JsonPrimitive(KIND_APP_DATA)) })
            put("#t", buildJsonArray { cleanTopics.forEach { add(JsonPrimitive(it)) } })
            if (sinceEpochSec != null && sinceEpochSec > 0L) {
                put("since", sinceEpochSec)
            }
            put("limit", limit)
        }
        val array = buildJsonArray {
            add(JsonPrimitive("REQ"))
            add(JsonPrimitive(subscriptionId))
            add(filter)
        }
        return json.encodeToString(JsonArray.serializer(), array)
    }

    fun buildCloseMessage(subscriptionId: String): String {
        val array = buildJsonArray {
            add(JsonPrimitive("CLOSE"))
            add(JsonPrimitive(subscriptionId))
        }
        return json.encodeToString(JsonArray.serializer(), array)
    }

    fun parseRelayMessage(rawText: String): RelayMessage {
        return runCatching {
            val arr = json.parseToJsonElement(rawText).jsonArray
            if (arr.isEmpty()) return RelayMessage.UnknownMsg
            when (arr[0].jsonPrimitive.contentOrNull) {
                "EVENT" -> {
                    if (arr.size < 3) return RelayMessage.UnknownMsg
                    val subId = arr[1].jsonPrimitive.content
                    val event = json.decodeFromJsonElement<NostrEvent>(arr[2])
                    RelayMessage.EventMsg(subId, event)
                }
                "OK" -> {
                    if (arr.size < 3) return RelayMessage.UnknownMsg
                    val eventId = arr[1].jsonPrimitive.content
                    val accepted = arr[2].jsonPrimitive.booleanOrNull ?: false
                    val msg = arr.getOrNull(3)?.jsonPrimitive?.contentOrNull.orEmpty()
                    RelayMessage.OkMsg(eventId, accepted, msg)
                }
                "EOSE" -> {
                    if (arr.size < 2) return RelayMessage.UnknownMsg
                    RelayMessage.EoseMsg(arr[1].jsonPrimitive.content)
                }
                "NOTICE" -> {
                    val msg = arr.getOrNull(1)?.jsonPrimitive?.contentOrNull.orEmpty()
                    RelayMessage.NoticeMsg(msg)
                }
                else -> RelayMessage.UnknownMsg
            }
        }.getOrDefault(RelayMessage.UnknownMsg)
    }

    private fun serializeCanonicalForId(
        pubkey: String,
        createdAt: Long,
        kind: Int,
        tags: List<List<String>>,
        content: String
    ): String {
        val tagsArray = buildJsonArray {
            tags.forEach { tag ->
                add(buildJsonArray { tag.forEach { add(JsonPrimitive(it)) } })
            }
        }
        val canonical = buildJsonArray {
            add(JsonPrimitive(0))
            add(JsonPrimitive(pubkey))
            add(JsonPrimitive(createdAt))
            add(JsonPrimitive(kind))
            add(tagsArray)
            add(JsonPrimitive(content))
        }
        return json.encodeToString(JsonArray.serializer(), canonical)
    }
}
