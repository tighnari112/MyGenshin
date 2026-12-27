package com.mygenshin.core.network

import java.security.MessageDigest
import kotlin.random.Random

/**
 * CN Miyoushe Dynamic Secret (DS1 / DS2) signer aligned with UIGF-org/mihoyo-api-collect.
 */
object MiyousheDsSigner {

    const val APP_VERSION = "2.119.2"
    const val SIGN_APP_VERSION = "2.71.1"
    const val SDK_VERSION = "2.44.0"
    const val CLIENT_TYPE_ANDROID = "2"
    const val CLIENT_TYPE_WEB = "5"
    const val BBS_APP_ID = "bll8iq97cem8"

    // Standard 4X salt used by api-takumi-record.mihoyo.com game_record endpoints (client_type=5)
    const val SALT_4X = "xV8v4Qu54lUKrEYFZkJhB8cuOh9Asafs"

    // Standard 6X salt used for Android app auth/bbs endpoints
    const val SALT_6X = "t0qEgfub6cvueAPgR5m9aQWWVciEer7v"

    // LK2 salt paired with SIGN_APP_VERSION (2.71.1) for CN Miyoushe /event/luna/sign DS1 header
    const val SALT_LK2 = "EJncUPGnOHajenjLhBOsdpwEMZmiCmQX"

    // Passport PROD salt used for passport-api ma-cn-session exchange endpoints
    const val SALT_PROD = "JwYDpKvLj6MrMqqYU6jTKF17KNO2PXoS"

    internal const val SALT_GACHA = "bc36a13efaf2ac7260ae2e9c96b9c033"
    internal const val SALT_ROLES = "887a728ba088de91856eaf79299cd017"

    internal fun bindingDs(salt: String): String = createDs1(
        salt = salt,
        randomStr = buildString {
            repeat(6) { append("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".random()) }
        },
    )

    private const val DS1_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    /**
     * Generates DS1 header value (`t,r,md5`) used by CN Miyoushe `/event/luna/sign` endpoints.
     */
    fun createDs1(
        salt: String = SALT_LK2,
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
        randomStr: String = buildString(6) {
            repeat(6) { append(DS1_ALPHABET[Random.nextInt(DS1_ALPHABET.length)]) }
        },
    ): String {
        val payload = "salt=$salt&t=$timestampSeconds&r=$randomStr"
        val hash = md5Hex(payload)
        return "$timestampSeconds,$randomStr,$hash"
    }

    /**
     * Generates DS2 header value (`t,r,md5`) for game_record endpoints.
     * Query string parameters are automatically sorted lexicographically by key.
     */
    fun createDs2(
        body: String = "",
        queryParams: Map<String, String> = emptyMap(),
        salt: String = SALT_4X,
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
        randomInt: Int = Random.nextInt(100_001, 200_000),
    ): String {
        val sortedQuery = queryParams.entries
            .sortedBy { it.key }
            .joinToString("&") { "${it.key}=${it.value}" }
        val payload = "salt=$salt&t=$timestampSeconds&r=$randomInt&b=$body&q=$sortedQuery"
        val hash = md5Hex(payload)
        return "$timestampSeconds,$randomInt,$hash"
    }

    internal fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val i = b.toInt() and 0xFF
                if (i < 16) append('0')
                append(i.toString(16))
            }
        }
    }
}
