package com.mygenshin.app.data

import com.mygenshin.app.data.ptc.PtcAccountBoxTools
import com.mygenshin.app.data.ptc.PtcCalcAndWriteTools
import com.mygenshin.app.data.ptc.PtcCommunityTools
import com.mygenshin.app.data.ptc.PtcUiToolHandler
import com.mygenshin.app.data.ptc.PtcWikiTools
import com.mygenshin.app.data.ptc.TurnWikiSnapshot
import com.mygenshin.app.data.ptc.ptcError
import com.mygenshin.app.data.ptc.ptcJson
import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.EnkaRepository
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.network.BwikiApiClient
import com.mygenshin.core.network.MiyousheCommunityClient
import com.mygenshin.core.network.SnapMetadataApiClient
import com.mygenshin.core.ptc.GsPtcWritePolicy
import com.mygenshin.core.ptc.PtcHostToolOutcome
import com.mygenshin.core.ptc.PtcToolBridge
import com.mygenshin.core.ptc.PtcWriteAuthorization
import kotlinx.serialization.json.jsonObject

/**
 * Host implementation backing the `gs.*` SDK inside the QuickJS-NG PTC sandbox.
 *
 * All local credentials (Cookies, STokens, API Keys) are strictly inaccessible from this host.
 * Write methods (`plan.addCharacterPlan`, `plan.addWeaponPlan`, `team.save`) are only permitted
 * when the corresponding scope is explicitly unlocked for the current user turn via [GsPtcWritePolicy].
 */
class GenshinPtcToolHost(
    private val accountDao: AccountDao,
    private val playerCacheDao: PlayerCacheDao,
    private val wikiDao: WikiDao,
    private val buildPlanDao: BuildPlanDao,
    private val gachaDao: GachaDao,
    private val enkaDao: EnkaDao,
    private val aiDao: AiDao,
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
    private val enkaRepository: EnkaRepository,
    private val playerDataRepository: PlayerDataRepository,
    private val snapClient: SnapMetadataApiClient = SnapMetadataApiClient(),
    private val bwikiClient: BwikiApiClient = BwikiApiClient(),
    private val communityClient: MiyousheCommunityClient = MiyousheCommunityClient(),
) {
    suspend fun loadWikiIndex(): GenUiWikiIndex = TurnWikiSnapshot(wikiDao).index()

    // A legacy Boolean carries neither tool scope nor overwrite intent. Fail closed.
    @Suppress("UNUSED_PARAMETER")
    suspend fun createBridge(
        allowWrite: Boolean,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
        onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit = { _, _ -> },
    ): PtcToolBridge = createBridge(GsPtcWritePolicy.authorize(""), budget, onUiEnvelope)

    suspend fun createBridge(
        authorization: PtcWriteAuthorization,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
        onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit = { _, _ -> },
    ): PtcToolBridge {
        val account = accountDao.getActiveAccount()?.toDomain()
        val enka = EnkaProfileResolver(enkaDao, account?.activeGameUid, enkaRepository::fetchShowcase)
        val snapshot = TurnWikiSnapshot(wikiDao)
        val ui = PtcUiToolHandler(snapshot, budget, onUiEnvelope)
        val accountTools = PtcAccountBoxTools(
            account, enka, snapshot, playerCacheDao, gachaDao, playerDataRepository, wikiRepository,
        )
        val wiki = PtcWikiTools(snapshot, wikiDao, wikiRepository, snapClient, account, enka, playerCacheDao)
        val community = PtcCommunityTools(bwikiClient, communityClient)
        val calc = PtcCalcAndWriteTools(snapshot, authorization, wikiRepository, buildPlanDao, buildPlanRepository, aiDao)
        return object : PtcToolBridge {
            override suspend fun invoke(toolName: String, argsJson: String): PtcHostToolOutcome {
                if (GsPtcWritePolicy.isWriteTool(toolName) && !authorization.allows(toolName)) {
                    return ptcError(
                        "写入被拒绝：用户本次对话未明确要求写入本地数据。请保持只读，改用 gs.ui.emit() 输出交互卡片由用户手动确认写入。",
                        "已拦截未授权写入 ($toolName)",
                        isWrite = true,
                    )
                }
                val args = runCatching { ptcJson.parseToJsonElement(argsJson).jsonObject }.getOrNull()
                if (toolName.startsWith("ui.")) return ui.dispatch(toolName, args)
                val outcome = when (toolName) {
                    "account.getActive" -> accountTools.accountGetActive()
                    "account.getDailyNote" -> accountTools.accountGetDailyNote()
                    "account.getSignInStatus" -> accountTools.accountGetSignInStatus()
                    "box.list" -> accountTools.boxList(args)
                    "box.getCharacter" -> accountTools.boxGetCharacter(args)
                    "box.getEnkaShowcase" -> accountTools.boxGetEnkaShowcase(args)
                    "box.getEnkaCharacter" -> accountTools.boxGetEnkaCharacter(args)
                    "box.evaluateArtifacts" -> accountTools.boxEvaluateArtifacts(args)
                    "wiki.search" -> wiki.search(args)
                    "wiki.getCharacter" -> wiki.getCharacter(args)
                    "wiki.getCharacterMultipliers" -> wiki.getCharacterMultipliers(args)
                    "wiki.getWeapon" -> wiki.getWeapon(args)
                    "wiki.getArtifact" -> wiki.getArtifact(args)
                    "wiki.getDailyDomains" -> wiki.getDailyDomains(args)
                    "wiki.getEvents" -> wiki.getEvents()
                    "wiki.searchGlossary" -> wiki.searchGlossary(args)
                    "wiki.searchEncyclopedia" -> community.searchEncyclopedia(args)
                    "wiki.getEncyclopediaPage" -> community.getEncyclopediaPage(args)
                    "wiki.searchObc" -> community.searchObc(args)
                    "wiki.getObcEntry" -> community.getObcEntry(args)
                    "community.searchAll" -> community.searchAll(args)
                    "community.searchPosts" -> community.searchPosts(args)
                    "community.getPost" -> community.getPost(args)
                    "calc.characterStats" -> calc.characterStats(args)
                    "calc.weaponStats" -> calc.weaponStats(args)
                    "calc.buildMaterials" -> calc.buildMaterials(args)
                    "calc.artifactCritValue" -> calc.artifactCritValue(args)
                    "calc.damageExpectation" -> calc.damageExpectation(args)
                    "calc.compareBuilds" -> calc.compareBuilds(args)
                    "calc.reactionTable" -> calc.reactionTable(args)
                    "calc.wishPlan" -> calc.wishPlan(args)
                    "chronicle.getOverview" -> accountTools.chronicleGetOverview()
                    "chronicle.getAbyss" -> accountTools.chronicleGetAbyss(args)
                    "plan.list" -> calc.planList()
                    "plan.addCharacterPlan" -> calc.planAddCharacter(args)
                    "plan.addWeaponPlan" -> calc.planAddWeapon(args)
                    "gacha.getStats" -> accountTools.gachaGetStats(args)
                    "team.listSaved" -> calc.teamListSaved()
                    "team.save" -> calc.teamSave(args)
                    else -> ptcError("未知本地工具: $toolName", "未知工具 $toolName")
                }
                if (!outcome.isError) ui.recordSource(toolName)
                return outcome
            }
        }
    }
}
