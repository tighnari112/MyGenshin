package com.mygenshin.core.database.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.mygenshin.core.model.MiyousheCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts Miyoushe credentials locally using Android Keystore AES-256-GCM.
 * No plaintext Cookie / SToken / LToken is ever written to disk.
 */
class SecureCredentialStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun saveCredentials(accountId: String, credentials: MiyousheCredentials) =
        withContext(Dispatchers.IO) {
            val plaintext = json.encodeToString(credentials).toByteArray(Charsets.UTF_8)
            val encrypted = encrypt(plaintext)
            prefs.edit().putString(keyFor(accountId), encrypted).apply()
        }

    suspend fun loadCredentials(accountId: String): MiyousheCredentials? =
        withContext(Dispatchers.IO) {
            val encoded = prefs.getString(keyFor(accountId), null) ?: return@withContext null
            runCatching {
                val decrypted = decrypt(encoded)
                json.decodeFromString<MiyousheCredentials>(decrypted.toString(Charsets.UTF_8))
            }.getOrNull()
        }

    suspend fun deleteCredentials(accountId: String) = withContext(Dispatchers.IO) {
        prefs.edit().remove(keyFor(accountId)).apply()
    }

    suspend fun saveAiApiKey(configId: String, apiKey: String) = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            prefs.edit().remove(aiKeyFor(configId)).apply()
        } else {
            val encrypted = encrypt(apiKey.toByteArray(Charsets.UTF_8))
            prefs.edit().putString(aiKeyFor(configId), encrypted).apply()
        }
    }

    suspend fun loadAiApiKey(configId: String): String? = withContext(Dispatchers.IO) {
        val encoded = prefs.getString(aiKeyFor(configId), null) ?: return@withContext null
        runCatching { decrypt(encoded).toString(Charsets.UTF_8) }.getOrNull()
    }

    suspend fun deleteAiApiKey(configId: String) = withContext(Dispatchers.IO) {
        prefs.edit().remove(aiKeyFor(configId)).apply()
    }

    private fun keyFor(accountId: String): String = "cred_$accountId"
    private fun aiKeyFor(configId: String): String = "ai_key_$configId"

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): ByteArray {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivSize = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivSize)
        val ciphertext = combined.copyOfRange(1 + ivSize, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "mygenshin_miyoushe_credentials_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "mygenshin_secure_creds"
    }
}
