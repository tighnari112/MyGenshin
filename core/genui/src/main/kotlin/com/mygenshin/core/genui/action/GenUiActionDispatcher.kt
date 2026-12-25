package com.mygenshin.core.genui.action

import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.model.GenUiActionOutcome
import com.mygenshin.core.model.GenUiClientAction
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-time interaction proof minted ONLY by real Compose UI gesture callbacks.
 * JS scripts, PTC code, and wire envelopes cannot construct or forge this token.
 */
class UserInteractionToken internal constructor(
    val tokenId: String,
    val surfaceId: String,
    val sourceComponentId: String,
    val issuedAtMillis: Long,
) {
    private val consumed = AtomicBoolean(false)

    internal fun consume(): Boolean = consumed.compareAndSet(false, true)

    fun isConsumed(): Boolean = consumed.get()

    companion object {
        internal fun mintFromUiGesture(
            surfaceId: String,
            sourceComponentId: String,
        ): UserInteractionToken = UserInteractionToken(
            tokenId = UUID.randomUUID().toString(),
            surfaceId = surfaceId,
            sourceComponentId = sourceComponentId,
            issuedAtMillis = System.currentTimeMillis(),
        )
    }
}

sealed interface ActionVerificationResult {
    data object Valid : ActionVerificationResult
    data class Rejected(val reason: String) : ActionVerificationResult
}

/**
 * Enforces all 5 mandatory security checks before any GenUI action reaches the host dispatcher:
 * 1. Surface exists and is not deleted
 * 2. Source component exists in that surface AND declares the requested action
 * 3. Action name is whitelisted in [GenUiCatalogRegistry.ALLOWED_ACTION_NAMES]
 * 4. Required context arguments are present and structurally valid
 * 5. Valid, unconsumed [UserInteractionToken] minted from a real UI gesture for this exact component
 */
object GenUiActionValidator {

    private const val TOKEN_MAX_AGE_MS = 30_000L

    fun verify(
        surface: GenUiLiveSurfaceState?,
        action: GenUiClientAction,
        token: UserInteractionToken?,
        nowMillis: Long = System.currentTimeMillis(),
    ): ActionVerificationResult {
        if (surface == null || !surface.isReadyToRender) {
            return ActionVerificationResult.Rejected("目标 Surface 不存在或未就绪")
        }
        if (surface.surfaceId != action.surfaceId) {
            return ActionVerificationResult.Rejected("Action surfaceId 与目标 Surface 不匹配")
        }
        if (action.name !in GenUiCatalogRegistry.ALLOWED_ACTION_NAMES) {
            return ActionVerificationResult.Rejected("未授权的动作类型：${action.name}")
        }
        val component = surface.componentsById[action.sourceComponentId]
            ?: return ActionVerificationResult.Rejected("来源组件不存在：${action.sourceComponentId}")

        val declaredNames = extractDeclaredEventNames(component.props, component.component)
        if (action.name !in declaredNames) {
            return ActionVerificationResult.Rejected("组件 ${action.sourceComponentId} 未声明动作 ${action.name}")
        }

        if (token == null) {
            return ActionVerificationResult.Rejected("缺少真实用户交互凭证")
        }
        if (token.surfaceId != action.surfaceId || token.sourceComponentId != action.sourceComponentId) {
            return ActionVerificationResult.Rejected("交互凭证与触发组件不匹配")
        }
        if (nowMillis - token.issuedAtMillis > TOKEN_MAX_AGE_MS) {
            return ActionVerificationResult.Rejected("交互凭证已过期")
        }
        if (!token.consume()) {
            return ActionVerificationResult.Rejected("交互凭证不可重复使用")
        }

        val argError = validateActionArgs(action.name, action.context)
        if (argError != null) {
            return ActionVerificationResult.Rejected(argError)
        }
        return ActionVerificationResult.Valid
    }

    private fun extractDeclaredEventNames(props: JsonObject, componentType: String): Set<String> {
        val result = LinkedHashSet<String>()
        val actionObj = props["action"] as? JsonObject
        val eventName = ((actionObj?.get("event") as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
        if (!eventName.isNullOrBlank()) result += eventName
        if (componentType == "CanvasView") {
            collectCanvasLayerActionNames(props["layers"], result)
        }
        // Implicit built-in safe read-only navigation on verified domain cards
        when (componentType) {
            "GsCharacterBadge", "GsCharacterCard", "GsTeamRoster" -> result += "nav.character"
            "GsWeaponBadge" -> result += "nav.weapon"
            "ArtifactCard" -> result += "artifact.open"
        }
        return result
    }

    private fun collectCanvasLayerActionNames(layersEl: kotlinx.serialization.json.JsonElement?, out: MutableSet<String>) {
        val arr = layersEl as? kotlinx.serialization.json.JsonArray ?: return
        arr.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val evName = (((obj["action"] as? JsonObject)?.get("event") as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
            if (!evName.isNullOrBlank()) out += evName
            collectCanvasLayerActionNames(obj["layers"], out)
        }
    }

    private fun validateActionArgs(actionName: String, ctx: JsonObject): String? {
        fun str(key: String): String = (ctx[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
        return when (actionName) {
            "nav.character" -> if (str("characterId").isBlank() && str("characterName").isBlank()) "缺少角色标识" else null
            "nav.weapon" -> if (str("weaponId").isBlank() && str("weaponName").isBlank()) "缺少武器标识" else null
            "chat.send_prompt" -> if (str("prompt").isBlank()) "追问内容为空" else null
            "write.save_team" -> if (str("title").isBlank()) "配队标题为空" else null
            "write.add_character_plan" -> if (str("query").isBlank() && str("characterName").isBlank() && str("characterId").isBlank()) "缺少角色名称" else null
            "write.add_weapon_plan" -> if (str("query").isBlank() && str("weaponName").isBlank() && str("weaponId").isBlank()) "缺少武器名称" else null
            "artifact.open" -> if (str("artifactId").isBlank()) "缺少 Artifact ID" else null
            else -> null
        }
    }
}

data class GenUiWriteConfirmationRequest(
    val action: GenUiClientAction,
    val title: String,
    val summary: String,
    val detailLines: List<String>,
)

/**
 * Host-level controlled action dispatcher implemented by `:app` and invoked by `:core:genui`.
 */
interface GenUiActionDispatcher {
    suspend fun dispatchVerified(
        action: GenUiClientAction,
        confirmedByUser: Boolean = false,
    ): GenUiActionOutcome

    fun describeWriteConfirmation(action: GenUiClientAction): GenUiWriteConfirmationRequest? {
        if (action.name !in GenUiCatalogRegistry.WRITE_ACTION_NAMES) return null
        val ctx = action.context
        fun s(k: String): String = (ctx[k] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
        return when (action.name) {
            "write.save_team" -> GenUiWriteConfirmationRequest(
                action = action,
                title = "确认收藏配队",
                summary = "将以下配队方案保存到本地「配队收藏」？",
                detailLines = listOfNotNull(
                    "队伍名称：${s("title")}",
                    s("subtitle").takeIf { it.isNotBlank() }?.let { "定位思路：$it" },
                ),
            )
            "write.add_character_plan" -> {
                val target = s("characterName").ifBlank { s("query") }
                GenUiWriteConfirmationRequest(
                    action = action,
                    title = "确认加入角色养成计划",
                    summary = "将「$target」写入本地养成计划？",
                    detailLines = listOfNotNull(
                        "目标角色：$target",
                        "等级目标：Lv.${s("from_level").ifBlank { "1" }} → Lv.${s("to_level").ifBlank { "90" }}",
                    ),
                )
            }
            "write.add_weapon_plan" -> {
                val target = s("weaponName").ifBlank { s("query") }
                GenUiWriteConfirmationRequest(
                    action = action,
                    title = "确认加入武器养成计划",
                    summary = "将「$target」写入本地养成计划？",
                    detailLines = listOf(
                        "目标武器：$target",
                        "等级目标：Lv.${s("from_level").ifBlank { "1" }} → Lv.${s("to_level").ifBlank { "90" }}",
                    ),
                )
            }
            else -> null
        }
    }
}
