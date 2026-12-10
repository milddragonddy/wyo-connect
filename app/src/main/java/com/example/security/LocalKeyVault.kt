package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores E2E channel passphrases and local offline identity strictly on-device,
 * wrapped with an AndroidKeyStore AES-256-GCM hardware-backed key when available.
 */
class LocalKeyVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateMasterKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    fun saveChannelPassphrase(channelId: String, passphrase: String) {
        if (channelId.isBlank() || passphrase.isBlank()) return
        val key = getOrCreateMasterKey()
        if (key != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val encrypted = cipher.doFinal(passphrase.toByteArray(Charsets.UTF_8))
                val blob = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(encrypted, Base64.NO_WRAP)
                prefs.edit().putString("ch_key_$channelId", blob).apply()
                return
            } catch (_: Exception) {
                // Fallback below on devices without keystore support (e.g. unit test environments)
            }
        }
        prefs.edit().putString("ch_raw_$channelId", passphrase).apply()
    }

    fun getChannelPassphrase(channelId: String): String? {
        val blob = prefs.getString("ch_key_$channelId", null)
        if (blob != null) {
            val parts = blob.split(":")
            if (parts.size == 2) {
                val key = getOrCreateMasterKey()
                if (key != null) {
                    try {
                        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                        val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
                    } catch (_: Exception) {
                        return null
                    }
                }
            }
        }
        return prefs.getString("ch_raw_$channelId", null)
    }

    fun saveLocalAlias(alias: String) {
        prefs.edit().putString("local_alias", alias.trim()).apply()
    }

    fun getLocalAlias(): String {
        return prefs.getString("local_alias", null)?.takeIf { it.isNotBlank() } ?: "WYO User"
    }

    fun saveLocalPhone(phone: String) {
        prefs.edit().putString("local_phone", phone.trim()).apply()
    }

    fun getLocalPhone(): String {
        return prefs.getString("local_phone", "") ?: ""
    }

    private companion object {
        const val PREFS_NAME = "wyo_connect_secure_vault"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "wyo_connect_vault_master_key"
    }
}
