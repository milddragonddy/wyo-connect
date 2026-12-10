package com.example.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val ciphertextBase64: String,
    val ivBase64: String
)

object CryptoEngine {
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PBKDF2_ITERATIONS = 10_000
    private val DOMAIN_SALT = "WYO_CONNECT_E2E_V1".toByteArray(Charsets.UTF_8)
    private val secureRandom = SecureRandom()

    fun normalizePhone(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\s\\-().]"), "")
        if (cleaned.isBlank()) return ""
        return when {
            cleaned.startsWith("+") -> cleaned
            cleaned.startsWith("09") && cleaned.length >= 8 -> "+959" + cleaned.drop(2)
            cleaned.startsWith("959") -> "+$cleaned"
            else -> cleaned
        }
    }

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun phoneLookupHash(rawPhone: String): String? {
        val normalized = normalizePhone(rawPhone)
        if (normalized.length < 6) return null
        return sha256Hex("phone:$normalized")
    }

    fun emailLookupHash(rawEmail: String): String? {
        val normalized = normalizeEmail(rawEmail)
        if (!normalized.contains("@")) return null
        return sha256Hex("email:$normalized")
    }

    fun deriveChannelFingerprint(passphrase: String): String {
        val trimmed = passphrase.trim()
        if (trimmed.isEmpty()) return "OPEN-NO-KEY"
        return sha256Hex("wyo-fp:$trimmed").take(16).uppercase()
    }

    private fun deriveAesKey(passphrase: String): SecretKeySpec {
        val spec = PBEKeySpec(
            passphrase.trim().toCharArray(),
            DOMAIN_SALT,
            PBKDF2_ITERATIONS,
            KEY_LENGTH_BITS
        )
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encryptAesGcm(plaintext: String, passphrase: String): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, deriveAesKey(passphrase), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ciphertextBase64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decryptAesGcm(ciphertextBase64: String, ivBase64: String, passphrase: String): String? {
        if (passphrase.isBlank()) return null
        return try {
            val cipherBytes = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, deriveAesKey(passphrase), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
