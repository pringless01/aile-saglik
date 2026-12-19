package io.github.pringless01.ailesaglik.sync

import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class CircleInvite(
    val circleId: String,
    val circleName: String,
    val sharedKeyBase64: String,
    val relays: List<String>
)

@OptIn(ExperimentalEncodingApi::class)
object CircleCrypto {

    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val INVITE_SCHEME_PREFIX = "saglik://join?"
    const val MAX_RELAYS = 6
    const val MAX_CIRCLE_NAME_LENGTH = 64

    private val PRIVATE_172_REGEX = Regex("""^172\.(1[6-9]|2\d|3[0-1])\.""")

    fun isValidPublicWssRelay(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("wss://", ignoreCase = true)) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (!uri.scheme.equals("wss", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        if (!host.contains('.')) return false
        if (host == "localhost" ||
            host == "::1" ||
            host.startsWith("127.") ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            PRIVATE_172_REGEX.containsMatchIn(host)
        ) {
            return false
        }
        return true
    }

    private val secureRandom = SecureRandom()

    fun generateCircleId(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.toHexString()
    }

    fun generateSharedKeyBase64(): String {
        val keyBytes = ByteArray(32)
        secureRandom.nextBytes(keyBytes)
        return Base64.UrlSafe.encode(keyBytes)
    }

    fun circleTopicTag(circleId: String): String {
        val hash = sha256Hex("aile-saglik-v1:$circleId")
        return "as1-${hash.take(24)}"
    }

    fun encrypt(plainText: String, sharedKeyBase64: String): String {
        val keyBytes = decodeKey(sharedKeyBase64)
        val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        )
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return Base64.Default.encode(combined)
    }

    fun decrypt(cipherTextBase64: String, sharedKeyBase64: String): String {
        val keyBytes = decodeKey(sharedKeyBase64)
        val combined = Base64.Default.decode(cipherTextBase64.trim())
        require(combined.size > GCM_IV_LENGTH_BYTES) { "Invalid encrypted payload" }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        )
        val plainBytes = cipher.doFinal(cipherBytes)
        return plainBytes.toString(Charsets.UTF_8)
    }

    fun buildInviteUri(invite: CircleInvite): String {
        val encodedName = URLEncoder.encode(invite.circleName, "UTF-8")
        val relaysCsv = invite.relays.joinToString(",")
        val encodedRelays = URLEncoder.encode(relaysCsv, "UTF-8")
        return "${INVITE_SCHEME_PREFIX}v=1&id=${invite.circleId}&k=${invite.sharedKeyBase64}&n=$encodedName&r=$encodedRelays"
    }

    fun parseInviteUri(raw: String): CircleInvite? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(INVITE_SCHEME_PREFIX)) return null
        val query = trimmed.removePrefix(INVITE_SCHEME_PREFIX)
        val params = query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = pair.substring(0, idx)
            val value = pair.substring(idx + 1)
            key to value
        }.toMap()

        val id = params["id"]?.takeIf { it.length >= 16 } ?: return null
        val key = params["k"]?.takeIf { runCatching { decodeKey(it).size == 32 }.getOrDefault(false) }
            ?: return null
        val name = params["n"]?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.take(MAX_CIRCLE_NAME_LENGTH)
            ?: "Ailem"
        val relays = params["r"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { isValidPublicWssRelay(it) }
            ?.distinct()
            ?.take(MAX_RELAYS)
            ?.ifEmpty { FamilyCircleEntity.DEFAULT_NOSTR_RELAYS }
            ?: FamilyCircleEntity.DEFAULT_NOSTR_RELAYS

        return CircleInvite(
            circleId = id,
            circleName = name,
            sharedKeyBase64 = key,
            relays = relays
        )
    }

    private fun decodeKey(sharedKeyBase64: String): ByteArray {
        val trimmed = sharedKeyBase64.trim()
        val decoded = runCatching { Base64.UrlSafe.decode(trimmed) }
            .getOrElse { Base64.Default.decode(trimmed) }
        require(decoded.size == 32) { "Expected 256-bit AES key, got ${decoded.size * 8} bits" }
        return decoded
    }

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun sha256Hex(input: String): String =
        sha256(input.toByteArray(Charsets.UTF_8)).toHexString()
}

fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }

fun String.hexToByteArray(): ByteArray {
    val clean = trim()
    require(clean.length % 2 == 0) { "Hex string must have even length" }
    return ByteArray(clean.length / 2) { i ->
        clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}
