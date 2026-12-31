package com.mygenshin.core.network

import com.mygenshin.core.model.AbyssFloorSummary
import com.mygenshin.core.model.BattleChronicle
import com.mygenshin.core.model.DailyNote
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.ExpeditionInfo
import com.mygenshin.core.model.GeetestChallenge
import com.mygenshin.core.model.GeetestValidation
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import com.mygenshin.core.model.OwnedArtifact
import com.mygenshin.core.model.OwnedArtifactSubStat
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.OwnedSkillLevel
import com.mygenshin.core.model.OwnedWeapon
import com.mygenshin.core.model.PassportRequest
import com.mygenshin.core.model.QrLoginPollResult
import com.mygenshin.core.model.QrLoginSession
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.SignInAward
import com.mygenshin.core.model.SignInResult
import com.mygenshin.core.model.SignInStatus
import com.mygenshin.core.model.SpiralAbyssRecord
import com.mygenshin.core.model.TravelerDiaryDetailPage
import com.mygenshin.core.model.TravelerDiaryDetailType
import com.mygenshin.core.model.TravelerDiaryRecord
import com.mygenshin.core.model.TravelerDiarySource
import com.mygenshin.core.model.TravelerDiarySummary
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WorldExplorationSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

data class MiyousheDeviceProfile(
    val model: String = "Pixel 8",
    val brand: String = "google",
    val manufacturer: String = "Google",
    val productName: String = "shiba",
    val hardware: String = "shiba",
    val board: String = "shiba",
    val osVersion: String = "15",
    val sdkVersion: String = "35",
    val display: String = "AP3A.240905.015",
)

interface MiyousheDeviceIdentityStore {
    suspend fun getOrCreateDeviceId(): String
    suspend fun getOrCreateDeviceSeed(): Pair<String, Long>
    suspend fun getCachedDeviceFp(): Pair<String, Long>
    suspend fun saveDeviceFp(fp: String, updatedAtMillis: Long)
    fun deviceProfile(): MiyousheDeviceProfile = MiyousheDeviceProfile()
}

class InMemoryDeviceIdentityStore : MiyousheDeviceIdentityStore {
    private var id: String = UUID.randomUUID().toString().lowercase()
    private val seed = UUID.randomUUID().toString() to System.currentTimeMillis()
    private var fp: String = ""
    private var updatedAt: Long = 0L

    override suspend fun getOrCreateDeviceId(): String = id
    override suspend fun getOrCreateDeviceSeed() = seed
    override suspend fun getCachedDeviceFp(): Pair<String, Long> = fp to updatedAt
    override suspend fun saveDeviceFp(fp: String, updatedAtMillis: Long) {
        this.fp = fp
        this.updatedAt = updatedAtMillis
    }
}

class MiyousheApiClient(
    httpClient: OkHttpClient = YattaApiClient.defaultOkHttpClient(),
    private val json: Json = YattaApiClient.defaultJson(),
    private val deviceIdentityStore: MiyousheDeviceIdentityStore = InMemoryDeviceIdentityStore(),
) {
    private val httpClient = httpClient.newBuilder().followRedirects(false).build()

    private data class PendingChallengeRecord(
        val challenge: String,
        val challengePath: String,
        val verifiedAtMillis: Long,
    )

    private val fpMutex = Mutex()
    private val signRewardsMutex = Mutex()
    private var cachedSignAwardsMonth: Int = -1
    private var cachedSignAwards: List<SignInAward> = emptyList()
    private val pendingChallenge = AtomicReference<PendingChallengeRecord?>(null)
    private val lastBlockedChallengePath = AtomicReference(URL_DAILY_NOTE)
    private val activeVerificationPath = AtomicReference(URL_DAILY_NOTE)

    suspend fun ensureDeviceIdentity(forceRefreshFp: Boolean = false): Pair<String, String> =
        withContext(Dispatchers.IO) {
            fpMutex.withLock {
                val deviceId = deviceIdentityStore.getOrCreateDeviceId()
                val (cachedFp, updatedAt) = deviceIdentityStore.getCachedDeviceFp()
                val validCachedFp = cachedFp.takeIf { MiyousheCookieParser.isValidDeviceFp(it) }.orEmpty()
                val now = System.currentTimeMillis()
                if (!forceRefreshFp && validCachedFp.isNotBlank() && now - updatedAt < DEVICE_FP_TTL_MS) {
                    return@withContext deviceId to validCachedFp
                }
                val seedFp = validCachedFp.ifBlank { deterministicSeedFp(deviceId) }
                val freshFp = runCatching {
                    fetchDeviceFp(
                        deviceId = deviceId,
                        seedFp = seedFp,
                        seed = deviceIdentityStore.getOrCreateDeviceSeed(),
                        profile = deviceIdentityStore.deviceProfile(),
                    )
                }.getOrDefault("")
                if (MiyousheCookieParser.isValidDeviceFp(freshFp)) {
                    deviceIdentityStore.saveDeviceFp(freshFp, now)
                    deviceId to freshFp
                } else {
                    deviceId to seedFp
                }
            }
        }

    internal fun deterministicSeedFp(deviceId: String): String {
        val hash = MiyousheDsSigner.md5Hex("mygenshin_fp:$deviceId")
        return "38d7f${hash.take(8)}"
    }

    internal fun buildDeviceFpExtFields(
        deviceId: String,
        profile: MiyousheDeviceProfile,
        nowMs: Long = System.currentTimeMillis(),
        packageVersion: String = MiyousheDsSigner.APP_VERSION,
    ): JsonObject {
        // Deterministic realistic elapsed durations per device (never raw epoch ms!)
        val seedInt = (deviceId.hashCode() and 0x7FFFFFFF)
        val installDays = 35L + (seedInt % 60)
        val updateDays = 2L + (seedInt % 14)
        val installDiffMs = installDays * 86_400_000L + (seedInt % 3_600_000L)
        val updateDiffMs = updateDays * 86_400_000L + ((seedInt / 7) % 3_600_000L)
        val osBuildTimeMs = (nowMs - (90L + (seedInt % 120)) * 86_400_000L).coerceAtLeast(1_600_000_000_000L)
        return buildJsonObject {
            put("proxyStatus", 0)
            put("isRoot", 0)
            put("romCapacity", "512")
            put("deviceName", profile.model)
            put("productName", profile.productName)
            put("romRemain", "256")
            put("hostname", "android")
            put("screenSize", "1080x2400")
            put("isTablet", 0)
            put("aaid", "")
            put("model", profile.model)
            put("brand", profile.brand)
            put("hardware", profile.hardware)
            put("deviceType", profile.productName)
            put("devId", "REL")
            put("serialNumber", "unknown")
            put("sdCapacity", 512215)
            put("buildTime", osBuildTimeMs.toString())
            put("buildUser", "android-build")
            put("simState", 5)
            put("ramRemain", "239814")
            put("appUpdateTimeDiff", updateDiffMs)
            put(
                "deviceInfo",
                "${profile.brand}/${profile.productName}/${profile.productName}:${profile.osVersion}/${profile.display}/1:user/release-keys",
            )
            put("vaid", "")
            put("buildType", "user")
            put("sdkVersion", profile.sdkVersion)
            put("ui_mode", "UI_MODE_TYPE_NORMAL")
            put("isMockLocation", 0)
            put("cpuType", "arm64-v8a")
            put("isAirMode", 0)
            put("ringMode", 2)
            put("chargeStatus", 1)
            put("manufacturer", profile.manufacturer)
            put("emulatorStatus", 0)
            put("appMemory", "512")
            put("osVersion", profile.osVersion)
            put("vendor", "unknown")
            put("accelerometer", "0.0x9.8x0.0")
            put("sdRemain", 239600)
            put("buildTags", "release-keys")
            put("packageName", "com.mihoyo.hyperion")
            put("networkType", "WiFi")
            put("oaid", "")
            put("debugStatus", 0)
            put("ramCapacity", "12288")
            put("magnetometer", "0.0x0.0x0.0")
            put("display", profile.display)
            put("appInstallTimeDiff", installDiffMs)
            put("packageVersion", packageVersion)
            put("gyroscope", "0.0x0.0x0.0")
            put("batteryStatus", 80)
            put("hasKeyboard", 0)
            put("board", profile.board)
        }
    }

    internal fun fetchDeviceFp(
        deviceId: String,
        seedFp: String,
        seed: Pair<String, Long>,
        profile: MiyousheDeviceProfile,
    ): String {
        val extFields = buildDeviceFpExtFields(deviceId, profile, packageVersion = PassportProtocol.SDK_VERSION)

        val payload = buildJsonObject {
            put("device_id", deviceId)
            put("seed_id", seed.first)
            put("seed_time", seed.second.toString())
            put("platform", "2")
            put("device_fp", seedFp)
            put("app_name", "bbs_cn")
            put("ext_fields", extFields.toString())
            put("bbs_device_id", UUID.nameUUIDFromBytes(deviceId.toByteArray()).toString())
        }.toString()

        val req = Request.Builder()
            .url(URL_GET_FP)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .header("User-Agent", PassportProtocol.USER_AGENT)
            .build()
        val data = executeAndUnwrap(req)
        return parseDeviceFpFromData(data)
    }

    // ======================== Interactive Geetest Verification ========================

    suspend fun createVerification(credentials: MiyousheCredentials): GeetestChallenge =
        withContext(Dispatchers.IO) {
            val (deviceId, deviceFp) = ensureDeviceIdentity()
            val profile = deviceIdentityStore.deviceProfile()
            val ua = buildHyperionUserAgent(profile)
            val challengePath = lastBlockedChallengePath.get().ifBlank { URL_DAILY_NOTE }
            val webCookieHeader = MiyousheCookieParser.buildRecordCookieHeader(credentials)
            activeVerificationPath.set(challengePath)
            val primaryAttempt = runCatching {
                val req = buildCreateCardVerificationRequest(
                    credentials = credentials,
                    deviceId = deviceId,
                    deviceFp = deviceFp,
                    challengePath = challengePath,
                )
                val data = executeAndUnwrap(req)
                parseGeetestChallenge(
                    data = data,
                    useBbsEndpoint = false,
                    challengePath = challengePath,
                    userAgent = ua,
                    webCookieHeader = webCookieHeader,
                )
            }
            if (primaryAttempt.isSuccess) return@withContext primaryAttempt.getOrThrow()

            if (credentials.stoken.isNotBlank()) {
                val req = buildCreateBbsVerificationRequest(
                    credentials = credentials,
                    deviceId = deviceId,
                    deviceFp = deviceFp,
                )
                val data = executeAndUnwrap(req)
                return@withContext parseGeetestChallenge(
                    data = data,
                    useBbsEndpoint = true,
                    challengePath = challengePath,
                    userAgent = ua,
                    webCookieHeader = webCookieHeader,
                )
            }

            throw primaryAttempt.exceptionOrNull()
                ?: MiyousheApiException(
                    kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                    message = "初始化安全验证失败",
                )
        }

    suspend fun verifyVerification(
        credentials: MiyousheCredentials,
        validation: GeetestValidation,
        useBbsEndpoint: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val challengePath = activeVerificationPath.get().ifBlank { URL_DAILY_NOTE }
        val cleanChallenge = validation.challenge.trim()
        val cleanValidate = validation.validate.trim()
        val cleanSeccode = validation.seccode.trim().ifBlank { "$cleanValidate|jordan" }
        if (cleanChallenge.isBlank() || cleanValidate.isBlank()) {
            throw MiyousheApiException(
                kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                message = "极验返回的校验参数为空，请重新获取验证",
            )
        }
        val cleanValidation = GeetestValidation(
            challenge = cleanChallenge,
            validate = cleanValidate,
            seccode = cleanSeccode,
        )
        val req = buildVerifyVerificationRequest(
            credentials = credentials,
            validation = cleanValidation,
            deviceId = deviceId,
            deviceFp = deviceFp,
            useBbsEndpoint = useBbsEndpoint && credentials.stoken.isNotBlank(),
            challengePath = challengePath,
        )
        val data = try {
            executeAndUnwrap(req)
        } catch (err: MiyousheApiException) {
            if (err.retcode == -1 || err.retcode == 10306) {
                val diag = "path=$challengePath, raw=${err.message}, ch=${cleanChallenge.length}, vl=${cleanValidate.length}, " +
                    "ct=${credentials.cookieToken.isNotBlank()}, lt=${credentials.ltoken.isNotBlank()}, " +
                    "fp=${MiyousheCookieParser.isValidDeviceFp(deviceFp)}"
                throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                    retcode = err.retcode,
                    message = "安全验证票据校验未通过 (${err.retcode})，请点击「重新获取验证」重试 [$diag]",
                )
            }
            throw err
        }
        val verifiedChallenge = data.str("challenge").ifBlank { cleanChallenge }
        pendingChallenge.set(
            PendingChallengeRecord(
                challenge = verifiedChallenge,
                challengePath = challengePath,
                verifiedAtMillis = System.currentTimeMillis(),
            ),
        )
        verifiedChallenge
    }

    internal fun buildCreateCardVerificationRequest(
        credentials: MiyousheCredentials,
        deviceId: String,
        deviceFp: String,
        challengePath: String = URL_DAILY_NOTE,
    ): Request {
        val params = mapOf("is_high" to "true")
        val ds = MiyousheDsSigner.createDs2(
            body = "",
            queryParams = params,
            salt = MiyousheDsSigner.SALT_4X,
        )
        val url = URL_CARD_CREATE_VERIFICATION.toHttpUrl().newBuilder()
            .addQueryParameter("is_high", "true")
            .build()
        return Request.Builder()
            .url(url)
            .get()
            .addCardVerificationHeaders(
                credentials = credentials,
                ds = ds,
                deviceId = deviceId,
                deviceFp = deviceFp,
                challengePath = challengePath,
            )
            .build()
    }

    internal fun buildCreateBbsVerificationRequest(
        credentials: MiyousheCredentials,
        deviceId: String,
        deviceFp: String,
    ): Request {
        val params = mapOf("is_high" to "true")
        val ds = MiyousheDsSigner.createDs2(
            body = "",
            queryParams = params,
            salt = MiyousheDsSigner.SALT_6X,
        )
        val url = URL_BBS_CREATE_VERIFICATION.toHttpUrl().newBuilder()
            .addQueryParameter("is_high", "true")
            .build()
        return Request.Builder()
            .url(url)
            .get()
            .addBbsAppVerificationHeaders(
                credentials = credentials,
                ds = ds,
                deviceId = deviceId,
                deviceFp = deviceFp,
            )
            .build()
    }

    internal fun buildVerifyVerificationRequest(
        credentials: MiyousheCredentials,
        validation: GeetestValidation,
        deviceId: String,
        deviceFp: String,
        useBbsEndpoint: Boolean,
        challengePath: String = URL_DAILY_NOTE,
    ): Request {
        val bodyJson = buildJsonObject {
            put("geetest_challenge", validation.challenge)
            put("geetest_validate", validation.validate)
            put("geetest_seccode", validation.seccode)
        }.toString()

        return if (useBbsEndpoint) {
            val ds = MiyousheDsSigner.createDs2(
                body = bodyJson,
                queryParams = emptyMap(),
                salt = MiyousheDsSigner.SALT_6X,
            )
            Request.Builder()
                .url(URL_BBS_VERIFY_VERIFICATION)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .addBbsAppVerificationHeaders(
                    credentials = credentials,
                    ds = ds,
                    deviceId = deviceId,
                    deviceFp = deviceFp,
                )
                .build()
        } else {
            val ds = MiyousheDsSigner.createDs2(
                body = bodyJson,
                queryParams = emptyMap(),
                salt = MiyousheDsSigner.SALT_4X,
            )
            Request.Builder()
                .url(URL_CARD_VERIFY_VERIFICATION)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .addCardVerificationHeaders(
                    credentials = credentials,
                    ds = ds,
                    deviceId = deviceId,
                    deviceFp = deviceFp,
                    challengePath = challengePath,
                )
                .build()
        }
    }

    private fun consumePendingChallenge(requestPath: String): String? {
        val current = pendingChallenge.get() ?: return null
        if (System.currentTimeMillis() - current.verifiedAtMillis > CHALLENGE_TTL_MS) {
            pendingChallenge.compareAndSet(current, null)
            return null
        }
        if (current.challengePath.isNotBlank() && current.challengePath != requestPath) {
            return null
        }
        return if (pendingChallenge.compareAndSet(current, null)) {
            current.challenge
        } else {
            null
        }
    }

    internal fun parseDeviceFpFromData(data: JsonObject): String {
        val code = data.int("code", 200)
        if (code != 200) return ""
        val fp = data.str("device_fp")
        return if (MiyousheCookieParser.isValidDeviceFp(fp)) fp else ""
    }

    internal fun parseGeetestChallenge(
        data: JsonObject,
        useBbsEndpoint: Boolean,
        challengePath: String = URL_DAILY_NOTE,
        userAgent: String = "",
        webCookieHeader: String = "",
    ): GeetestChallenge {
        val gt = data.str("gt")
        val challenge = data.str("challenge")
        if (gt.isBlank() || challenge.isBlank()) {
            throw MiyousheApiException(
                kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                message = "米游社未返回有效的极验验证参数",
            )
        }
        val newCaptcha = data.int("new_captcha", 1) != 0
        return GeetestChallenge(
            gt = gt,
            challenge = challenge,
            newCaptcha = newCaptcha,
            useBbsEndpoint = useBbsEndpoint,
            challengePath = challengePath,
            userAgent = userAgent,
            webCookieHeader = webCookieHeader,
        )
    }

    // ======================== CN passport app login ========================

    private fun loginHeaders(deviceId: String, fp: String, qr: Boolean = false): Request.Builder {
        val profile = deviceIdentityStore.deviceProfile()
        return PassportProtocol.headers(Request.Builder(), deviceId, qr)
            .header("x-rpc-device_fp", fp)
            .header("x-rpc-device_name", encodeDeviceName(profile))
            .header("x-rpc-device_model", sanitizeHeaderValue(profile.model))
    }

    suspend fun submitPassport(input: PassportRequest): MiyousheCredentials? = withContext(Dispatchers.IO) {
        val (id, fp) = ensureDeviceIdentity()
        val request = PassportProtocol.request(input, loginHeaders(id, fp))
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("登录接口 HTTP ${response.code}")
            PassportProtocol.parseResponse(input, response.body.string(), response.header("X-Rpc-Aigis"))
        }
    }

    private fun Request.Builder.addPassportAppHeaders(
        deviceId: String,
        deviceFp: String,
    ): Request.Builder {
        val profile = deviceIdentityStore.deviceProfile()
        return this
            .header("x-rpc-app_id", MiyousheDsSigner.BBS_APP_ID)
            .header("x-rpc-client_type", MiyousheDsSigner.CLIENT_TYPE_ANDROID)
            .header("x-rpc-app_version", MiyousheDsSigner.APP_VERSION)
            .header("x-rpc-sdk_version", MiyousheDsSigner.SDK_VERSION)
            .header("x-rpc-account_version", MiyousheDsSigner.SDK_VERSION)
            .header("x-rpc-channel", CHANNEL_CN)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
            .header("x-rpc-sys_version", sanitizeHeaderValue(profile.osVersion))
            .header("x-rpc-device_name", encodeDeviceName(profile))
            .header("x-rpc-device_model", sanitizeHeaderValue(profile.model))
            .header("User-Agent", PASSPORT_USER_AGENT)
    }

    suspend fun fetchQrCode(): QrLoginSession =
        withContext(Dispatchers.IO) {
            val (deviceId, deviceFp) = ensureDeviceIdentity()
            val req = loginHeaders(deviceId, deviceFp, qr = true)
                .url(PassportProtocol.APP_BASE + "createQRLogin")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val data = executeAndUnwrap(req)
            val url = data.str("url")
            val ticket = data.str("ticket")
            if (url.isBlank() || ticket.isBlank()) {
                throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                    message = "获取米游社登录二维码失败",
                )
            }
            QrLoginSession(ticket = ticket, url = url, deviceId = deviceId)
        }

    suspend fun queryQrCode(session: QrLoginSession): QrLoginPollResult =
        withContext(Dispatchers.IO) {
            val (deviceId, deviceFp) = ensureDeviceIdentity()
            val payload = buildJsonObject {
                put("ticket", session.ticket)
            }.toString()
            val req = loginHeaders(session.deviceId.ifBlank { deviceId }, deviceFp, qr = true)
                .url(PassportProtocol.APP_BASE + "queryQRLoginStatus")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            try {
                val (root, setCookieHeaders) = executeRawJsonWithCookies(req)
                val retcode = root.int("retcode")
                if (retcode == -3501 || retcode == -106) return@withContext QrLoginPollResult.Expired
                if (retcode == -3505) return@withContext QrLoginPollResult.Failed("扫码登录已取消，请刷新二维码重试")
                if (retcode != 0) {
                    return@withContext QrLoginPollResult.Failed(
                        "扫码状态查询失败 ($retcode)",
                    )
                }
                val data = root["data"] as? JsonObject ?: return@withContext QrLoginPollResult.WaitingForScan
                when (data.str("status")) {
                    "Created", "Init" -> QrLoginPollResult.WaitingForScan
                    "Scanned" -> QrLoginPollResult.ScannedWaitingConfirm
                    "Expired" -> QrLoginPollResult.Expired
                    "Confirmed" -> {
                        val userInfo = data["user_info"] as? JsonObject
                        val rawCookie = MiyousheCookieParser.parseSetCookieHeaders(setCookieHeaders)
                        val parsedFromCookie = MiyousheCookieParser.parseCredentials(rawCookie)
                        val aid = userInfo?.str("aid").orEmpty()
                            .ifBlank { parsedFromCookie?.accountId.orEmpty() }
                        val mid = userInfo?.str("mid").orEmpty()
                            .ifBlank { parsedFromCookie?.mid.orEmpty() }
                        val tokens = data["tokens"] as? JsonArray
                        val stoken = tokens
                            ?.mapNotNull { it as? JsonObject }
                            ?.let { list ->
                                list.firstOrNull { it.int("token_type") == 1 }?.str("token")
                                    ?: list.firstOrNull()?.str("token")
                            }
                            .orEmpty()
                            .ifBlank { parsedFromCookie?.stoken.orEmpty() }
                        if (parsedFromCookie != null || ((mid.isNotBlank() || aid.isNotBlank()) && stoken.isNotBlank())) {
                            QrLoginPollResult.Confirmed(
                                accountId = aid,
                                stoken = stoken,
                                mid = mid,
                                rawCookie = rawCookie,
                            )
                        } else {
                            QrLoginPollResult.Failed("扫码确认成功，但未收到登录 Cookie 凭证，请刷新二维码重试")
                        }
                    }
                    else -> QrLoginPollResult.WaitingForScan
                }
            } catch (e: Exception) {
                QrLoginPollResult.Failed("扫码状态查询失败，请重试")
            }
        }

    suspend fun exchangeSTokenForCredentials(
        accountId: String,
        stoken: String,
        mid: String,
    ): MiyousheCredentials = withContext(Dispatchers.IO) {
        val passport = if (mid.isNotBlank()) {
            val id = deviceIdentityStore.getOrCreateDeviceId()
            val req = PassportProtocol.headers(Request.Builder(), id)
                .url(URL_GET_COOKIE_TOKEN_BY_STOKEN)
                .header("Cookie", "mid=$mid; stoken=$stoken")
                .build()
            try {
                executeAndUnwrap(req)
            } catch (_: IOException) {
                null
            } catch (_: MiyousheApiException) {
                null
            }
        } else null
        val uid = passport?.str("uid").orEmpty().ifBlank { accountId }
        val cookieToken = passport?.str("cookie_token").orEmpty().ifBlank {
            fetchCookieTokenBySToken(stoken, mid, uid).getOrDefault("")
        }
        val ltoken = fetchLTokenBySToken(stoken, mid, uid).getOrDefault("")
        // Gacha only needs a verified SToken + MID. Role binding validates this pair independently.
        if (ltoken.isBlank() && cookieToken.isBlank() && mid.isBlank()) {
            throw MiyousheApiException(MiyousheApiException.Kind.COOKIE_EXPIRED, message = "请提供有效的 SToken 和 MID")
        }
        val creds = MiyousheCredentials(
            accountId = uid,
            mid = mid,
            stoken = stoken,
            ltoken = ltoken,
            cookieToken = cookieToken,
        )
        creds.copy(rawCookie = MiyousheCookieParser.buildRecordCookieHeader(creds))
    }

    suspend fun exchangeGameTokenForCredentials(
        accountId: String,
        gameToken: String,
    ): MiyousheCredentials = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val aidLong = accountId.toLongOrNull()
            ?: throw MiyousheApiException(MiyousheApiException.Kind.NETWORK_OR_API_ERROR, message = "无效账号 ID")
        val body = buildJsonObject {
            put("account_id", aidLong)
            put("game_token", gameToken)
        }.toString()
        val req = Request.Builder()
            .url(URL_GET_TOKEN_BY_GAME_TOKEN)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .addPassportAppHeaders(deviceId, deviceFp)
            .build()
        val data = executeAndUnwrap(req)
        val stoken = (data["token"] as? JsonObject)?.str("token").orEmpty()
        val userInfo = data["user_info"] as? JsonObject
        val aid = userInfo?.str("aid").orEmpty().ifBlank { accountId }
        val mid = userInfo?.str("mid").orEmpty()
        if (stoken.isBlank()) {
            throw MiyousheApiException(MiyousheApiException.Kind.NETWORK_OR_API_ERROR, message = "获取 stoken 失败")
        }
        exchangeSTokenForCredentials(aid, stoken, mid)
    }

    private suspend fun exchangeTokenViaPassportApp(
        stoken: String,
        mid: String,
        dstTokenType: Int,
    ): String = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val body = buildJsonObject {
            put("dst_token_type", dstTokenType)
            put("mid", mid)
            put(
                "src_token",
                buildJsonObject {
                    put("token", stoken)
                    put("token_type", 1)
                },
            )
        }.toString()
        val ds = MiyousheDsSigner.createDs2(
            body = body,
            queryParams = emptyMap(),
            salt = MiyousheDsSigner.SALT_PROD,
        )
        val req = Request.Builder()
            .url(URL_PASSPORT_SESSION_EXCHANGE)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .header("DS", ds)
            .addPassportAppHeaders(deviceId, deviceFp)
            .build()
        val data = executeAndUnwrap(req)
        val tokenObj = data["token"] as? JsonObject
        tokenObj?.str("token").orEmpty()
    }

    suspend fun fetchLTokenBySToken(stoken: String, mid: String, uid: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (mid.isNotBlank()) {
                    val exchanged = runCatching {
                        exchangeTokenViaPassportApp(stoken = stoken, mid = mid, dstTokenType = 2)
                    }.getOrDefault("")
                    if (exchanged.isNotBlank()) return@runCatching exchanged
                }
                val (deviceId, deviceFp) = ensureDeviceIdentity()
                val cookie = MiyousheCookieParser.buildSTokenCookieHeader(stoken, mid, uid)
                val req = Request.Builder()
                    .url(URL_GET_LTOKEN_BY_STOKEN)
                    .get()
                    .header("Cookie", cookie)
                    .header("DS", MiyousheDsSigner.createDs2(salt = MiyousheDsSigner.SALT_6X))
                    .addPassportAppHeaders(deviceId, deviceFp)
                    .build()
                executeAndUnwrap(req).str("ltoken")
            }
        }

    suspend fun fetchCookieTokenBySToken(stoken: String, mid: String, uid: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (mid.isNotBlank()) {
                    val exchanged = runCatching {
                        exchangeTokenViaPassportApp(stoken = stoken, mid = mid, dstTokenType = 4)
                    }.getOrDefault("")
                    if (exchanged.isNotBlank()) return@runCatching exchanged
                }
                val (deviceId, deviceFp) = ensureDeviceIdentity()
                val cookie = MiyousheCookieParser.buildSTokenCookieHeader(stoken, mid, uid)
                val passportHeaderAttempt = runCatching {
                    val req = Request.Builder()
                        .url(URL_GET_COOKIE_TOKEN_BY_STOKEN)
                        .get()
                        .header("Cookie", cookie)
                        .header("DS", MiyousheDsSigner.createDs2(salt = MiyousheDsSigner.SALT_6X))
                        .addPassportAppHeaders(deviceId, deviceFp)
                        .build()
                    executeAndUnwrap(req).str("cookie_token")
                }.getOrDefault("")
                if (passportHeaderAttempt.isNotBlank()) return@runCatching passportHeaderAttempt

                val req = Request.Builder()
                    .url(URL_TAKUMI_GET_COOKIE_TOKEN_BY_STOKEN)
                    .get()
                    .header("Cookie", cookie)
                    .addPassportAppHeaders(deviceId, deviceFp)
                    .build()
                executeAndUnwrap(req).str("cookie_token")
            }
        }

    suspend fun fetchLTokenByLoginTicket(loginTicket: String, uid: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL_GET_MULTI_TOKEN_BY_LOGIN_TICKET.toHttpUrl().newBuilder()
                    .addQueryParameter("login_ticket", loginTicket)
                    .addQueryParameter("token_types", "3")
                    .addQueryParameter("uid", uid)
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", WEB_BROWSER_USER_AGENT)
                    .build()
                val data = executeAndUnwrap(req)
                val list = data["list"] as? JsonArray ?: return@runCatching ""
                list.mapNotNull { it as? JsonObject }
                    .firstOrNull { it.str("name").equals("ltoken", ignoreCase = true) }
                    ?.str("token")
                    .orEmpty()
            }
        }

    // ======================== Game Roles & Records ========================

    suspend fun getUserGenshinRoles(credentials: MiyousheCredentials): List<GenshinGameRole> =
        withContext(Dispatchers.IO) {
            if (credentials.stoken.isNotBlank() && credentials.mid.isNotBlank()) {
                val request = Request.Builder()
                    .url("https://api-takumi.miyoushe.com/binding/api/getUserGameRolesByStoken")
                    .header("User-Agent", PassportProtocol.USER_AGENT)
                    .header("x-rpc-client_type", "2")
                    .header("x-rpc-verify_key", MiyousheDsSigner.BBS_APP_ID)
                    .header("x-rpc-app_version", PassportProtocol.APP_VERSION)
                    .header("DS", MiyousheDsSigner.bindingDs(MiyousheDsSigner.SALT_ROLES))
                    .header("Cookie", "stoken=${credentials.stoken};mid=${credentials.mid};")
                    .build()
                val result = runCatching { parseGameRoles(executeAndUnwrap(request), requireBiz = true) }
                if (result.isSuccess || (credentials.cookieToken.isBlank() && credentials.ltoken.isBlank())) {
                    return@withContext result.getOrThrow()
                }
            }
            val (deviceId, deviceFp) = ensureDeviceIdentity()
            val primaryAttempt = runCatching {
                val req = buildUserGameRolesRequest(
                    endpoint = URL_USER_GAME_ROLES,
                    credentials = credentials,
                    deviceId = deviceId,
                    deviceFp = deviceFp,
                )
                parseGameRoles(executeAndUnwrap(req))
            }
            if (primaryAttempt.isSuccess) return@withContext primaryAttempt.getOrThrow()

            val primaryError = primaryAttempt.exceptionOrNull()
            if (credentials.ltoken.isNotBlank() &&
                (primaryError as? MiyousheApiException)?.kind == MiyousheApiException.Kind.COOKIE_EXPIRED
            ) {
                val fallbackReq = buildUserGameRolesRequest(
                    endpoint = URL_USER_GAME_ROLES_BY_LTOKEN,
                    credentials = credentials,
                    deviceId = deviceId,
                    deviceFp = deviceFp,
                )
                return@withContext parseGameRoles(executeAndUnwrap(fallbackReq))
            }
            throw primaryError ?: MiyousheApiException(
                kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                message = "获取绑定游戏角色失败",
            )
        }

    internal fun buildUserGameRolesRequest(
        endpoint: String = URL_USER_GAME_ROLES,
        credentials: MiyousheCredentials,
        deviceId: String,
        deviceFp: String,
    ): Request {
        val params = mapOf("game_biz" to "hk4e_cn")
        val ds = MiyousheDsSigner.createDs2(
            body = "",
            queryParams = params,
            salt = MiyousheDsSigner.SALT_4X,
        )
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("game_biz", "hk4e_cn")
            .build()
        return Request.Builder()
            .url(url)
            .get()
            .addRecordWebHeaders(
                credentials = credentials,
                ds = ds,
                deviceId = deviceId,
                deviceFp = deviceFp,
            )
            .build()
    }

    private fun parseGameRoles(data: JsonObject, requireBiz: Boolean = false): List<GenshinGameRole> {
        val list = data["list"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            if (requireBiz && obj.str("game_biz") != "hk4e_cn") return@mapNotNull null
            val uid = obj.str("game_uid")
            if (uid.isBlank()) return@mapNotNull null
            val server = obj.str("region")
            GenshinGameRole(
                gameUid = uid,
                server = server,
                serverName = obj.str("region_name").ifBlank { serverDisplayName(server) },
                nickname = obj.str("nickname"),
                level = obj.int("level"),
                isChosen = obj.bool("is_chosen"),
            )
        }
    }

    suspend fun getDailyNote(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
    ): DailyNote = withContext(Dispatchers.IO) {
        val params = mapOf("role_id" to gameUid, "server" to server)
        if (pendingChallenge.get()?.challengePath != URL_DAILY_NOTE) {
            try {
                executeRecordGet(URL_GAME_INDEX, params, credentials)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed warm-up must not prevent the daily note request.
            }
        }
        val data = try {
            executeRecordGet(URL_DAILY_NOTE, params, credentials)
        } catch (err: MiyousheApiException) {
            if (err.kind == MiyousheApiException.Kind.VERIFICATION_REQUIRED && credentials.stoken.isNotBlank()) {
                val widgetData = runCatching { fetchWidgetDailyNote(credentials) }.getOrNull()
                if (widgetData != null) {
                    return@withContext parseDailyNote(gameUid, widgetData)
                }
            }
            throw err
        }
        parseDailyNote(gameUid, data)
    }

    private suspend fun fetchWidgetDailyNote(credentials: MiyousheCredentials): JsonObject {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val params = mapOf("game_id" to "2")
        val ds = MiyousheDsSigner.createDs2(
            body = "",
            queryParams = params,
            salt = MiyousheDsSigner.SALT_6X,
        )
        val url = URL_GENSHIN_WIDGET_V2.toHttpUrl().newBuilder()
            .addQueryParameter("game_id", "2")
            .build()
        val req = Request.Builder()
            .url(url)
            .get()
            .addBbsAppVerificationHeaders(
                credentials = credentials,
                ds = ds,
                deviceId = deviceId,
                deviceFp = deviceFp,
            )
            .build()
        return executeAndUnwrap(req)
    }

    private fun parseDailyNote(gameUid: String, data: JsonObject): DailyNote {
        val expeditions = (data["expeditions"] as? JsonArray)?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            ExpeditionInfo(
                avatarSideIcon = obj.str("avatar_side_icon"),
                status = obj.str("status"),
                remainedTimeSeconds = obj.long("remained_time"),
            )
        }.orEmpty()
        val transformer = data["transformer"] as? JsonObject
        val recoveryTime = transformer?.get("recovery_time") as? JsonObject
        val transformerReached = recoveryTime?.bool("reached") ?: false
        val transformerText = formatTransformerText(recoveryTime, transformerReached)
        val transformerSeconds = parseTransformerRecoverySeconds(recoveryTime, transformerReached)

        return DailyNote(
            gameUid = gameUid,
            currentResin = data.int("current_resin"),
            maxResin = data.int("max_resin", 200),
            resinRecoveryTimeSeconds = data.long("resin_recovery_time"),
            finishedTaskNum = data.int("finished_task_num"),
            totalTaskNum = data.int("total_task_num", 4),
            isExtraTaskRewardReceived = data.bool("is_extra_task_reward_received"),
            remainResinDiscountNum = data.int("remain_resin_discount_num"),
            resinDiscountNumLimit = data.int("resin_discount_num_limit", 3),
            currentExpeditionNum = data.int("current_expedition_num"),
            maxExpeditionNum = data.int("max_expedition_num", 5),
            expeditions = expeditions,
            currentHomeCoin = data.int("current_home_coin"),
            maxHomeCoin = data.int("max_home_coin", 2400),
            homeCoinRecoveryTimeSeconds = data.long("home_coin_recovery_time"),
            transformerObtained = transformer?.bool("obtained") ?: false,
            transformerReached = transformerReached,
            transformerRecoveryText = transformerText,
            transformerRecoverySeconds = transformerSeconds,
            fetchedAtMillis = System.currentTimeMillis(),
        )
    }

    suspend fun getCharacterList(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
    ): List<OwnedCharacter> = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("role_id", gameUid)
            put("server", server)
        }.toString()
        val data = executeRecordPost(URL_CHARACTER_LIST, body, credentials)
        val list = (data["list"] as? JsonArray) ?: (data["avatars"] as? JsonArray) ?: return@withContext emptyList()
        val now = System.currentTimeMillis()
        list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            parseCharacterSummary(gameUid, obj, now)
        }
    }

    suspend fun getCharacterDetails(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
        characterIds: List<Int>,
    ): List<OwnedCharacter> = withContext(Dispatchers.IO) {
        if (characterIds.isEmpty()) return@withContext emptyList()
        val body = buildJsonObject {
            put("role_id", gameUid)
            put("server", server)
            put(
                "character_ids",
                buildJsonArray {
                    characterIds.forEach { add(JsonPrimitive(it)) }
                },
            )
        }.toString()
        val data = executeRecordPost(URL_CHARACTER_DETAIL, body, credentials)
        val list = data["list"] as? JsonArray ?: return@withContext emptyList()
        val now = System.currentTimeMillis()
        list.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val base = item["base"] as? JsonObject ?: item
            val summary = parseCharacterSummary(gameUid, base, now) ?: return@mapNotNull null
            val weaponObj = item["weapon"] as? JsonObject ?: base["weapon"] as? JsonObject
            val weapon = weaponObj?.let { parseOwnedWeapon(it) }
            val relics = ((item["relics"] as? JsonArray) ?: (base["reliquaries"] as? JsonArray))
                ?.mapNotNull { relEl -> (relEl as? JsonObject)?.let { parseOwnedArtifact(it) } }
                .orEmpty()
            val skills = (item["skills"] as? JsonArray)?.mapNotNull { skEl ->
                val sk = skEl as? JsonObject ?: return@mapNotNull null
                val maxLevel = sk.int("max_level", 10)
                OwnedSkillLevel(
                    skillId = sk.int("skill_id"),
                    name = sk.str("name"),
                    icon = sk.str("icon"),
                    level = sk.int("level"),
                    isActive = sk.int("skill_type", 1) == 1 && maxLevel > 1,
                )
            }.orEmpty()
            summary.copy(
                weapon = weapon,
                artifacts = relics,
                skills = skills,
                hasFullDetail = true,
                fetchedAtMillis = now,
            )
        }
    }

    suspend fun getBattleChronicle(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
    ): BattleChronicle = withContext(Dispatchers.IO) {
        val params = mapOf("role_id" to gameUid, "server" to server)
        val indexData = executeRecordGet(URL_GAME_INDEX, params, credentials)
        val stats = indexData["stats"] as? JsonObject
        val explorations = (indexData["world_explorations"] as? JsonArray)?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            WorldExplorationSummary(
                id = obj.int("id"),
                name = obj.str("name"),
                explorationPercentage = obj.int("exploration_percentage"),
                level = obj.int("level"),
                icon = obj.str("icon"),
            )
        }.orEmpty()

        val roleCombatSummary = (stats?.get("role_combat") as? JsonObject)?.let { rc ->
            val hasData = rc.bool("has_data")
            if (hasData) "第 ${rc.int("max_round_id")} 幕" else "暂未参与"
        }.orEmpty()

        val currentAbyss = runCatching { getSpiralAbyss(credentials, gameUid, server, 1) }.getOrNull()
        val previousAbyss = runCatching { getSpiralAbyss(credentials, gameUid, server, 2) }.getOrNull()

        BattleChronicle(
            gameUid = gameUid,
            activeDayNumber = stats?.int("active_day_number") ?: 0,
            achievementNumber = stats?.int("achievement_number") ?: 0,
            avatarNumber = stats?.int("avatar_number") ?: 0,
            wayPointNumber = stats?.int("way_point_number") ?: 0,
            domainNumber = stats?.int("domain_number") ?: 0,
            spiralAbyssLabel = stats?.str("spiral_abyss").orEmpty(),
            roleCombatSummary = roleCombatSummary,
            worldExplorations = explorations,
            currentAbyss = currentAbyss,
            previousAbyss = previousAbyss,
            fetchedAtMillis = System.currentTimeMillis(),
        )
    }

    suspend fun getSpiralAbyss(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
        scheduleType: Int,
    ): SpiralAbyssRecord = withContext(Dispatchers.IO) {
        val params = mapOf(
            "role_id" to gameUid,
            "server" to server,
            "schedule_type" to scheduleType.toString(),
        )
        val data = executeRecordGet(URL_SPIRAL_ABYSS, params, credentials)
        val floors = (data["floors"] as? JsonArray)?.mapNotNull { el ->
            val f = el as? JsonObject ?: return@mapNotNull null
            AbyssFloorSummary(
                index = f.int("index"),
                star = f.int("star"),
                maxStar = f.int("max_star", 9),
                isUnlock = f.bool("is_unlock"),
            )
        }.orEmpty()
        SpiralAbyssRecord(
            scheduleId = data.int("schedule_id"),
            scheduleType = scheduleType,
            startTime = data.long("start_time"),
            endTime = data.long("end_time"),
            totalBattleTimes = data.int("total_battle_times"),
            totalWinTimes = data.int("total_win_times"),
            maxFloor = data.str("max_floor"),
            totalStar = data.int("total_star"),
            floors = floors,
        )
    }

    // ======================== Internal HTTP Helpers ========================

    /**
     * Clean header set for `card/wapi/createVerification` & `card/wapi/verifyVerification`,
     * aligned with Snap.Hutao's XRpc client. Always keeps `(deviceId, deviceFp)` paired
     * identically to the `bbs_device_id` registered in `getFp`.
     */
    private fun Request.Builder.addCardVerificationHeaders(
        credentials: MiyousheCredentials,
        ds: String,
        deviceId: String,
        deviceFp: String,
        challengePath: String,
    ): Request.Builder {
        val profile = deviceIdentityStore.deviceProfile()
        val cookieHeader = MiyousheCookieParser.buildRecordCookieHeader(credentials)
        return this
            .header("Accept", "application/json")
            .header("Cookie", cookieHeader)
            .header("DS", ds)
            .header("User-Agent", buildHyperionUserAgent(profile))
            .header("x-rpc-app_version", MiyousheDsSigner.APP_VERSION)
            .header("x-rpc-client_type", MiyousheDsSigner.CLIENT_TYPE_WEB)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
            .header("x-rpc-challenge_game", CHALLENGE_GAME_GENSHIN)
            .header("x-rpc-challenge_path", challengePath)
    }

    private fun Request.Builder.addRecordWebHeaders(
        credentials: MiyousheCredentials,
        ds: String,
        deviceId: String,
        deviceFp: String,
    ): Request.Builder {
        val profile = deviceIdentityStore.deviceProfile()
        val cookieHeader = MiyousheCookieParser.buildRecordCookieHeader(credentials)
        return this
            .header("Accept", "application/json, text/plain, */*")
            .header("Cookie", cookieHeader)
            .header("DS", ds)
            .header("x-rpc-app_version", MiyousheDsSigner.APP_VERSION)
            .header("x-rpc-client_type", MiyousheDsSigner.CLIENT_TYPE_WEB)
            .header("x-rpc-channel", CHANNEL_CN)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
            .header("x-rpc-device_name", encodeDeviceName(profile))
            .header("x-rpc-device_model", sanitizeHeaderValue(profile.model))
            .header("x-rpc-sys_version", sanitizeHeaderValue(profile.osVersion))
            .header("x-rpc-challenge_game", CHALLENGE_GAME_GENSHIN)
            .header("x-rpc-tool_verison", TOOL_VERSION)
            .header("x-rpc-page", PAGE_YS)
            .header("X-Requested-With", PACKAGE_HYPERION)
            .header("Referer", REFERER_RECORD)
            .header("Origin", ORIGIN_RECORD)
            .header("User-Agent", buildHyperionUserAgent(profile))
    }

    private fun Request.Builder.addBbsAppVerificationHeaders(
        credentials: MiyousheCredentials,
        ds: String,
        deviceId: String,
        deviceFp: String,
    ): Request.Builder {
        val profile = deviceIdentityStore.deviceProfile()
        return this
            .header(
                "Cookie",
                MiyousheCookieParser.buildSTokenCookieHeader(
                    stoken = credentials.stoken,
                    mid = credentials.mid,
                    uid = credentials.accountId,
                ),
            )
            .header("DS", ds)
            .header("x-rpc-app_id", MiyousheDsSigner.BBS_APP_ID)
            .header("x-rpc-verify_key", MiyousheDsSigner.BBS_APP_ID)
            .header("x-rpc-app_version", MiyousheDsSigner.APP_VERSION)
            .header("x-rpc-client_type", MiyousheDsSigner.CLIENT_TYPE_ANDROID)
            .header("x-rpc-channel", CHANNEL_CN)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
            .header("x-rpc-device_name", encodeDeviceName(profile))
            .header("x-rpc-device_model", sanitizeHeaderValue(profile.model))
            .header("x-rpc-sys_version", sanitizeHeaderValue(profile.osVersion))
            .header("Referer", REFERER_BBS)
            .header("User-Agent", PASSPORT_USER_AGENT)
    }

    private fun buildHyperionUserAgent(profile: MiyousheDeviceProfile): String {
        val os = sanitizeHeaderValue(profile.osVersion).ifBlank { "14" }
        val model = sanitizeHeaderValue(profile.model).ifBlank { "Mobile" }
        return "Mozilla/5.0 (Linux; Android $os; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 miHoYoBBS/${MiyousheDsSigner.APP_VERSION}"
    }

    private fun encodeDeviceName(profile: MiyousheDeviceProfile): String {
        val manufacturer = profile.manufacturer.trim()
        val model = profile.model.trim()
        val combined = when {
            model.isBlank() -> manufacturer.ifBlank { "Android" }
            manufacturer.isBlank() || model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }
        return URLEncoder.encode(combined, "UTF-8").replace("+", "%20")
    }

    private fun sanitizeHeaderValue(raw: String): String =
        raw.trim().filter { it.code in 0x20..0x7E }.ifBlank { "Android" }

    private suspend fun executeRecordGet(
        baseUrl: String,
        params: Map<String, String>,
        credentials: MiyousheCredentials,
    ): JsonObject {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val urlBuilder = baseUrl.toHttpUrl().newBuilder()
        params.entries.sortedBy { it.key }.forEach { (k, v) ->
            urlBuilder.addQueryParameter(k, v)
        }
        val builtUrl = urlBuilder.build()
        // Per Snap.Hutao ApiEndpoints.csv, x-rpc-challenge_path is the full HTTPS endpoint URL without query params.
        val challengeUrl = baseUrl.substringBefore('?')
        val ds = MiyousheDsSigner.createDs2(body = "", queryParams = params)
        val builder = Request.Builder()
            .url(builtUrl)
            .get()
            .addRecordWebHeaders(
                credentials = credentials,
                ds = ds,
                deviceId = deviceId,
                deviceFp = deviceFp,
            )
        consumePendingChallenge(challengeUrl)?.let { challenge ->
            builder.header("x-rpc-challenge", challenge)
        }
        return try {
            executeAndUnwrap(builder.build())
        } catch (err: MiyousheApiException) {
            if (err.kind == MiyousheApiException.Kind.VERIFICATION_REQUIRED) {
                lastBlockedChallengePath.set(challengeUrl)
            }
            throw err
        }
    }

    private suspend fun executeRecordPost(
        url: String,
        bodyJson: String,
        credentials: MiyousheCredentials,
    ): JsonObject {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        // Per Snap.Hutao CardVerificationHeaders, character/detail also verifies against character/list URL.
        val challengeUrl = if (url.startsWith(URL_CHARACTER_DETAIL)) {
            URL_CHARACTER_LIST
        } else {
            url.substringBefore('?')
        }
        val ds = MiyousheDsSigner.createDs2(body = bodyJson, queryParams = emptyMap())
        val builder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .addRecordWebHeaders(
                credentials = credentials,
                ds = ds,
                deviceId = deviceId,
                deviceFp = deviceFp,
            )
        consumePendingChallenge(challengeUrl)?.let { challenge ->
            builder.header("x-rpc-challenge", challenge)
        }
        return try {
            executeAndUnwrap(builder.build())
        } catch (err: MiyousheApiException) {
            if (err.kind == MiyousheApiException.Kind.VERIFICATION_REQUIRED) {
                lastBlockedChallengePath.set(challengeUrl)
            }
            throw err
        }
    }

    private fun executeRawJson(request: Request): JsonObject =
        executeRawJsonWithCookies(request).first

    private fun executeRawJsonWithCookies(request: Request): Pair<JsonObject, List<String>> {
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                    retcode = response.code,
                    message = "米游社接口 HTTP ${response.code}",
                )
            }
            val setCookies = response.headers("Set-Cookie")
            val text = response.body.string()
            val parsed = runCatching { json.parseToJsonElement(text).jsonObject }
                .getOrElse { throw IOException("响应解析失败") }
            return parsed to setCookies
        }
    }

    internal fun mapApiError(
        retcode: Int,
        rawMessage: String,
    ): Pair<MiyousheApiException.Kind, String> {
        val cleanMsg = rawMessage.trim()
        val kind = when (retcode) {
            -100, 10001 -> MiyousheApiException.Kind.COOKIE_EXPIRED
            1034, -345, 5003, 10035, 10041 -> MiyousheApiException.Kind.VERIFICATION_REQUIRED
            10101 -> MiyousheApiException.Kind.RATE_LIMITED
            else -> MiyousheApiException.Kind.NETWORK_OR_API_ERROR
        }
        val friendlyMsg = when (kind) {
            MiyousheApiException.Kind.COOKIE_EXPIRED -> "登录凭证已失效，请重新登录米游社"
            MiyousheApiException.Kind.VERIFICATION_REQUIRED ->
                "米游社触发安全验证（$retcode），点击「完成安全验证」进行验证后将自动重试"
            MiyousheApiException.Kind.RATE_LIMITED -> "请求过于频繁，请稍后再试"
            else -> if (cleanMsg.isBlank()) "请求失败 ($retcode)" else "$cleanMsg ($retcode)"
        }
        return kind to friendlyMsg
    }

    private fun executeAndUnwrap(request: Request): JsonObject {
        val root = executeRawJson(request)
        val retcode = root.int("retcode")
        if (retcode != 0) {
            val (kind, friendlyMsg) = mapApiError(retcode, root.str("message"))
            throw MiyousheApiException(kind = kind, retcode = retcode, message = friendlyMsg)
        }
        return (root["data"] as? JsonObject) ?: buildJsonObject {}
    }

    private fun parseCharacterSummary(gameUid: String, obj: JsonObject, now: Long): OwnedCharacter? {
        val id = obj.int("id")
        if (id == 0) return null
        val weaponObj = obj["weapon"] as? JsonObject
        return OwnedCharacter(
            gameUid = gameUid,
            id = id,
            name = obj.str("name"),
            element = parseElement(obj.str("element")),
            weaponType = parseWeaponType(obj.int("weapon_type")),
            rarity = parseRarity(obj.int("rarity", 4)),
            level = obj.int("level", 1),
            fetter = obj.int("fetter", 0),
            activedConstellationNum = obj.int("actived_constellation_num", 0),
            icon = obj.str("icon").ifBlank { obj.str("image") },
            weapon = weaponObj?.let { parseOwnedWeapon(it) },
            fetchedAtMillis = now,
        )
    }

    private fun parseOwnedWeapon(obj: JsonObject): OwnedWeapon {
        val mainProp = obj["main_property"] as? JsonObject
        val subProp = obj["sub_property"] as? JsonObject
        return OwnedWeapon(
            id = obj.int("id"),
            name = obj.str("name"),
            icon = obj.str("icon"),
            rarity = parseRarity(obj.int("rarity", 4)),
            weaponType = parseWeaponType(obj.int("type")),
            level = obj.int("level", 1),
            promoteLevel = obj.int("promote_level", 0),
            affixLevel = obj.int("affix_level", 1),
            mainStatLabel = propertyTypeName(mainProp?.int("property_type") ?: 0),
            mainStatValue = mainProp?.str("final").orEmpty(),
            subStatLabel = propertyTypeName(subProp?.int("property_type") ?: 0),
            subStatValue = subProp?.str("final").orEmpty(),
        )
    }

    private fun parseOwnedArtifact(obj: JsonObject): OwnedArtifact {
        val setObj = obj["set"] as? JsonObject
        val mainProp = obj["main_property"] as? JsonObject
        val subList = (obj["sub_property_list"] as? JsonArray)?.mapNotNull { el ->
            val s = el as? JsonObject ?: return@mapNotNull null
            OwnedArtifactSubStat(
                propName = propertyTypeName(s.int("property_type")),
                value = s.str("value"),
                times = s.int("times"),
            )
        }.orEmpty()
        val pos = obj.int("pos", 1)
        return OwnedArtifact(
            id = obj.int("id"),
            pos = pos,
            posName = obj.str("pos_name").ifBlank { artifactPosName(pos) },
            name = obj.str("name"),
            setName = setObj?.str("name").orEmpty(),
            icon = obj.str("icon"),
            rarity = parseRarity(obj.int("rarity", 5)),
            level = obj.int("level"),
            mainPropName = propertyTypeName(mainProp?.int("property_type") ?: 0),
            mainPropValue = mainProp?.str("value").orEmpty(),
            subStats = subList,
        )
    }

    private fun parseTransformerRecoverySeconds(recovery: JsonObject?, reached: Boolean): Long {
        if (recovery == null || reached) return 0L
        val day = recovery.int("Day").coerceAtLeast(0).toLong()
        val hour = recovery.int("Hour").coerceAtLeast(0).toLong()
        val minute = recovery.int("Minute").coerceAtLeast(0).toLong()
        val second = recovery.int("Second").coerceAtLeast(0).toLong()
        return day * 86_400L + hour * 3_600L + minute * 60L + second
    }

    private fun formatTransformerText(recovery: JsonObject?, reached: Boolean): String {
        if (recovery == null) return ""
        if (reached) return "可使用"
        val day = recovery.int("Day")
        val hour = recovery.int("Hour")
        val minute = recovery.int("Minute")
        return when {
            day > 0 -> "${day} 天 ${hour} 小时"
            hour > 0 -> "${hour} 小时 ${minute} 分"
            minute > 0 -> "${minute} 分钟"
            else -> "即将就绪"
        }
    }

    private fun serverDisplayName(server: String): String = when (server) {
        "cn_gf01" -> "天空岛"
        "cn_qd01" -> "世界树"
        else -> server
    }

    private fun parseElement(raw: String): ElementType? = when (raw.lowercase()) {
        "pyro", "fire" -> ElementType.PYRO
        "hydro", "water" -> ElementType.HYDRO
        "anemo", "wind" -> ElementType.ANEMO
        "electro", "electric" -> ElementType.ELECTRO
        "dendro", "grass" -> ElementType.DENDRO
        "cryo", "ice" -> ElementType.CRYO
        "geo", "rock" -> ElementType.GEO
        else -> null
    }

    private fun parseWeaponType(code: Int): WeaponType = when (code) {
        1 -> WeaponType.SWORD
        10 -> WeaponType.CATALYST
        11 -> WeaponType.CLAYMORE
        12 -> WeaponType.BOW
        13 -> WeaponType.POLEARM
        else -> WeaponType.SWORD
    }

    private fun parseRarity(stars: Int): Rarity = when (stars) {
        5, 105 -> Rarity.FIVE
        4 -> Rarity.FOUR
        3 -> Rarity.THREE
        2 -> Rarity.TWO
        else -> Rarity.ONE
    }

    private fun artifactPosName(pos: Int): String = when (pos) {
        1 -> "生之花"
        2 -> "死之羽"
        3 -> "时之沙"
        4 -> "空之杯"
        5 -> "理之冠"
        else -> "圣遗物"
    }

    private fun propertyTypeName(type: Int): String = when (type) {
        1, 2 -> "生命值"
        3 -> "生命值%"
        4, 5 -> "攻击力"
        6 -> "攻击力%"
        7, 8 -> "防御力"
        9 -> "防御力%"
        20 -> "暴击率"
        22 -> "暴击伤害"
        23 -> "元素充能效率"
        26 -> "治疗加成"
        28 -> "元素精通"
        30 -> "物理伤害加成"
        40 -> "火元素伤害加成"
        41 -> "雷元素伤害加成"
        42 -> "水元素伤害加成"
        43 -> "草元素伤害加成"
        44 -> "风元素伤害加成"
        45 -> "岩元素伤害加成"
        46 -> "冰元素伤害加成"
        else -> ""
    }

    // ======================== CN Miyoushe Daily Sign-In (/event/luna) ========================

    suspend fun getSignInAwards(): List<SignInAward> = withContext(Dispatchers.IO) {
        signRewardsMutex.withLock {
            val currentMonth = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Shanghai")).monthValue
            if (cachedSignAwardsMonth == currentMonth && cachedSignAwards.isNotEmpty()) {
                return@withContext cachedSignAwards
            }
            val url = "$URL_SIGN_HOME?lang=zh-cn&act_id=$SIGN_ACT_ID"
            val req = Request.Builder()
                .url(url)
                .get()
                .header("x-rpc-signgame", SIGN_GAME_HK4E)
                .header("Origin", ORIGIN_ACT_MIHOYO)
                .header("Referer", REFERER_ACT_MIHOYO)
                .header("User-Agent", buildSignInUserAgent(deviceIdentityStore.deviceProfile()))
                .build()
            val data = executeAndUnwrap(req)
            val awards = (data["awards"] as? JsonArray)?.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name")
                if (name.isBlank()) return@mapNotNull null
                SignInAward(
                    name = name,
                    count = obj.int("cnt", 1),
                    icon = obj.str("icon"),
                )
            }.orEmpty()
            if (awards.isNotEmpty()) {
                cachedSignAwardsMonth = data.int("month", currentMonth)
                cachedSignAwards = awards
            }
            awards
        }
    }

    suspend fun getSignInStatus(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
    ): SignInStatus = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val profile = deviceIdentityStore.deviceProfile()
        val cookieHeader = MiyousheCookieParser.buildRecordCookieHeader(credentials)
        val url = "$URL_SIGN_INFO?lang=zh-cn&act_id=$SIGN_ACT_ID&region=$server&uid=$gameUid"
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Cookie", cookieHeader)
            .header("x-rpc-signgame", SIGN_GAME_HK4E)
            .header("x-rpc-app_version", MiyousheDsSigner.SIGN_APP_VERSION)
            .header("x-rpc-client_type", MiyousheDsSigner.CLIENT_TYPE_WEB)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
            .header("Origin", ORIGIN_ACT_MIHOYO)
            .header("Referer", REFERER_ACT_MIHOYO)
            .header("User-Agent", buildSignInUserAgent(profile))
            .build()
        val data = executeAndUnwrap(req)
        val awards = runCatching { getSignInAwards() }.getOrDefault(emptyList())
        parseSignInStatus(gameUid, data, awards)
    }

    suspend fun performDailySignIn(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
        geetestValidation: GeetestValidation? = null,
    ): SignInResult = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val profile = deviceIdentityStore.deviceProfile()
        val cookieHeader = MiyousheCookieParser.buildRecordCookieHeader(credentials)
        val signUa = buildSignInUserAgent(profile)
        val bodyJson = buildJsonObject {
            put("act_id", SIGN_ACT_ID)
            put("region", server)
            put("uid", gameUid)
            put("lang", "zh-cn")
        }.toString()

        val reqBuilder = Request.Builder()
            .url(URL_SIGN_EXECUTE)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Cookie", cookieHeader)
            .header("DS", MiyousheDsSigner.createDs1())
            .header("x-rpc-signgame", SIGN_GAME_HK4E)
            .header("x-rpc-app_version", MiyousheDsSigner.SIGN_APP_VERSION)
            .header("x-rpc-client_type", MiyousheDsSigner.CLIENT_TYPE_WEB)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
            .header("Origin", ORIGIN_ACT_MIHOYO)
            .header("Referer", REFERER_ACT_MIHOYO)
            .header("User-Agent", signUa)
        if (geetestValidation != null) {
            reqBuilder
                .header("x-rpc-challenge", geetestValidation.challenge)
                .header("x-rpc-validate", geetestValidation.validate)
                .header("x-rpc-seccode", geetestValidation.seccode)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                    message = "签到请求失败（HTTP ${response.code}）",
                    retcode = response.code,
                )
            }
            val raw = response.body.string()
            val root = json.parseToJsonElement(raw).jsonObject
            val retcode = root.int("retcode", -1)
            val msg = root.str("message")
            val data = root["data"] as? JsonObject

            return@use when (retcode) {
                -5003 -> {
                    val freshStatus = runCatching { getSignInStatus(credentials, gameUid, server) }.getOrNull()
                    SignInResult(
                        success = true,
                        alreadySigned = true,
                        message = "今日已签到",
                        status = freshStatus,
                    )
                }
                0 -> {
                    val isRisk = data?.bool("is_risk", false) == true
                    val riskCode = data?.int("risk_code", 0) ?: 0
                    val gt = data?.str("gt").orEmpty()
                    val challenge = data?.str("challenge").orEmpty()
                    if (isRisk && gt.isNotBlank() && challenge.isNotBlank()) {
                        SignInResult(
                            success = false,
                            alreadySigned = false,
                            message = "签到触发米游社安全验证（风控码 $riskCode），请完成极验验证",
                            needsVerification = true,
                            challenge = GeetestChallenge(
                                gt = gt,
                                challenge = challenge,
                                newCaptcha = true,
                                useBbsEndpoint = false,
                                userAgent = signUa,
                                webCookieHeader = cookieHeader,
                            ),
                        )
                    } else if (isRisk) {
                        SignInResult(
                            success = false,
                            alreadySigned = false,
                            message = "签到触发米游社风控（$riskCode），请稍后或前往米游社 App 手动签到",
                            needsVerification = true,
                        )
                    } else {
                        val freshStatus = runCatching { getSignInStatus(credentials, gameUid, server) }.getOrNull()
                        val awardText = freshStatus?.todayAward?.let { " · ${it.name} ×${it.count}" }.orEmpty()
                        SignInResult(
                            success = true,
                            alreadySigned = false,
                            message = "签到成功$awardText",
                            status = freshStatus,
                        )
                    }
                }
                -100, 10001 -> throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.COOKIE_EXPIRED,
                    message = "登录凭证已失效或签名过期（$retcode）：${msg.ifBlank { "请重新登录米游社" }}",
                    retcode = retcode,
                )
                1034, 5003 -> SignInResult(
                    success = false,
                    alreadySigned = false,
                    message = "签到需要安全验证（$retcode）",
                    needsVerification = true,
                )
                else -> SignInResult(
                    success = false,
                    alreadySigned = false,
                    message = msg.ifBlank { "签到失败（$retcode）" },
                )
            }
        }
    }

    internal fun parseSignInStatus(
        gameUid: String,
        data: JsonObject,
        awards: List<SignInAward>,
    ): SignInStatus {
        val isSigned = data.bool("is_sign", false)
        val totalDays = data.int("total_sign_day", 0)
        val missedDays = data.int("sign_cnt_missed", 0)
        val today = data.str("today")
        // If signed today, today's award is awards[totalDays - 1]; if not yet signed, awards[totalDays].
        val awardIndex = if (isSigned) (totalDays - 1).coerceAtLeast(0) else totalDays.coerceAtLeast(0)
        val todayAward = awards.getOrNull(awardIndex)
        val summary = if (isSigned) {
            "今日已签到 · 本月累计 $totalDays 天"
        } else {
            val rewardHint = todayAward?.let { "今日可领 ${it.name} ×${it.count}" } ?: "点击立即签到"
            "今日未签到 · $rewardHint"
        }
        return SignInStatus(
            gameUid = gameUid,
            isSignedToday = isSigned,
            totalSignDays = totalDays,
            missedDays = missedDays,
            todayDate = today,
            todayAward = todayAward,
            message = summary,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    // ======================== Traveler's Diary (旅行者札记) ========================

    suspend fun getTravelerDiarySummary(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
        month: Int = 0,
    ): TravelerDiarySummary = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val url = URL_LEDGER_MONTH_INFO.toHttpUrl().newBuilder()
            .addQueryParameter("month", month.coerceIn(0, 12).toString())
            .addQueryParameter("bind_uid", gameUid)
            .addQueryParameter("bind_region", server)
            .addQueryParameter("bbs_presentation_style", "fullscreen")
            .addQueryParameter("bbs_auth_required", "true")
            .addQueryParameter("mys_source", "GameRecord")
            .build()
        val req = Request.Builder()
            .url(url)
            .get()
            .addLedgerWebHeaders(credentials, deviceId, deviceFp)
            .build()
        val data = executeAndUnwrap(req)
        parseTravelerDiarySummary(data, fallbackUid = gameUid, fallbackServer = server)
    }

    suspend fun getTravelerDiaryDetail(
        credentials: MiyousheCredentials,
        gameUid: String,
        server: String,
        month: Int,
        type: TravelerDiaryDetailType,
        page: Int = 1,
        pageSize: Int = 20,
    ): TravelerDiaryDetailPage = withContext(Dispatchers.IO) {
        val (deviceId, deviceFp) = ensureDeviceIdentity()
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(10, 100)
        val url = URL_LEDGER_MONTH_DETAIL.toHttpUrl().newBuilder()
            .addQueryParameter("month", month.coerceIn(1, 12).toString())
            .addQueryParameter("current_page", safePage.toString())
            .addQueryParameter("page_size", safeSize.toString())
            .addQueryParameter("type", type.apiType.toString())
            .addQueryParameter("bind_uid", gameUid)
            .addQueryParameter("bind_region", server)
            .addQueryParameter("bbs_presentation_style", "fullscreen")
            .addQueryParameter("bbs_auth_required", "true")
            .build()
        val req = Request.Builder()
            .url(url)
            .get()
            .addLedgerWebHeaders(credentials, deviceId, deviceFp)
            .build()
        val data = executeAndUnwrap(req)
        parseTravelerDiaryDetail(data, month = month, type = type, page = safePage, pageSize = safeSize)
    }

    private fun Request.Builder.addLedgerWebHeaders(
        credentials: MiyousheCredentials,
        deviceId: String,
        deviceFp: String,
    ): Request.Builder {
        val cookieHeader = MiyousheCookieParser.buildRecordCookieHeader(credentials)
        return this
            .header("Cookie", cookieHeader)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", REFERER_RECORD)
            .header("Origin", ORIGIN_RECORD)
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-device_fp", deviceFp)
    }

    internal fun parseTravelerDiarySummary(
        data: JsonObject,
        fallbackUid: String = "",
        fallbackServer: String = "",
    ): TravelerDiarySummary {
        val dayData = data["day_data"] as? JsonObject
        val monthData = data["month_data"] as? JsonObject
        val optionalMonths = (data["optional_month"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            ?.filter { it in 1..12 }
            ?.distinct()
            .orEmpty()
        val sources = (monthData?.get("group_by") as? JsonArray)
            ?.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                TravelerDiarySource(
                    actionId = obj.int("action_id"),
                    actionName = obj.str("action").ifBlank { "其他" },
                    amount = obj.int("num").coerceAtLeast(0),
                    percent = obj.int("percent").coerceIn(0, 100),
                )
            }
            .orEmpty()
        val currentMonth = data.int("month")
        val dataMonth = data.int("data_month", currentMonth)
        return TravelerDiarySummary(
            uid = data.str("uid").ifBlank { fallbackUid },
            region = data.str("region").ifBlank { fallbackServer },
            nickname = data.str("nickname"),
            date = data.str("date"),
            month = currentMonth,
            dataMonth = dataMonth,
            dataLastMonth = data.int("data_last_month"),
            optionalMonths = optionalMonths.ifEmpty { listOfNotNull(dataMonth.takeIf { it in 1..12 }) },
            todayPrimogems = dayData?.int("current_primogems")?.coerceAtLeast(0) ?: 0,
            todayMora = dayData?.int("current_mora")?.coerceAtLeast(0) ?: 0,
            yesterdayPrimogems = dayData?.int("last_primogems")?.coerceAtLeast(0) ?: 0,
            yesterdayMora = dayData?.int("last_mora")?.coerceAtLeast(0) ?: 0,
            monthPrimogems = monthData?.int("current_primogems")?.coerceAtLeast(0) ?: 0,
            monthMora = monthData?.int("current_mora")?.coerceAtLeast(0) ?: 0,
            lastMonthPrimogems = monthData?.int("last_primogems")?.coerceAtLeast(0) ?: 0,
            lastMonthMora = monthData?.int("last_mora")?.coerceAtLeast(0) ?: 0,
            primogemsRate = monthData?.int("primogems_rate") ?: 0,
            moraRate = monthData?.int("mora_rate") ?: 0,
            sources = sources,
            fetchedAtMillis = System.currentTimeMillis(),
        )
    }

    internal fun parseTravelerDiaryDetail(
        data: JsonObject,
        month: Int,
        type: TravelerDiaryDetailType,
        page: Int,
        pageSize: Int = 20,
    ): TravelerDiaryDetailPage {
        val records = (data["list"] as? JsonArray)
            ?.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val name = obj.str("action")
                if (name.isBlank()) return@mapNotNull null
                TravelerDiaryRecord(
                    actionId = obj.int("action_id"),
                    actionName = name,
                    time = obj.str("time"),
                    amount = obj.int("num"),
                )
            }
            .orEmpty()
        return TravelerDiaryDetailPage(
            month = month,
            type = type,
            page = page,
            records = records,
            hasMore = records.size >= pageSize,
        )
    }

    private fun buildSignInUserAgent(profile: MiyousheDeviceProfile): String =
        "Mozilla/5.0 (Linux; Android ${profile.osVersion}; ${profile.model} Build/${profile.display}; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36 " +
            "miHoYoBBS/${MiyousheDsSigner.SIGN_APP_VERSION}"

    private fun JsonObject.str(key: String): String {
        val el: JsonElement = this[key] ?: return ""
        if (el is JsonNull) return ""
        return (el as? JsonPrimitive)?.content.orEmpty()
    }

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject.long(key: String, default: Long = 0L): Long =
        (this[key] as? JsonPrimitive)?.longOrNull ?: default

    private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 miHoYoBBS/${MiyousheDsSigner.APP_VERSION}"
        private const val REFERER_BBS = "https://app.mihoyo.com"
        private const val REFERER_RECORD = "https://webstatic.mihoyo.com/"
        private const val ORIGIN_RECORD = "https://webstatic.mihoyo.com"
        private const val PACKAGE_HYPERION = "com.mihoyo.hyperion"
        private const val CHANNEL_CN = "miyousheluodi"
        private const val CHALLENGE_GAME_GENSHIN = "2"
        private const val TOOL_VERSION = "v5.0.1-ys"
        private const val PAGE_YS = "v5.0.1-ys_#/ys"
        private const val DEFAULT_SEED_FP = "38d7ee834d1e9"
        private const val DEVICE_FP_TTL_MS = 5 * 60 * 1000L
        private const val CHALLENGE_TTL_MS = 120_000L

        private const val URL_GET_FP = "https://public-data-api.mihoyo.com/device-fp/api/getFp"
        private const val URL_CARD_CREATE_VERIFICATION =
            "https://api-takumi-record.mihoyo.com/game_record/app/card/wapi/createVerification"
        private const val URL_CARD_VERIFY_VERIFICATION =
            "https://api-takumi-record.mihoyo.com/game_record/app/card/wapi/verifyVerification"
        private const val URL_BBS_CREATE_VERIFICATION =
            "https://bbs-api.miyoushe.com/misc/api/createVerification"
        private const val URL_BBS_VERIFY_VERIFICATION =
            "https://bbs-api.miyoushe.com/misc/api/verifyVerification"

        private const val PASSPORT_USER_AGENT = "okhttp/4.9.3"
        private const val WEB_BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val URL_PASSPORT_SESSION_EXCHANGE =
            "https://passport-api.mihoyo.com/account/ma-cn-session/app/exchange"
        private const val URL_GET_TOKEN_BY_GAME_TOKEN =
            "https://api-takumi.mihoyo.com/account/ma-cn-session/app/getTokenByGameToken"
        private const val URL_GET_LTOKEN_BY_STOKEN =
            "https://passport-api.mihoyo.com/account/auth/api/getLTokenBySToken"
        private const val URL_GET_COOKIE_TOKEN_BY_STOKEN =
            "https://passport-api.mihoyo.com/account/auth/api/getCookieAccountInfoBySToken"
        private const val URL_TAKUMI_GET_COOKIE_TOKEN_BY_STOKEN =
            "https://api-takumi.mihoyo.com/auth/api/getCookieAccountInfoBySToken"
        private const val URL_GET_MULTI_TOKEN_BY_LOGIN_TICKET =
            "https://api-takumi.mihoyo.com/auth/api/getMultiTokenByLoginTicket"
        private const val URL_USER_GAME_ROLES =
            "https://api-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie"
        private const val URL_USER_GAME_ROLES_BY_LTOKEN =
            "https://api-takumi.mihoyo.com/binding/api/getUserGameRolesByLtoken"
        private const val URL_DAILY_NOTE =
            "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/dailyNote"
        private const val PATH_DAILY_NOTE = "/game_record/app/genshin/api/dailyNote"
        private const val URL_GENSHIN_WIDGET_V2 =
            "https://api-takumi-record.mihoyo.com/game_record/app/genshin/aapi/widget/v2"
        private const val URL_CHARACTER_LIST =
            "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/character/list"
        private const val URL_CHARACTER_DETAIL =
            "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/character/detail"
        private const val URL_GAME_INDEX =
            "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/index"
        private const val URL_SPIRAL_ABYSS =
            "https://api-takumi-record.mihoyo.com/game_record/app/genshin/api/spiralAbyss"
        private const val SIGN_ACT_ID = "e202311201442471"
        private const val SIGN_GAME_HK4E = "hk4e"
        private const val ORIGIN_ACT_MIHOYO = "https://act.mihoyo.com"
        private const val REFERER_ACT_MIHOYO = "https://act.mihoyo.com/"
        private const val URL_SIGN_HOME = "https://api-takumi.mihoyo.com/event/luna/home"
        private const val URL_SIGN_INFO = "https://api-takumi.mihoyo.com/event/luna/info"
        private const val URL_SIGN_EXECUTE = "https://api-takumi.mihoyo.com/event/luna/sign"
        private const val URL_LEDGER_MONTH_INFO = "https://hk4e-api.mihoyo.com/event/ys_ledger/monthInfo"
        private const val URL_LEDGER_MONTH_DETAIL = "https://hk4e-api.mihoyo.com/event/ys_ledger/monthDetail"
    }
}
