package com.mygenshin.core.model

import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    fun observeAccounts(): Flow<List<MiyousheAccount>>
    fun observeActiveAccount(): Flow<MiyousheAccount?>

    /** Returns null after sending an SMS, or the bound account after login. */
    suspend fun submitPassport(request: PassportRequest): Result<MiyousheAccount?>
    suspend fun generateGachaUrl(accountId: String, gameUid: String): Result<String>

    suspend fun startQrLogin(): Result<QrLoginSession>
    suspend fun pollQrLogin(session: QrLoginSession): QrLoginPollResult
    suspend fun completeQrLogin(
        accountId: String,
        gameToken: String = "",
        stoken: String = "",
        mid: String = "",
        rawCookie: String = "",
    ): Result<MiyousheAccount>
    suspend fun loginWithCookie(rawCookie: String): Result<MiyousheAccount>

    suspend fun selectAccount(accountId: String)
    suspend fun selectGameRole(accountId: String, gameUid: String)
    suspend fun removeAccount(accountId: String)
}

interface PlayerDataRepository {
    fun observeDailyNote(gameUid: String): Flow<DailyNote?>
    fun observeOwnedCharacters(gameUid: String): Flow<List<OwnedCharacter>>
    fun observeOwnedCharacter(gameUid: String, characterId: Int): Flow<OwnedCharacter?>
    fun observeBattleChronicle(gameUid: String): Flow<BattleChronicle?>

    suspend fun refreshDailyNote(force: Boolean = false): Result<DailyNote>
    suspend fun refreshOwnedCharacters(force: Boolean = false): Result<List<OwnedCharacter>>
    suspend fun refreshOwnedCharacterDetail(characterId: Int): Result<OwnedCharacter>
    suspend fun refreshBattleChronicle(force: Boolean = false): Result<BattleChronicle>

    suspend fun createVerification(): Result<GeetestChallenge>
    suspend fun verifyVerification(
        validation: GeetestValidation,
        useBbsEndpoint: Boolean = false,
    ): Result<String>

    suspend fun getSignInStatus(force: Boolean = false): Result<SignInStatus>
    suspend fun performSignIn(geetestValidation: GeetestValidation? = null): Result<SignInResult>
    suspend fun performAutoSignInAllAccounts(): List<Pair<MiyousheAccount, SignInResult>>

    suspend fun getTravelerDiarySummary(
        month: Int = 0,
        force: Boolean = false,
    ): Result<TravelerDiarySummary> = Result.failure(UnsupportedOperationException("当前环境不支持旅行者札记"))

    suspend fun getTravelerDiaryDetail(
        month: Int,
        type: TravelerDiaryDetailType,
        page: Int = 1,
    ): Result<TravelerDiaryDetailPage> = Result.failure(UnsupportedOperationException("当前环境不支持旅行者札记明细"))
}
