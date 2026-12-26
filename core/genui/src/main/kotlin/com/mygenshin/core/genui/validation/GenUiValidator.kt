package com.mygenshin.core.genui.validation

import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.GenUiValidationIssue
import com.mygenshin.core.model.GenUiValidationSeverity
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

data class GenUiWikiIndex(
    val characters: List<WikiCharacter> = emptyList(),
    val weapons: List<WikiWeapon> = emptyList(),
) {
    fun matchCharacter(query: String): WikiCharacter? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        return characters.firstOrNull { it.id == clean || it.name.equals(clean, ignoreCase = true) }
            ?: characters.firstOrNull { GenshinTextFormatter.matchesSearch(clean, it.name, it.route) }
    }

    fun matchWeapon(query: String): WikiWeapon? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        val idNum = clean.toIntOrNull()
        return weapons.firstOrNull { (idNum != null && it.id == idNum) || it.name.equals(clean, ignoreCase = true) }
            ?: weapons.firstOrNull { GenshinTextFormatter.matchesSearch(clean, it.name, it.route) }
    }
}

data class GenUiValidationReport(
    val issues: List<GenUiValidationIssue>,
    val expandedNodeCount: Int,
    val maxObservedDepth: Int,
    val verifiedEntities: List<String>,
    val unverifiedEntities: List<String>,
) {
    val hasErrors: Boolean
        get() = issues.any { it.severity == GenUiValidationSeverity.ERROR }
}

/**
 * Comprehensive security, budget, numeric-sanity, and anti-hallucination validator for GenUI surfaces.
 *
 * Enforces:
 * - Raw component count <= [GenUiBudgetConfig.maxRawComponents]
 * - Cycle detection & max depth <= [GenUiBudgetConfig.maxTreeDepth]
 * - Post-template-expansion node count <= [GenUiBudgetConfig.maxExpandedNodes]
 * - Data model byte budget <= [GenUiBudgetConfig.maxDataModelBytes]
 * - Canvas primitive & path command budgets
 * - Numeric sanity (NaN/Infinity/negative material counts)
 * - Entity cross-check against local [GenUiWikiIndex]
 */
object GenUiValidator {

    fun validate(
        surface: GenUiSurfaceRecord,
        wikiIndex: GenUiWikiIndex = GenUiWikiIndex(),
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    ): GenUiValidationReport {
        val issues = mutableListOf<GenUiValidationIssue>()
        val verifiedEntities = mutableSetOf<String>()
        val unverifiedEntities = mutableSetOf<String>()
        val surfaceId = surface.surfaceId
        val dataModel = surface.activeDataModel

        // 1. Data model byte budget & numeric sanity
        val modelBytes = JsonPointer.utf8ByteSize(dataModel)
        if (modelBytes > budget.maxDataModelBytes) {
            issues += GenUiValidationIssue(
                code = "DATA_MODEL_TOO_LARGE",
                surfaceId = surfaceId,
                path = "/dataModel",
                message = "Data Model 体积 ${modelBytes}B 超出上限 ${budget.maxDataModelBytes}B",
                severity = GenUiValidationSeverity.ERROR,
            )
        }
        checkNumericSanity(dataModel, surfaceId, "/dataModel", issues)

        // 2. Raw component count & catalog checks
        if (surface.components.size > budget.maxRawComponents) {
            issues += GenUiValidationIssue(
                code = "RAW_COMPONENT_BUDGET_EXCEEDED",
                surfaceId = surfaceId,
                path = "/components",
                message = "原始组件数 ${surface.components.size} 超出上限 ${budget.maxRawComponents}",
                severity = GenUiValidationSeverity.ERROR,
            )
        }

        val nodeMap = LinkedHashMap<String, GenUiComponentNode>(surface.components.size)
        surface.components.forEachIndexed { idx, node ->
            if (nodeMap.containsKey(node.id)) {
                issues += GenUiValidationIssue(
                    code = "DUPLICATE_COMPONENT_ID",
                    surfaceId = surfaceId,
                    path = "/components/$idx/id",
                    message = "存在重复组件 ID：${node.id}",
                    severity = GenUiValidationSeverity.WARNING,
                )
            }
            nodeMap[node.id] = node

            if (!GenUiCatalogRegistry.isKnownComponent(node.component)) {
                issues += GenUiValidationIssue(
                    code = "UNKNOWN_COMPONENT",
                    surfaceId = surfaceId,
                    path = "/components/$idx/component",
                    message = "未知组件类型：${node.component}（已降级保护）",
                    severity = GenUiValidationSeverity.WARNING,
                )
            }

            if (node.component == "CanvasView") {
                validateCanvasBudget(node, surfaceId, "/components/$idx", budget, issues)
            }
            if (node.component == "ArtifactCard") {
                val htmlLen = surface.extensionMeta?.artifact?.html?.toByteArray(Charsets.UTF_8)?.size ?: 0
                if (htmlLen > budget.maxArtifactHtmlBytes) {
                    issues += GenUiValidationIssue(
                        code = "ARTIFACT_TOO_LARGE",
                        surfaceId = surfaceId,
                        path = "/extension/artifact/html",
                        message = "Artifact HTML 体积 ${htmlLen}B 超出上限 ${budget.maxArtifactHtmlBytes}B",
                        severity = GenUiValidationSeverity.ERROR,
                    )
                }
            }

            validateActionDeclaration(node, surfaceId, "/components/$idx", issues)
            verifyComponentEntities(node, dataModel, wikiIndex, surfaceId, verifiedEntities, unverifiedEntities, issues)
        }

        // 3. Root presence, cycle detection, depth & POST-TEMPLATE-EXPANSION node count
        val rootNode = nodeMap["root"]
        if (rootNode == null) {
            issues += GenUiValidationIssue(
                code = "MISSING_ROOT",
                surfaceId = surfaceId,
                path = "/components",
                message = "组件树缺少 id=\"root\" 根节点",
                severity = GenUiValidationSeverity.WARNING,
            )
            return GenUiValidationReport(
                issues = issues,
                expandedNodeCount = 0,
                maxObservedDepth = 0,
                verifiedEntities = verifiedEntities.toList(),
                unverifiedEntities = unverifiedEntities.toList(),
            )
        }

        var expandedNodes = 0
        var maxDepth = 0
        var reportedExpandedBudget = false
        var reportedDepthBudget = false
        val visiting = HashSet<String>()

        fun dfs(nodeId: String, depth: Int, scopePrefix: String) {
            if (depth > maxDepth) maxDepth = depth
            if (depth > budget.maxTreeDepth) {
                if (!reportedDepthBudget) {
                    reportedDepthBudget = true
                    issues += GenUiValidationIssue(
                        code = "TREE_DEPTH_EXCEEDED",
                        surfaceId = surfaceId,
                        path = "/components/$nodeId",
                        message = "组件树嵌套深度超过上限 ${budget.maxTreeDepth}",
                        severity = GenUiValidationSeverity.ERROR,
                    )
                }
                return
            }
            if (!visiting.add(nodeId)) {
                issues += GenUiValidationIssue(
                    code = "COMPONENT_CYCLE_DETECTED",
                    surfaceId = surfaceId,
                    path = "/components/$nodeId",
                    message = "检测到组件循环引用：$nodeId",
                    severity = GenUiValidationSeverity.ERROR,
                )
                return
            }

            expandedNodes++
            if (expandedNodes > budget.maxExpandedNodes) {
                if (!reportedExpandedBudget) {
                    reportedExpandedBudget = true
                    issues += GenUiValidationIssue(
                        code = "EXPANDED_NODE_BUDGET_EXCEEDED",
                        surfaceId = surfaceId,
                        path = "/components/$nodeId",
                        message = "模板展开后渲染节点数超过上限 ${budget.maxExpandedNodes}",
                        severity = GenUiValidationSeverity.ERROR,
                    )
                }
                visiting.remove(nodeId)
                return
            }

            val node = nodeMap[nodeId]
            if (node != null) {
                // Single child reference
                (node.props["child"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { cid ->
                    dfs(cid, depth + 1, scopePrefix)
                }
                // Tabs children
                (node.props["tabs"] as? JsonArray)?.forEach { tabEl ->
                    val cid = ((tabEl as? JsonObject)?.get("child") as? JsonPrimitive)?.contentOrNull
                    if (!cid.isNullOrBlank()) {
                        dfs(cid, depth + 1, scopePrefix)
                    }
                }
                // Static array or Template ChildList
                when (val childrenEl = node.props["children"]) {
                    is JsonArray -> {
                        childrenEl.forEach { el ->
                            val cid = (el as? JsonPrimitive)?.contentOrNull
                            if (!cid.isNullOrBlank()) {
                                dfs(cid, depth + 1, scopePrefix)
                            }
                        }
                    }
                    is JsonObject -> {
                        val templateId = (childrenEl["componentId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val listPath = (childrenEl["path"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        if (templateId.isNotBlank() && listPath.isNotBlank()) {
                            val resolvedPath = JsonPointer.resolvePath(listPath, scopePrefix)
                            val arr = JsonPointer.get(dataModel, resolvedPath) as? JsonArray
                            val itemCount = arr?.size ?: 0
                            for (i in 0 until itemCount) {
                                if (expandedNodes > budget.maxExpandedNodes) break
                                dfs(templateId, depth + 1, "$resolvedPath/$i")
                            }
                        }
                    }
                    else -> Unit
                }
            }

            visiting.remove(nodeId)
        }

        dfs("root", 1, "")

        return GenUiValidationReport(
            issues = issues,
            expandedNodeCount = expandedNodes,
            maxObservedDepth = maxDepth,
            verifiedEntities = verifiedEntities.toList(),
            unverifiedEntities = unverifiedEntities.toList(),
        )
    }

    private fun validateCanvasBudget(
        node: GenUiComponentNode,
        surfaceId: String,
        path: String,
        budget: GenUiBudgetConfig,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val layers = node.props["layers"] as? JsonArray ?: return
        if (layers.size > budget.maxCanvasPrimitives) {
            issues += GenUiValidationIssue(
                code = "CANVAS_PRIMITIVE_BUDGET_EXCEEDED",
                surfaceId = surfaceId,
                path = "$path/layers",
                message = "Canvas 图元数 ${layers.size} 超出上限 ${budget.maxCanvasPrimitives}",
                severity = GenUiValidationSeverity.ERROR,
            )
        }
        layers.forEachIndexed { idx, el ->
            val obj = el as? JsonObject ?: return@forEachIndexed
            val d = (obj["d"] as? JsonPrimitive)?.contentOrNull ?: return@forEachIndexed
            val cmdCount = d.count { it in "MLHVCSQTAZmlhvcsqtaz" }
            if (cmdCount > budget.maxCanvasPathCommands) {
                issues += GenUiValidationIssue(
                    code = "CANVAS_PATH_BUDGET_EXCEEDED",
                    surfaceId = surfaceId,
                    path = "$path/layers/$idx/d",
                    message = "Canvas Path 指令数 $cmdCount 超出上限 ${budget.maxCanvasPathCommands}",
                    severity = GenUiValidationSeverity.ERROR,
                )
            }
        }
    }

    private fun validateActionDeclaration(
        node: GenUiComponentNode,
        surfaceId: String,
        path: String,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val actionObj = node.props["action"] as? JsonObject ?: return
        val eventObj = actionObj["event"] as? JsonObject ?: return
        val actionName = (eventObj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (actionName.isNotBlank() && actionName !in GenUiCatalogRegistry.ALLOWED_ACTION_NAMES) {
            issues += GenUiValidationIssue(
                code = "ACTION_NOT_WHITELISTED",
                surfaceId = surfaceId,
                path = "$path/action/event/name",
                message = "动作不在白名单中：$actionName",
                severity = GenUiValidationSeverity.WARNING,
            )
        }
    }

    private fun verifyComponentEntities(
        node: GenUiComponentNode,
        dataModel: JsonObject,
        wikiIndex: GenUiWikiIndex,
        surfaceId: String,
        verified: MutableSet<String>,
        unverified: MutableSet<String>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        if (wikiIndex.characters.isEmpty() && wikiIndex.weapons.isEmpty()) return

        fun resolveString(el: JsonElement?): String = when (el) {
            is JsonPrimitive -> el.contentOrNull.orEmpty().trim()
            is JsonObject -> {
                val p = (el["path"] as? JsonPrimitive)?.contentOrNull
                if (!p.isNullOrBlank()) {
                    (JsonPointer.get(dataModel, p) as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
                } else {
                    ""
                }
            }
            else -> ""
        }

        when (node.component) {
            "GsCharacterBadge", "GsCharacterCard" -> {
                val name = resolveString(node.props["characterName"]).ifBlank { resolveString(node.props["characterId"]) }
                if (name.isNotBlank()) {
                    val matched = wikiIndex.matchCharacter(name)
                    if (matched != null) {
                        verified += matched.name
                    } else {
                        unverified += name
                        issues += GenUiValidationIssue(
                            code = "UNVERIFIED_ENTITY",
                            surfaceId = surfaceId,
                            path = "/components/${node.id}",
                            message = "角色「$name」未在本地图鉴核验通过",
                            severity = GenUiValidationSeverity.WARNING,
                        )
                    }
                }
                val weapon = resolveString(node.props["weaponName"])
                if (weapon.isNotBlank() && wikiIndex.weapons.isNotEmpty()) {
                    val wMatch = wikiIndex.matchWeapon(weapon)
                    if (wMatch != null) verified += wMatch.name else unverified += weapon
                }
            }
            "GsWeaponBadge" -> {
                val name = resolveString(node.props["weaponName"]).ifBlank { resolveString(node.props["weaponId"]) }
                if (name.isNotBlank() && wikiIndex.weapons.isNotEmpty()) {
                    val matched = wikiIndex.matchWeapon(name)
                    if (matched != null) {
                        verified += matched.name
                    } else {
                        unverified += name
                        issues += GenUiValidationIssue(
                            code = "UNVERIFIED_ENTITY",
                            surfaceId = surfaceId,
                            path = "/components/${node.id}",
                            message = "武器「$name」未在本地图鉴核验通过",
                            severity = GenUiValidationSeverity.WARNING,
                        )
                    }
                }
            }
            "GsTeamRoster" -> {
                val membersEl = when (val raw = node.props["members"]) {
                    is JsonArray -> raw
                    is JsonObject -> {
                        val p = (raw["path"] as? JsonPrimitive)?.contentOrNull
                        if (!p.isNullOrBlank()) JsonPointer.get(dataModel, p) as? JsonArray else null
                    }
                    else -> null
                }
                membersEl?.forEach { mEl ->
                    val name = when (mEl) {
                        is JsonPrimitive -> mEl.contentOrNull.orEmpty().trim()
                        is JsonObject -> (mEl["name"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
                        else -> ""
                    }
                    if (name.isNotBlank()) {
                        val matched = wikiIndex.matchCharacter(name)
                        if (matched != null) {
                            verified += matched.name
                        } else {
                            unverified += name
                            issues += GenUiValidationIssue(
                                code = "UNVERIFIED_ENTITY",
                                surfaceId = surfaceId,
                                path = "/components/${node.id}/members",
                                message = "配队成员「$name」未在本地图鉴核验通过",
                                severity = GenUiValidationSeverity.WARNING,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun checkNumericSanity(
        el: JsonElement,
        surfaceId: String,
        path: String,
        issues: MutableList<GenUiValidationIssue>,
        depth: Int = 0,
    ) {
        if (depth > MAX_JSON_DEPTH) {
            issues += GenUiValidationIssue(
                code = "JSON_DEPTH_EXCEEDED",
                surfaceId = surfaceId,
                path = path,
                message = "JSON 嵌套深度超过安全上限 ($MAX_JSON_DEPTH)",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        when (el) {
            is JsonPrimitive -> {
                if (!el.isString) {
                    val d = el.doubleOrNull
                    if (d != null && (!d.isFinite() || d.isNaN())) {
                        issues += GenUiValidationIssue(
                            code = "INVALID_NUMBER",
                            surfaceId = surfaceId,
                            path = path,
                            message = "检测到非法数值（NaN/Infinity）",
                            severity = GenUiValidationSeverity.ERROR,
                        )
                    }
                } else {
                    val raw = el.content
                    if (raw.equals("NaN", ignoreCase = true) || raw.equals("Infinity", ignoreCase = true) || raw.equals("-Infinity", ignoreCase = true)) {
                        issues += GenUiValidationIssue(
                            code = "INVALID_NUMBER",
                            surfaceId = surfaceId,
                            path = path,
                            message = "检测到非法数值字符串：$raw",
                            severity = GenUiValidationSeverity.ERROR,
                        )
                    }
                }
            }
            is JsonObject -> {
                el.forEach { (k, v) ->
                    if (k == "count" && v is JsonPrimitive) {
                        val n = v.doubleOrNull
                        if (n != null && n < 0.0) {
                            issues += GenUiValidationIssue(
                                code = "NEGATIVE_COUNT",
                                surfaceId = surfaceId,
                                path = "$path/$k",
                                message = "材料数量不可为负数：$n",
                                severity = GenUiValidationSeverity.WARNING,
                            )
                        }
                    }
                    checkNumericSanity(v, surfaceId, "$path/$k", issues, depth + 1)
                }
            }
            is JsonArray -> {
                el.forEachIndexed { i, item ->
                    checkNumericSanity(item, surfaceId, "$path/$i", issues, depth + 1)
                }
            }
        }
    }

    private const val MAX_JSON_DEPTH = 16
}
