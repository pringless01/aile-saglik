package io.github.pringless01.ailesaglik.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

interface SecretProtector {
    fun protect(plainText: String): String
    fun unprotect(storedText: String): String
}

object NoOpSecretProtector : SecretProtector {
    override fun protect(plainText: String): String = plainText
    override fun unprotect(storedText: String): String = storedText
}

@OptIn(ExperimentalEncodingApi::class)
class AndroidKeystoreSecretProtector(
    private val keyAlias: String = "aile_saglik_master_v1"
) : SecretProtector {

    override fun protect(plainText: String): String {
        if (plainText.isBlank() || plainText.startsWith(PREFIX)) return plainText
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            PREFIX + Base64.encode(combined)
        }.onFailure { err ->
            Log.w(TAG, "Failed to protect secret with Keystore: ${err.message}")
        }.getOrElse { plainText }
    }

    override fun unprotect(storedText: String): String {
        if (storedText.isBlank()) return ""
        if (!storedText.startsWith(PREFIX)) return storedText
        return runCatching {
            val encoded = storedText.removePrefix(PREFIX)
            val combined = Base64.decode(encoded)
            require(combined.size > 1) { "Corrupt protected secret" }
            val ivLen = combined[0].toInt() and 0xFF
            require(ivLen in 12..16 && combined.size > 1 + ivLen) { "Invalid IV length" }
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(cipherBytes).toString(Charsets.UTF_8)
        }.onFailure { err ->
            Log.w(TAG, "Failed to unprotect secret from Keystore (key invalidated?): ${err.message}")
        }.getOrDefault("")
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val TAG = "SecretProtector"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFIX = "aks1:"
    }
}
