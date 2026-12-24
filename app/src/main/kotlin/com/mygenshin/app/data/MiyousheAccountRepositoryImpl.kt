package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import com.mygenshin.core.model.QrLoginPollResult
import com.mygenshin.core.model.QrLoginSession
import com.mygenshin.core.network.MiyousheApiClient
import com.mygenshin.core.network.MiyousheCookieParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MiyousheAccountRepositoryImpl(
    private val accountDao: AccountDao,
    private val credentialStore: SecureCredentialStore,
    private val apiClient: MiyousheApiClient,
) : AccountRepository {

    override fun observeAccounts(): Flow<List<MiyousheAccount>> =
        accountDao.observeAccounts().map { list -> list.map { it.toDomain() } }

    override fun observeActiveAccount(): Flow<MiyousheAccount?> =
        accountDao.observeActiveAccount().map { it?.toDomain() }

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
    ): Result<MiyousheAccount> =
        runCatching {
            val credentials = if (stoken.isNotBlank()) {
                apiClient.exchangeSTokenForCredentials(
                    accountId = accountId,
                    stoken = stoken,
                    mid = mid,
                )
            } else {
                apiClient.exchangeGameTokenForCredentials(accountId, gameToken)
            }
            bindAndPersistAccount(credentials)
        }

    override suspend fun loginWithCookie(rawCookie: String): Result<MiyousheAccount> =
        runCatching {
            var credentials = MiyousheCookieParser.parseCredentials(rawCookie)
                ?: throw MiyousheApiException(
                    kind = MiyousheApiException.Kind.COOKIE_EXPIRED,
                    message = "Cookie 格式无效，请确认包含 ltoken/cookie_token 或 stoken",
                )
            // If user provided stoken + mid without ltoken/cookie_token, derive them automatically
            if (credentials.stoken.isNotBlank() && (credentials.ltoken.isBlank() || credentials.cookieToken.isBlank())) {
                val derivedLToken = apiClient.fetchLTokenBySToken(
                    stoken = credentials.stoken,
                    mid = credentials.mid,
                    uid = credentials.accountId,
                ).getOrDefault(credentials.ltoken)
                val derivedCookieToken = apiClient.fetchCookieTokenBySToken(
                    stoken = credentials.stoken,
                    mid = credentials.mid,
                    uid = credentials.accountId,
                ).getOrDefault(credentials.cookieToken)
                credentials = credentials.copy(
                    ltoken = derivedLToken.ifBlank { credentials.ltoken },
                    cookieToken = derivedCookieToken.ifBlank { credentials.cookieToken },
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
        if (accountDao.getActiveAccount() == null) {
            val fallback = accountDao.getAnyAccount()
            if (fallback != null) {
                accountDao.selectOnly(fallback.id)
            }
        }
    }
}
