package com.mygenshin.core.database.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.mygenshin.core.model.AiUrlOrigin
import com.mygenshin.core.model.MiyousheCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface AiKeyStore {
    fun bindAiConfigLookup(lookup: suspend (String) -> String?)
    suspend fun saveAiApiKey(configId: String, apiKey: String, origin: AiUrlOrigin)
    suspend fun loadAiApiKey(configId: String, baseUrl: String? = null): String?
    suspend fun deleteAiApiKey(configId: String)
}

/**
 * Encrypts Miyoushe credentials locally using Android Keystore AES-256-GCM.
 * No plaintext Cookie / SToken / LToken is ever written to disk.
 */
class SecureCredentialStore(context: Context) : AiKeyStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyLock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun saveCredentials(accountId: String, credentials: MiyousheCredentials) =
        withContext(Dispatchers.IO) {
            synchronized(prefs) {
                val plaintext = json.encodeToString(credentials).toByteArray(Charsets.UTF_8)
                val encrypted = encrypt(plaintext)
                check(prefs.edit().putString(keyFor(accountId), encrypted).commit()) {
                    "无法保存米游社凭证"
                }
            }
        }

    suspend fun loadCredentials(accountId: String): MiyousheCredentials? =
        withContext(Dispatchers.IO) {
            synchronized(prefs) {
                val encoded = prefs.getString(keyFor(accountId), null) ?: return@synchronized null
                runCatching {
                    val decrypted = decrypt(encoded)
                    json.decodeFromString<MiyousheCredentials>(decrypted.toString(Charsets.UTF_8))
                }.getOrNull()
            }
        }

    suspend fun deleteCredentials(accountId: String) = withContext(Dispatchers.IO) {
        synchronized(prefs) {
            check(prefs.edit().remove(keyFor(accountId)).commit()) { "无法删除米游社凭证" }
        }
    }

    @Serializable
    private data class BoundKey(val configId: String, val origin: String, val key: String)

    // The old chat caller only knows the config ID. Require a persisted URL even for that caller.
    @Volatile
    private var persistedUrl: suspend (String) -> String? = { null }

    // A caller holding only an ID could still have the URL from before a concurrent edit.
    // Once rebound, require the caller's URL snapshot for the rest of this process.
    private val reboundIds = mutableSetOf<String>()

    override fun bindAiConfigLookup(lookup: suspend (String) -> String?) {
        persistedUrl = lookup
    }

    override suspend fun saveAiApiKey(configId: String, apiKey: String, origin: AiUrlOrigin) =
        withContext(Dispatchers.IO) {
            val previous = persistedUrl(configId)
            synchronized(prefs) {
                if (previous != null && AiUrlOrigin.parse(previous) != origin) reboundIds += configId
                writeKey(configId, apiKey, origin)
            }
        }

    private fun writeKey(configId: String, apiKey: String, origin: AiUrlOrigin) {
        val edit = prefs.edit().remove(aiKeyFor(configId))
        if (apiKey.isBlank()) {
            edit.remove(boundKeyFor(configId))
        } else {
            val payload = json.encodeToString(BoundKey(configId, origin.toString(), apiKey))
            edit.putString(boundKeyFor(configId), encrypt(payload.toByteArray()))
        }
        check(edit.commit()) { "无法保存 API Key" }
    }

    override suspend fun loadAiApiKey(configId: String, baseUrl: String?): String? {
        val origin = persistedUrl(configId)?.let(AiUrlOrigin::parse) ?: return null
        if (baseUrl != null && AiUrlOrigin.parse(baseUrl) != origin) return null
        return withContext(Dispatchers.IO) {
            synchronized(prefs) {
                if (baseUrl == null && configId in reboundIds) return@synchronized null
                val bound = prefs.getString(boundKeyFor(configId), null)
                if (bound != null) {
                    val record = runCatching {
                        json.decodeFromString<BoundKey>(decrypt(bound).decodeToString())
                    }.getOrNull()
                    return@synchronized record?.takeIf {
                        it.configId == configId && it.origin == origin.toString()
                    }?.key
                }
                // A legacy key may only be migrated to the URL already in Room.
                val old = prefs.getString(aiKeyFor(configId), null) ?: return@synchronized null
                val key = runCatching { decrypt(old).decodeToString() }.getOrNull() ?: return@synchronized null
                writeKey(configId, key, origin)
                key
            }
        }
    }

    override suspend fun deleteAiApiKey(configId: String) = withContext(Dispatchers.IO) {
        synchronized(prefs) {
            reboundIds += configId
            check(prefs.edit().remove(aiKeyFor(configId)).remove(boundKeyFor(configId)).commit())
        }
    }

    private fun boundKeyFor(configId: String): String = "ai_bound_key_$configId"
    private fun keyFor(accountId: String): String = "cred_$accountId"
    private fun aiKeyFor(configId: String): String = "ai_key_$configId"

    private fun getOrCreateSecretKey(): SecretKey = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return@synchronized existing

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
        generator.generateKey()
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
        require(combined.size > 2) { "Corrupted encrypted payload" }
        val ivSize = combined[0].toInt() and 0xFF
        require(ivSize in 12..16 && combined.size > 1 + ivSize) { "Invalid GCM IV size: $ivSize" }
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
