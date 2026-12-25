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
import com.mygenshin.core.network.MiyousheApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MiyoushePlayerDataRepositoryImpl(
    private val accountDao: AccountDao,
    private val playerCacheDao: PlayerCacheDao,
    private val credentialStore: SecureCredentialStore,
    private val apiClient: MiyousheApiClient,
) : PlayerDataRepository {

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

    override suspend fun refreshDailyNote(force: Boolean): Result<DailyNote> = runCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val cached = playerCacheDao.getDailyNote(account.activeGameUid)
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAtMillis < DAILY_NOTE_THROTTLE_MS) {
            cached.toDomain()?.let { return@runCatching it }
        }
        val fresh = apiClient.getDailyNote(creds, account.activeGameUid, account.activeServer)
        playerCacheDao.upsertDailyNote(fresh.toCacheEntity())
        fresh
    }

    override suspend fun refreshOwnedCharacters(force: Boolean): Result<List<OwnedCharacter>> = runCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val existingEntities = playerCacheDao.getOwnedCharacters(account.activeGameUid)
        val existingById = existingEntities.mapNotNull { it.toDomain() }.associateBy { it.id }
        val latestFetch = existingEntities.maxOfOrNull { it.fetchedAtMillis } ?: 0L
        val now = System.currentTimeMillis()
        if (!force && existingById.isNotEmpty() && now - latestFetch < BOX_THROTTLE_MS) {
            return@runCatching existingById.values.sortedWith(
                compareByDescending<OwnedCharacter> { it.level }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.activedConstellationNum },
            )
        }

        val summaries = apiClient.getCharacterList(creds, account.activeGameUid, account.activeServer)
        val merged = summaries.map { fresh ->
            val old = existingById[fresh.id]
            if (old != null && old.hasFullDetail) {
                fresh.copy(
                    weapon = fresh.weapon ?: old.weapon,
                    artifacts = old.artifacts,
                    skills = old.skills,
                    hasFullDetail = true,
                )
            } else {
                fresh
            }
        }
        playerCacheDao.upsertOwnedCharacters(merged.map { it.toEntity() })
        merged
    }

    override suspend fun refreshOwnedCharacterDetail(characterId: Int): Result<OwnedCharacter> = runCatching {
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

    override suspend fun refreshBattleChronicle(force: Boolean): Result<BattleChronicle> = runCatching {
        val (account, creds) = requireActiveAccountAndCreds()
        val cached = playerCacheDao.getBattleChronicle(account.activeGameUid)
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAtMillis < CHRONICLE_THROTTLE_MS) {
            cached.toDomain()?.let { return@runCatching it }
        }
        val fresh = apiClient.getBattleChronicle(creds, account.activeGameUid, account.activeServer)
        playerCacheDao.upsertBattleChronicle(fresh.toCacheEntity())
        fresh
    }

    override suspend fun createVerification(): Result<GeetestChallenge> = runCatching {
        val (_, creds) = requireActiveAccountAndCreds()
        apiClient.createVerification(creds)
    }

    override suspend fun verifyVerification(
        validation: GeetestValidation,
        useBbsEndpoint: Boolean,
    ): Result<String> = runCatching {
        val (_, creds) = requireActiveAccountAndCreds()
        apiClient.verifyVerification(
            credentials = creds,
            validation = validation,
            useBbsEndpoint = useBbsEndpoint,
        )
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
    }
}
