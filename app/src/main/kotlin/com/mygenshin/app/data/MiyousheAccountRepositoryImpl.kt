package com.mygenshin.app.data

import android.webkit.CookieManager
import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import com.mygenshin.core.model.PassportRequest
import com.mygenshin.core.model.QrLoginPollResult
import com.mygenshin.core.model.QrLoginSession
import com.mygenshin.core.network.GachaAuthKeyClient
import com.mygenshin.core.network.MiyousheApiClient
import com.mygenshin.core.network.MiyousheCookieParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MiyousheAccountRepositoryImpl(
    private val accountDao: AccountDao,
    private val credentialStore: SecureCredentialStore,
    private val apiClient: MiyousheApiClient,
    private val authKeyClient: GachaAuthKeyClient,
) : AccountRepository {

    override fun observeAccounts(): Flow<List<MiyousheAccount>> =
        accountDao.observeAccounts().map { list -> list.map { it.toDomain() } }

    override fun observeActiveAccount(): Flow<MiyousheAccount?> =
        accountDao.observeActiveAccount().map { it?.toDomain() }

    override suspend fun submitPassport(request: PassportRequest): Result<MiyousheAccount?> = runCatching {
        val login = apiClient.submitPassport(request) ?: return@runCatching null
        bindAndPersistAccount(apiClient.exchangeSTokenForCredentials(login.accountId, login.stoken, login.mid))
    }

    override suspend fun generateGachaUrl(accountId: String, gameUid: String): Result<String> = runCatching {
        val account = accountDao.getAccount(accountId)?.toDomain()
        val role = account?.roles?.firstOrNull { it.gameUid == gameUid }
            ?: throw MiyousheApiException(MiyousheApiException.Kind.NO_GENSHIN_ROLE, message = "请重新选择原神角色")
        val credentials = credentialStore.loadCredentials(accountId)
            ?: throw MiyousheApiException(MiyousheApiException.Kind.NOT_LOGGED_IN, message = "请重新登录米游社")
        authKeyClient.generateUrl(credentials, role)
    }

    override suspend fun startQrLogin(): Result<QrLoginSession> = runCatching {
        apiClient.fetchQrCode()
    }

    override suspend fun pollQrLogin(session: QrLoginSession): QrLoginPollResult =
        apiClient.queryQrCode(session)

    override suspend fun completeQrLogin(
        accountId: String,
        gameToken: String,
        stoken: String,
        mid: String,
        rawCookie: String,
    ): Result<MiyousheAccount> =
        runCatching {
            val fromSetCookie = if (rawCookie.isNotBlank()) {
                MiyousheCookieParser.parseCredentials(rawCookie)
            } else {
                null
            }
            val credentials = when {
                fromSetCookie != null && (fromSetCookie.ltoken.isNotBlank() || fromSetCookie.cookieToken.isNotBlank()) -> {
                    val merged = fromSetCookie.copy(
                        accountId = fromSetCookie.accountId.ifBlank { accountId },
                        mid = fromSetCookie.mid.ifBlank { mid },
                        stoken = fromSetCookie.stoken.ifBlank { stoken },
                    )
                    merged.copy(rawCookie = MiyousheCookieParser.buildRecordCookieHeader(merged))
                }
                stoken.isNotBlank() -> {
                    apiClient.exchangeSTokenForCredentials(
                        accountId = accountId,
                        stoken = stoken,
                        mid = mid,
                    )
                }
                else -> {
                    apiClient.exchangeGameTokenForCredentials(accountId, gameToken)
                }
            }
            bindAndPersistAccount(credentials)
        }

    override suspend fun loginWithCookie(rawCookie: String): Result<MiyousheAccount> =
        runCatching {
            var credentials = MiyousheCookieParser.parseCredentials(rawCookie)
            if (credentials == null) {
                val loginTicketPair = MiyousheCookieParser.extractLoginTicket(rawCookie)
                if (loginTicketPair != null && loginTicketPair.second.isNotBlank()) {
                    val derivedLToken = apiClient.fetchLTokenByLoginTicket(
                        loginTicket = loginTicketPair.first,
                        uid = loginTicketPair.second,
                    ).getOrDefault("")
                    if (derivedLToken.isNotBlank()) {
                        val base = MiyousheCredentials(
                            accountId = loginTicketPair.second,
                            ltoken = derivedLToken,
                            rawCookie = rawCookie,
                        )
                        credentials = base.copy(
                            rawCookie = MiyousheCookieParser.buildRecordCookieHeader(base),
                        )
                    }
                }
            }
            if (credentials == null) {
                val foundKeys = MiyousheCookieParser.extractCookieNames(rawCookie)
                val keyHint = if (foundKeys.isEmpty()) {
                    "未读取到任何 Cookie，请确认网页内已完成登录（若在卓易通/兼容环境中，可尝试切换上方「通行证页」登录或使用扫码登录）"
                } else {
                    "未找到登录凭证（ltoken/cookie_token/stoken），当前仅读取到：${foundKeys.take(6).joinToString(", ")}。请确认已在网页中完成登录，或切换「通行证页」后再提取"
                }
                throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.COOKIE_EXPIRED,
                    message = keyHint,
                )
            }
            // If user provided stoken + mid without ltoken/cookie_token, derive them automatically
            if (credentials.stoken.isNotBlank() && (credentials.ltoken.isBlank() || credentials.cookieToken.isBlank())) {
                val exchanged = apiClient.exchangeSTokenForCredentials(
                    accountId = credentials.accountId,
                    stoken = credentials.stoken,
                    mid = credentials.mid,
                )
                credentials = credentials.copy(
                    accountId = exchanged.accountId.ifBlank { credentials.accountId },
                    ltoken = exchanged.ltoken.ifBlank { credentials.ltoken },
                    cookieToken = exchanged.cookieToken.ifBlank { credentials.cookieToken },
                )
                credentials = credentials.copy(
                    rawCookie = MiyousheCookieParser.buildRecordCookieHeader(credentials),
                )
            }
            bindAndPersistAccount(credentials)
        }

    private suspend fun bindAndPersistAccount(credentials: MiyousheCredentials): MiyousheAccount {
        val roles = apiClient.getUserGenshinRoles(credentials)
        if (roles.isEmpty()) {
            throw MiyousheApiException(
                kind = MiyousheApiException.Kind.NO_GENSHIN_ROLE,
                message = "未查到国服原神角色，请确认该米游社账号已绑定国服角色",
            )
        }
        val chosen = roles.firstOrNull { it.isChosen } ?: roles.first()
        val resolvedAccountId = credentials.accountId.ifBlank { "uid_${chosen.gameUid}" }
        val finalCreds = credentials.copy(accountId = resolvedAccountId)
        credentialStore.saveCredentials(resolvedAccountId, finalCreds)

        val account = MiyousheAccount(
            id = resolvedAccountId,
            mid = finalCreds.mid,
            nickname = chosen.nickname,
            activeGameUid = chosen.gameUid,
            activeServer = chosen.server,
            activeServerName = chosen.serverName,
            activeRoleNickname = chosen.nickname,
            activeRoleLevel = chosen.level,
            roles = roles,
            isSelected = true,
            updatedAtMillis = System.currentTimeMillis(),
        )
        accountDao.upsertAndSelect(account.toEntity())
        return account
    }

    override suspend fun selectAccount(accountId: String) {
        accountDao.selectOnly(accountId)
    }

    override suspend fun selectGameRole(accountId: String, gameUid: String) {
        val entity = accountDao.getAccount(accountId) ?: return
        val account = entity.toDomain()
        val targetRole = account.roles.firstOrNull { it.gameUid == gameUid } ?: return
        val updated = account.copy(
            activeGameUid = targetRole.gameUid,
            activeServer = targetRole.server,
            activeServerName = targetRole.serverName,
            activeRoleNickname = targetRole.nickname,
            activeRoleLevel = targetRole.level,
            updatedAtMillis = System.currentTimeMillis(),
        )
        accountDao.upsertAndSelect(updated.toEntity())
    }

    override suspend fun removeAccount(accountId: String) {
        accountDao.deleteById(accountId)
        credentialStore.deleteCredentials(accountId)
        val hasRemaining = if (accountDao.getActiveAccount() == null) {
            val fallback = accountDao.getAnyAccount()
            if (fallback != null) {
                accountDao.selectOnly(fallback.id)
                true
            } else {
                false
            }
        } else {
            true
        }
        // Clear WebView auth cookies so deleted account sessions cannot leak back into WebView login/fallback
        clearWebViewAuthCookies(clearAll = !hasRemaining)
    }

    private fun clearWebViewAuthCookies(clearAll: Boolean) {
        try {
            val cm = CookieManager.getInstance()
            if (clearAll) {
                cm.removeAllCookies(null)
            } else {
                val authCookieNames = listOf(
                    "ltoken", "ltoken_v2", "ltuid", "ltuid_v2", "ltmid_v2",
                    "cookie_token", "cookie_token_v2", "account_id", "account_id_v2",
                    "account_mid_v2", "stoken", "stuid", "mid", "login_ticket",
                )
                val origins = listOf(
                    "https://m.miyoushe.com/" to ".miyoushe.com",
                    "https://user.mihoyo.com/" to ".mihoyo.com",
                    "https://webstatic.mihoyo.com/" to ".mihoyo.com",
                    "https://api-takumi-record.mihoyo.com/" to ".mihoyo.com",
                )
                for ((url, domain) in origins) {
                    for (name in authCookieNames) {
                        cm.setCookie(url, "$name=; Domain=$domain; Path=/; Max-Age=0; Secure")
                    }
                }
            }
            cm.flush()
        } catch (_: Throwable) {
            // Account removal must still complete if the system WebView provider is unavailable.
        }
    }
}
