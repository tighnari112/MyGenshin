package com.mygenshin.core.model

import kotlinx.serialization.Serializable

@Serializable
data class GenshinGameRole(
    val gameUid: String,
    val server: String, // cn_gf01 (天空岛) / cn_qd01 (世界树)
    val serverName: String,
    val nickname: String,
    val level: Int,
    val isChosen: Boolean = false,
)

@Serializable
data class MiyousheAccount(
    val id: String, // Miyoushe account uid (aid/ltuid)
    val mid: String = "",
    val nickname: String = "",
    val activeGameUid: String,
    val activeServer: String,
    val activeServerName: String,
    val activeRoleNickname: String,
    val activeRoleLevel: Int,
    val roles: List<GenshinGameRole> = emptyList(),
    val isSelected: Boolean = false,
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class MiyousheCredentials(
    val accountId: String,
    val mid: String = "",
    val stoken: String = "",
    val ltoken: String = "",
    val cookieToken: String = "",
    val rawCookie: String = "",
)

@Serializable
data class QrLoginSession(
    val ticket: String,
    val url: String,
    val deviceId: String,
)

sealed interface QrLoginPollResult {
    data object WaitingForScan : QrLoginPollResult
    data object ScannedWaitingConfirm : QrLoginPollResult
    data class Confirmed(
        val accountId: String,
        val gameToken: String = "",
        val stoken: String = "",
        val mid: String = "",
        val rawCookie: String = "",
    ) : QrLoginPollResult
    data object Expired : QrLoginPollResult
    data class Failed(val message: String) : QrLoginPollResult
}

@Serializable
data class ExpeditionInfo(
    val avatarSideIcon: String,
    val status: String, // Ongoing / Finished
    val remainedTimeSeconds: Long,
)

@Serializable
data class DailyNote(
    val gameUid: String,
    val currentResin: Int,
    val maxResin: Int = 200,
    val resinRecoveryTimeSeconds: Long,
    val finishedTaskNum: Int,
    val totalTaskNum: Int = 4,
    val isExtraTaskRewardReceived: Boolean = false,
    val remainResinDiscountNum: Int = 3,
    val resinDiscountNumLimit: Int = 3,
    val currentExpeditionNum: Int = 0,
    val maxExpeditionNum: Int = 5,
    val expeditions: List<ExpeditionInfo> = emptyList(),
    val currentHomeCoin: Int = 0,
    val maxHomeCoin: Int = 2400,
    val homeCoinRecoveryTimeSeconds: Long = 0L,
    val transformerObtained: Boolean = false,
    val transformerReached: Boolean = false,
    val transformerRecoveryText: String = "",
    val transformerRecoverySeconds: Long = 0L,
    val fetchedAtMillis: Long = 0L,
)

data class LiveDailyNoteEstimate(
    val currentResin: Int,
    val maxResin: Int,
    val remainingResinSeconds: Long,
    val estimatedFullAtMillis: Long,
    val isResinFull: Boolean,
    val resinRecoverySummary: String,
    val currentHomeCoin: Int,
    val maxHomeCoin: Int,
    val remainingHomeCoinSeconds: Long,
    val syncedAgoText: String,
)

@Serializable
data class SignInAward(
    val name: String,
    val count: Int,
    val icon: String = "",
)

@Serializable
data class SignInStatus(
    val gameUid: String,
    val isSignedToday: Boolean,
    val totalSignDays: Int,
    val missedDays: Int = 0,
    val todayDate: String = "",
    val todayAward: SignInAward? = null,
    val message: String = "",
    val needsVerification: Boolean = false,
    val updatedAtMillis: Long = 0L,
)

data class SignInResult(
    val success: Boolean,
    val alreadySigned: Boolean = false,
    val message: String,
    val status: SignInStatus? = null,
    val needsVerification: Boolean = false,
    val challenge: GeetestChallenge? = null,
)

data class AutoSignInPrefs(
    val enabled: Boolean = false,
    val lastRunAtMillis: Long = 0L,
    val lastRunDate: String = "",
    val lastResultSummary: String = "",
)

@Serializable
data class OwnedWeapon(
    val id: Int,
    val name: String,
    val icon: String,
    val rarity: Rarity,
    val weaponType: WeaponType,
    val level: Int,
    val promoteLevel: Int,
    val affixLevel: Int, // 1..5
    val mainStatLabel: String = "",
    val mainStatValue: String = "",
    val subStatLabel: String = "",
    val subStatValue: String = "",
)

@Serializable
data class OwnedArtifactSubStat(
    val propName: String,
    val value: String,
    val times: Int = 0,
)

@Serializable
data class OwnedArtifact(
    val id: Int,
    val pos: Int, // 1..5 (Flower, Plume, Sands, Goblet, Circlet)
    val posName: String,
    val name: String,
    val setName: String,
    val icon: String,
    val rarity: Rarity,
    val level: Int,
    val mainPropName: String = "",
    val mainPropValue: String = "",
    val subStats: List<OwnedArtifactSubStat> = emptyList(),
)

@Serializable
data class OwnedSkillLevel(
    val skillId: Int,
    val name: String,
    val icon: String,
    val level: Int,
    val isActive: Boolean = true,
)

@Serializable
data class OwnedCharacter(
    val gameUid: String,
    val id: Int,
    val name: String,
    val element: ElementType?,
    val weaponType: WeaponType,
    val rarity: Rarity,
    val level: Int,
    val fetter: Int,
    val activedConstellationNum: Int,
    val icon: String,
    val weapon: OwnedWeapon? = null,
    val artifacts: List<OwnedArtifact> = emptyList(),
    val skills: List<OwnedSkillLevel> = emptyList(),
    val hasFullDetail: Boolean = false,
    val fetchedAtMillis: Long = 0L,
)

@Serializable
data class WorldExplorationSummary(
    val id: Int,
    val name: String,
    val explorationPercentage: Int, // 0..1000 (divide by 10 for %)
    val level: Int,
    val icon: String,
)

@Serializable
data class AbyssFloorSummary(
    val index: Int,
    val star: Int,
    val maxStar: Int,
    val isUnlock: Boolean,
)

@Serializable
data class SpiralAbyssRecord(
    val scheduleId: Int,
    val scheduleType: Int, // 1 = current, 2 = previous
    val startTime: Long,
    val endTime: Long,
    val totalBattleTimes: Int,
    val totalWinTimes: Int,
    val maxFloor: String,
    val totalStar: Int,
    val floors: List<AbyssFloorSummary> = emptyList(),
)

@Serializable
data class BattleChronicle(
    val gameUid: String,
    val activeDayNumber: Int = 0,
    val achievementNumber: Int = 0,
    val avatarNumber: Int = 0,
    val wayPointNumber: Int = 0,
    val domainNumber: Int = 0,
    val spiralAbyssLabel: String = "",
    val roleCombatSummary: String = "",
    val worldExplorations: List<WorldExplorationSummary> = emptyList(),
    val currentAbyss: SpiralAbyssRecord? = null,
    val previousAbyss: SpiralAbyssRecord? = null,
    val fetchedAtMillis: Long = 0L,
)

@Serializable
data class GeetestChallenge(
    val gt: String,
    val challenge: String,
    val newCaptcha: Boolean = true,
    val useBbsEndpoint: Boolean = false,
    val challengePath: String = "",
    val userAgent: String = "",
    val webCookieHeader: String = "",
)

@Serializable
data class GeetestValidation(
    val challenge: String,
    val validate: String,
    val seccode: String,
)

class MiyousheApiException(
    val kind: Kind,
    val retcode: Int = 0,
    override val message: String,
) : Exception(message) {
    enum class Kind {
        NOT_LOGGED_IN,
        COOKIE_EXPIRED,
        VERIFICATION_REQUIRED,
        RATE_LIMITED,
        NO_GENSHIN_ROLE,
        NETWORK_OR_API_ERROR,
    }
}

enum class PassportOperation { SEND_SMS, SMS_LOGIN, PASSWORD_LOGIN }

// Short-lived login data. Never serialize, persist or include in diagnostics.
class PassportRequest(
    val operation: PassportOperation,
    val account: String,
    val secret: String = "",
    val proof: PassportProof? = null,
)

class PassportChallenge(
    val sessionId: String,
    val captchaId: String,
    val riskType: String,
) : Exception("请完成米游社安全验证")

class PassportProof(val sessionId: String, val validationJson: String)
