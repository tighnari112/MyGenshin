package com.mygenshin.app.data

import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.model.AiChatRepository
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.GenUiActionOutcome
import com.mygenshin.core.model.GenUiClientAction
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WikiRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Controlled host-level action dispatcher for Generative UI surfaces.
 *
 * Security invariants:
 * - Only whitelisted actions are executed.
 * - Every `write.*` action requires `confirmedByUser == true` (refused otherwise).
 * - All entity references are resolved against local Room/Wiki data before navigation or persistence.
 */
class AppGenUiActionDispatcher(
    private val wikiDao: WikiDao,
    private val buildPlanDao: BuildPlanDao,
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
    private val aiChatRepository: AiChatRepository,
    private val onOpenCharacterDetail: (characterId: String) -> Unit,
    private val onOpenWeaponDetail: (weaponId: Int) -> Unit,
    private val onOpenBuildPlans: () -> Unit,
    private val onOpenGacha: () -> Unit,
    private val onSendFollowUpPrompt: (prompt: String) -> Unit,
) : GenUiActionDispatcher {

    override suspend fun dispatchVerified(
        action: GenUiClientAction,
        confirmedByUser: Boolean,
    ): GenUiActionOutcome {
        if (action.name in GenUiCatalogRegistry.WRITE_ACTION_NAMES && !confirmedByUser) {
            return GenUiActionOutcome(ok = false, message = "写入操作必须经用户弹窗明确确认")
        }

        val ctx = action.context
        return when (action.name) {
            "nav.character" -> {
                val query = ctx.str("characterId").ifBlank { ctx.str("characterName") }
                val chars = wikiDao.observeCharacters().first().map { it.toDomain() }
                val matched = chars.firstOrNull {
                    it.id == query || it.name.equals(query, ignoreCase = true) ||
                        GenshinTextFormatter.matchesSearch(query, it.name, it.route)
                }
                if (matched != null) {
                    onOpenCharacterDetail(matched.id)
                    GenUiActionOutcome(ok = true)
                } else {
                    GenUiActionOutcome(ok = false, message = "图鉴中未找到角色：$query")
                }
            }
            "nav.weapon" -> {
                val query = ctx.str("weaponId").ifBlank { ctx.str("weaponName") }
                val weapons = wikiDao.observeWeapons().first().map { it.toDomain() }
                val idNum = query.toIntOrNull()
                val matched = weapons.firstOrNull {
                    (idNum != null && it.id == idNum) || it.name.equals(query, ignoreCase = true) ||
                        GenshinTextFormatter.matchesSearch(query, it.name, it.route)
                }
                if (matched != null) {
                    onOpenWeaponDetail(matched.id)
                    GenUiActionOutcome(ok = true)
                } else {
                    GenUiActionOutcome(ok = false, message = "图鉴中未找到武器：$query")
                }
            }
            "nav.build_plan" -> {
                onOpenBuildPlans()
                GenUiActionOutcome(ok = true)
            }
            "nav.gacha" -> {
                onOpenGacha()
                GenUiActionOutcome(ok = true)
            }
            "chat.send_prompt" -> {
                val prompt = ctx.str("prompt")
                if (prompt.isBlank()) {
                    GenUiActionOutcome(ok = false, message = "追问内容为空")
                } else {
                    onSendFollowUpPrompt(prompt)
                    GenUiActionOutcome(ok = true)
                }
            }
            "write.save_team" -> handleSaveTeam(ctx)
            "write.add_character_plan" -> handleAddCharacterPlan(ctx)
            "write.add_weapon_plan" -> handleAddWeaponPlan(ctx)
            "artifact.open" -> GenUiActionOutcome(ok = false, message = "全屏隔离 Artifact 视图将在 Phase G4 启用")
            else -> GenUiActionOutcome(ok = false, message = "不支持的动作：${action.name}")
        }
    }

    private suspend fun handleSaveTeam(ctx: JsonObject): GenUiActionOutcome {
        val title = ctx.str("title").ifBlank { "推荐配队" }
        val wikiChars = wikiDao.observeCharacters().first().map { it.toDomain() }
        val membersArr = ctx["members"] as? JsonArray ?: JsonArray(emptyList())
        val members = membersArr.take(4).mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> {
                    val name = el.contentOrNull?.trim().orEmpty()
                    if (name.isEmpty()) return@mapNotNull null
                    val matched = wikiChars.firstOrNull {
                        it.name.equals(name, ignoreCase = true) || GenshinTextFormatter.matchesSearch(name, it.name, it.route)
                    }
                    AiTeamMemberSuggestion(
                        name = matched?.name ?: name,
                        element = matched?.element,
                        rarity = matched?.rarity ?: Rarity.FIVE,
                        icon = matched?.icon.orEmpty(),
                        verifiedCharacterId = matched?.id,
                        isVerified = matched != null,
                    )
                }
                is JsonObject -> {
                    val name = el.str("name")
                    if (name.isEmpty()) return@mapNotNull null
                    val matched = wikiChars.firstOrNull {
                        it.name.equals(name, ignoreCase = true) || GenshinTextFormatter.matchesSearch(name, it.name, it.route)
                    }
                    AiTeamMemberSuggestion(
                        name = matched?.name ?: name,
                        roleLabel = el.str("role", "roleLabel"),
                        weaponName = el.str("weapon", "weaponName"),
                        artifactSet = el.str("artifact", "artifactSet"),
                        element = matched?.element,
                        rarity = matched?.rarity ?: Rarity.FIVE,
                        icon = matched?.icon.orEmpty(),
                        verifiedCharacterId = matched?.id,
                        isVerified = matched != null,
                    )
                }
                else -> null
            }
        }
        if (members.isEmpty()) {
            return GenUiActionOutcome(ok = false, message = "配队成员为空，无法保存")
        }
        val tags = (ctx["tags"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        aiChatRepository.saveTeamPlan(
            AiTeamSuggestion(
                title = title,
                subtitle = ctx.str("subtitle"),
                members = members,
                rotation = ctx.str("rotation"),
                substitutes = ctx.str("substitutes"),
                tags = tags,
            ),
        )
        return GenUiActionOutcome(
            ok = true,
            message = "已收藏配队：$title",
            completedKey = "write.save_team:$title",
        )
    }

    private suspend fun handleAddCharacterPlan(ctx: JsonObject): GenUiActionOutcome {
        val query = ctx.str("characterId", "characterName", "query")
        val chars = wikiDao.observeCharacters().first().map { it.toDomain() }
        val summary = chars.firstOrNull {
            it.id == query || it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, it.route)
        } ?: return GenUiActionOutcome(ok = false, message = "图鉴中未找到角色：$query")

        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return GenUiActionOutcome(ok = false, message = "未能获取「${summary.name}」的突破材料详情")

        val fromLv = (ctx.int("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (ctx.int("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val fromN = (ctx.int("from_normal", "fromNormal") ?: 1).coerceIn(1, 10)
        val toN = (ctx.int("to_normal", "toNormal") ?: 9).coerceIn(fromN, 10)
        val fromE = (ctx.int("from_skill", "fromSkill") ?: 1).coerceIn(1, 10)
        val toE = (ctx.int("to_skill", "toSkill") ?: 9).coerceIn(fromE, 10)
        val fromQ = (ctx.int("from_burst", "fromBurst") ?: 1).coerceIn(1, 10)
        val toQ = (ctx.int("to_burst", "toBurst") ?: 9).coerceIn(fromQ, 10)

        val allMaterials = wikiDao.observeMaterials().first().map { it.toDomain() }.associateBy { it.id }
        val reqs = BuildPlanCalculator.calculateCharacterRequirements(
            detail = detail,
            fromLevel = fromLv,
            toLevel = toLv,
            fromNormal = fromN,
            toNormal = toN,
            fromSkill = fromE,
            toSkill = toE,
            fromBurst = fromQ,
            toBurst = toQ,
            materials = allMaterials,
        )
        val existing = buildPlanDao.findByTarget(BuildPlanTargetType.CHARACTER.name, summary.id)
        buildPlanRepository.upsertPlan(
            BuildPlan(
                id = existing?.id ?: 0L,
                targetType = BuildPlanTargetType.CHARACTER,
                targetId = summary.id,
                targetName = summary.name,
                targetIcon = summary.icon,
                rarity = summary.rarity,
                element = summary.element,
                currentLevel = fromLv,
                targetLevel = toLv,
                currentNormalLevel = fromN,
                targetNormalLevel = toN,
                currentSkillLevel = fromE,
                targetSkillLevel = toE,
                currentBurstLevel = fromQ,
                targetBurstLevel = toQ,
                requirements = reqs,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
        return GenUiActionOutcome(
            ok = true,
            message = "已将「${summary.name}」加入养成计划",
            completedKey = "write.add_character_plan:${summary.name}",
        )
    }

    private suspend fun handleAddWeaponPlan(ctx: JsonObject): GenUiActionOutcome {
        val query = ctx.str("weaponId", "weaponName", "query")
        val weapons = wikiDao.observeWeapons().first().map { it.toDomain() }
        val idNum = query.toIntOrNull()
        val summary = weapons.firstOrNull {
            (idNum != null && it.id == idNum) || it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, it.route)
        } ?: return GenUiActionOutcome(ok = false, message = "图鉴中未找到武器：$query")

        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return GenUiActionOutcome(ok = false, message = "未能获取「${summary.name}」的突破材料详情")

        val fromLv = (ctx.int("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (ctx.int("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val allMaterials = wikiDao.observeMaterials().first().map { it.toDomain() }.associateBy { it.id }
        val reqs = BuildPlanCalculator.calculateWeaponRequirements(detail, fromLv, toLv, allMaterials)
        val existing = buildPlanDao.findByTarget(BuildPlanTargetType.WEAPON.name, summary.id.toString())
        buildPlanRepository.upsertPlan(
            BuildPlan(
                id = existing?.id ?: 0L,
                targetType = BuildPlanTargetType.WEAPON,
                targetId = summary.id.toString(),
                targetName = summary.name,
                targetIcon = summary.icon,
                rarity = summary.rarity,
                element = null,
                currentLevel = fromLv,
                targetLevel = toLv,
                requirements = reqs,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
        return GenUiActionOutcome(
            ok = true,
            message = "已将「${summary.name}」加入养成计划",
            completedKey = "write.add_weapon_plan:${summary.name}",
        )
    }

    private fun JsonObject.str(vararg keys: String): String =
        keys.firstNotNullOfOrNull { (this[it] as? JsonPrimitive)?.contentOrNull }?.trim().orEmpty()

    private fun JsonObject.int(vararg keys: String): Int? =
        keys.firstNotNullOfOrNull { (this[it] as? JsonPrimitive)?.intOrNull }
}
