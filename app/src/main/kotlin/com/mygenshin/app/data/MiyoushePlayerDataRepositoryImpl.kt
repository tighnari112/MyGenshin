package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.mapper.toCacheEntity
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.model.BattleChronicle
import com.mygenshin.core.model.DailyNote
import com.mygenshin.core.model.GeetestChallenge
import com.mygenshin.core.model.GeetestValidation
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.SignInResult
import com.mygenshin.core.model.SignInStatus
import com.mygenshin.core.model.TravelerDiaryDetailPage
import com.mygenshin.core.model.TravelerDiaryDetailType
import com.mygenshin.core.model.TravelerDiarySummary
import com.mygenshin.core.model.suspendRunCatching
import com.mygenshin.core.network.MiyousheApiClient
import com.mygenshin.core.network.MiyousheCookieParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

class MiyoushePlayerDataRepositoryImpl(
    private val accountDao: AccountDao,
    private val playerCacheDao: PlayerCacheDao,
    private val credentialStore: SecureCredentialStore,
    private val apiClient: MiyousheApiClient,
) : PlayerDataRepository {

    private val signInCacheByUid = ConcurrentHashMap<String, SignInStatus>()
    private val diarySummaryCache = ConcurrentHashMap<String, TravelerDiarySummary>()

    override fun observeDailyNote(gameUid: String): Flow<DailyNote?> =
        playerCacheDao.observeDailyNote(gameUid).map { it?.toDomain() }

    override fun observeOwnedCharacters(gameUid: String): Flow<List<OwnedCharacter>> =
        playerCacheDao.observeOwnedCharacters(gameUid).map { list ->
            list.mapNotNull { it.toDomain() }
        }

    override fun observeOwnedCharacter(gameUid: String, characterId: Int): Flow<OwnedCharacter?> =
        playerCacheDao.observeOwnedCharacter(gameUid, characterId).map { it?.toDomain() }

    override fun observeBattleChronicle(gameUid: String): Flow<BattleChronicle?> =
        playerCacheDao.observeBattleChronicle(gameUid).map { it?.toDomain() }

    fun clearCachedStateForUids(uids: Set<String>) {
        if (uids.isEmpty()) return
        uids.forEach { uid ->
            signInCacheByUid.remove(uid)
            diarySummaryCache.keys.removeAll { it.startsWith("$uid:") }
        }
    }

    override suspend fun refreshDailyNote(force: Boolean): Result<DailyNote> = suspendRunCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val cached = playerCacheDao.getDailyNote(account.activeGameUid)
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAtMillis < DAILY_NOTE_THROTTLE_MS) {
            cached.toDomain()?.let { return@suspendRunCatching it }
        }
        val fresh = apiClient.getDailyNote(creds, account.activeGameUid, account.activeServer)
        playerCacheDao.upsertDailyNote(fresh.toCacheEntity())
        fresh
    }

    override suspend fun refreshOwnedCharacters(force: Boolean): Result<List<OwnedCharacter>> = suspendRunCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val existingEntities = playerCacheDao.getOwnedCharacters(account.activeGameUid)
        val existingById = existingEntities.mapNotNull { it.toDomain() }.associateBy { it.id }
        val latestFetch = existingEntities.maxOfOrNull { it.fetchedAtMillis } ?: 0L
        val now = System.currentTimeMillis()
        if (!force && existingById.isNotEmpty() && now - latestFetch < BOX_THROTTLE_MS) {
            return@suspendRunCatching existingById.values.sortedWith(
                compareByDescending<OwnedCharacter> { it.level }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.activedConstellationNum },
            )
        }

        val summaries = apiClient.getCharacterList(creds, account.activeGameUid, account.activeServer)
        playerCacheDao.upsertOwnedCharactersPreservingDetails(
            gameUid = account.activeGameUid,
            incoming = summaries.map { it.toEntity() },
        )
        playerCacheDao.getOwnedCharacters(account.activeGameUid)
            .mapNotNull { it.toDomain() }
            .sortedWith(
                compareByDescending<OwnedCharacter> { it.level }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.activedConstellationNum },
            )
    }

    override suspend fun refreshOwnedCharacterDetail(characterId: Int): Result<OwnedCharacter> = suspendRunCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val detailedList = apiClient.getCharacterDetails(
            credentials = creds,
            gameUid = account.activeGameUid,
            server = account.activeServer,
            characterIds = listOf(characterId),
        )
        val detail = detailedList.firstOrNull()
            ?: throw MiyousheApiException(
                kind = MiyousheApiException.Kind.NETWORK_OR_API_ERROR,
                message = "未查到该角色的详细面板数据",
            )
        playerCacheDao.upsertOwnedCharacter(detail.toEntity())
        detail
    }

    override suspend fun refreshBattleChronicle(force: Boolean): Result<BattleChronicle> = suspendRunCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val cached = playerCacheDao.getBattleChronicle(account.activeGameUid)
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAtMillis < CHRONICLE_THROTTLE_MS) {
            cached.toDomain()?.let { return@suspendRunCatching it }
        }
        val fresh = apiClient.getBattleChronicle(creds, account.activeGameUid, account.activeServer)
        playerCacheDao.upsertBattleChronicle(fresh.toCacheEntity())
        fresh
    }

    override suspend fun createVerification(): Result<GeetestChallenge> = suspendRunCatching {
        val (_, creds) = requireActiveAccountAndCreds()
        apiClient.createVerification(creds)
    }

    override suspend fun verifyVerification(
        validation: GeetestValidation,
        useBbsEndpoint: Boolean,
    ): Result<String> = suspendRunCatching {
        val (_, creds) = requireActiveAccountAndCreds()
        apiClient.verifyVerification(
            credentials = creds,
            validation = validation,
            useBbsEndpoint = useBbsEndpoint,
        )
    }

    override suspend fun getSignInStatus(force: Boolean): Result<SignInStatus> = suspendRunCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val cached = signInCacheByUid[account.activeGameUid]
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.updatedAtMillis < SIGN_STATUS_THROTTLE_MS) {
            return@suspendRunCatching cached
        }
        val fresh = apiClient.getSignInStatus(creds, account.activeGameUid, account.activeServer)
        signInCacheByUid[account.activeGameUid] = fresh
        fresh
    }

    override suspend fun performSignIn(geetestValidation: GeetestValidation?): Result<SignInResult> = suspendRunCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val result = apiClient.performDailySignIn(
            credentials = creds,
            gameUid = account.activeGameUid,
            server = account.activeServer,
            geetestValidation = geetestValidation,
        )
        result.status?.let { signInCacheByUid[account.activeGameUid] = it }
        result
    }

    override suspend fun performAutoSignInAllAccounts(): List<Pair<MiyousheAccount, SignInResult>> {
        val accounts = accountDao.observeAccounts().first().map { it.toDomain() }
        if (accounts.isEmpty()) return emptyList()
        val results = mutableListOf<Pair<MiyousheAccount, SignInResult>>()
        for (account in accounts) {
            val creds = credentialStore.loadCredentials(account.id)
            if (creds == null) {
                results += account to SignInResult(
                    success = false,
                    message = "本地凭证缺失，请重新登录",
                )
                continue
            }
            val result = suspendRunCatching {
                val status = apiClient.getSignInStatus(creds, account.activeGameUid, account.activeServer)
                signInCacheByUid[account.activeGameUid] = status
                if (status.isSignedToday) {
                    SignInResult(
                        success = true,
                        alreadySigned = true,
                        message = status.message,
                        status = status,
                    )
                } else {
                    apiClient.performDailySignIn(
                        credentials = creds,
                        gameUid = account.activeGameUid,
                        server = account.activeServer,
                    ).also { res ->
                        res.status?.let { signInCacheByUid[account.activeGameUid] = it }
                    }
                }
            }.getOrElse { err ->
                SignInResult(
                    success = false,
                    message = err.message ?: "自动签到失败",
                )
            }
            results += account to result
        }
        return results
    }

    override suspend fun getTravelerDiarySummary(
        month: Int,
        force: Boolean,
    ): Result<TravelerDiarySummary> = suspendRunCatching {
        val (account, initialCreds) = requireActiveAccountAndCreds()
        val cacheKey = "${account.activeGameUid}:$month"
        val cached = diarySummaryCache[cacheKey]
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAtMillis < DIARY_THROTTLE_MS) {
            return@suspendRunCatching cached
        }
        val fresh = executeWithCookieTokenRetry(account, initialCreds) { creds ->
            apiClient.getTravelerDiarySummary(
                credentials = creds,
                gameUid = account.activeGameUid,
                server = account.activeServer,
                month = month,
            )
        }
        diarySummaryCache[cacheKey] = fresh
        if (fresh.dataMonth in 1..12) {
            diarySummaryCache["${account.activeGameUid}:${fresh.dataMonth}"] = fresh
        }
        fresh
    }

    override suspend fun getTravelerDiaryDetail(
        month: Int,
        type: TravelerDiaryDetailType,
        page: Int,
    ): Result<TravelerDiaryDetailPage> = runCatching {
        val (account, initialCreds) = requireActiveAccountAndCreds()
        executeWithCookieTokenRetry(account, initialCreds) { creds ->
            apiClient.getTravelerDiaryDetail(
                credentials = creds,
                gameUid = account.activeGameUid,
                server = account.activeServer,
                month = month,
                type = type,
                page = page,
            )
        }
    }

    private suspend fun <T> executeWithCookieTokenRetry(
        account: MiyousheAccount,
        initialCreds: MiyousheCredentials,
        block: suspend (MiyousheCredentials) -> T,
    ): T {
        var creds = initialCreds
        if (creds.cookieToken.isBlank() && creds.stoken.isNotBlank()) {
            creds = refreshCookieTokenIfPossible(account, creds)
        }
        return try {
            block(creds)
        } catch (err: MiyousheApiException) {
            if (err.kind == MiyousheApiException.Kind.COOKIE_EXPIRED && creds.stoken.isNotBlank()) {
                val refreshed = refreshCookieTokenIfPossible(account, creds)
                if (refreshed.cookieToken.isNotBlank() && refreshed.cookieToken != creds.cookieToken) {
                    return block(refreshed)
                }
            }
            throw err
        }
    }

    private suspend fun refreshCookieTokenIfPossible(
        account: MiyousheAccount,
        creds: MiyousheCredentials,
    ): MiyousheCredentials {
        val newToken = apiClient.fetchCookieTokenBySToken(
            stoken = creds.stoken,
            mid = creds.mid,
            uid = creds.accountId.ifBlank { account.id },
        ).getOrDefault("")
        if (newToken.isBlank()) return creds
        val updated = creds.copy(cookieToken = newToken)
        val withRaw = updated.copy(rawCookie = MiyousheCookieParser.buildRecordCookieHeader(updated))
        try {
            // Only persist refreshed credentials if the account has not been deleted concurrently
            if (accountDao.getAccount(account.id) != null) {
                credentialStore.saveCredentials(account.id, withRaw)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
        }
        return withRaw
    }

    private suspend fun requireActiveAccountAndCreds(): Pair<MiyousheAccount, MiyousheCredentials> {
        val account = accountDao.getActiveAccount()?.toDomain()
            ?: throw MiyousheApiException(
                kind = MiyousheApiException.Kind.NOT_LOGGED_IN,
                message = "尚未登录米游社账号",
            )
        val creds = credentialStore.loadCredentials(account.id)
            ?: throw MiyousheApiException(
                kind = MiyousheApiException.Kind.COOKIE_EXPIRED,
                message = "本地加密凭证缺失，请重新登录米游社",
            )
        return account to creds
    }

    companion object {
        private const val DAILY_NOTE_THROTTLE_MS = 300_000L // 5 minutes (local resin estimator ticks continuously)
        private const val BOX_THROTTLE_MS = 180_000L // 3 minutes
        private const val CHRONICLE_THROTTLE_MS = 180_000L // 3 minutes
        private const val SIGN_STATUS_THROTTLE_MS = 120_000L // 2 minutes
        private const val DIARY_THROTTLE_MS = 180_000L // 3 minutes
    }
}
