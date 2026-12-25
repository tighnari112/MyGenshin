package com.mygenshin.core.genui.protocol

import com.mygenshin.core.model.GenUiAccessibility
import com.mygenshin.core.model.GenUiArtifactSpec
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiExtensionMeta
import com.mygenshin.core.model.GenUiReactiveLogic
import com.mygenshin.core.model.GenUiTier
import com.mygenshin.core.model.GenUiValidationIssue
import com.mygenshin.core.model.GenUiValidationSeverity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

data class A2uiParseResult(
    val envelopes: List<GenUiEnvelope>,
    val issues: List<GenUiValidationIssue>,
) {
    val hasErrors: Boolean
        get() = issues.any { it.severity == GenUiValidationSeverity.ERROR }
}

/**
 * Dedicated A2UI v0.9 Protocol Adapter.
 *
 * Isolates wire-format parsing/serialization from the internal Generative UI Engine so future
 * protocol upgrades (e.g. A2UI v1.0 `@path`) require changes ONLY inside this adapter.
 *
 * Strictly separates standard A2UI v0.9 messages (`createSurface`, `updateComponents`,
 * `updateDataModel`, `deleteSurface` — all `additionalProperties: false`) from MyGenshin
 * extension sidecar metadata (`extensionUpdate` / `mygenshinExtension`).
 */
object A2uiProtocolAdapter {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val CREATE_SURFACE_ALLOWED_KEYS = setOf("surfaceId", "catalogId", "theme", "sendDataModel")
    private val UPDATE_COMPONENTS_ALLOWED_KEYS = setOf("surfaceId", "components")
    private val UPDATE_DATA_MODEL_ALLOWED_KEYS = setOf("surfaceId", "path", "value")
    private val DELETE_SURFACE_ALLOWED_KEYS = setOf("surfaceId")

    /**
     * Parses a single A2UI JSON object, a JSON array of envelopes, a `{ "messages": [...] }` wrapper,
     * or a JSONL stream (one JSON object per non-blank line).
     */
    fun parseWirePayload(
        raw: String,
        strictA2uiV09: Boolean = true,
    ): A2uiParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return A2uiParseResult(emptyList(), emptyList())
        }
        val envelopes = mutableListOf<GenUiEnvelope>()
        val issues = mutableListOf<GenUiValidationIssue>()

        val parsedRoot = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        when (parsedRoot) {
            is JsonArray -> {
                parsedRoot.forEachIndexed { idx, el ->
                    parseSingleElement(el, "/$idx", strictA2uiV09, envelopes, issues)
                }
            }
            is JsonObject -> {
                val wrappedList = parsedRoot["messages"] as? JsonArray
                if (wrappedList != null) {
                    wrappedList.forEachIndexed { idx, el ->
                        parseSingleElement(el, "/messages/$idx", strictA2uiV09, envelopes, issues)
                    }
                } else {
                    parseSingleElement(parsedRoot, "", strictA2uiV09, envelopes, issues)
                }
            }
            else -> {
                // Attempt JSONL line-by-line parsing
                val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (lines.isEmpty()) {
                    issues += GenUiValidationIssue(
                        code = "PARSE_FAILED",
                        surfaceId = "",
                        path = "",
                        message = "无法解析 A2UI JSON 载荷",
                        severity = GenUiValidationSeverity.ERROR,
                    )
                } else {
                    lines.forEachIndexed { idx, line ->
                        val el = runCatching { json.parseToJsonElement(line) }.getOrNull()
                        if (el == null) {
                            issues += GenUiValidationIssue(
                                code = "PARSE_FAILED",
                                surfaceId = "",
                                path = "/line/$idx",
                                message = "第 ${idx + 1} 行 JSONL 语法无效",
                                severity = GenUiValidationSeverity.ERROR,
                            )
                        } else {
                            parseSingleElement(el, "/line/$idx", strictA2uiV09, envelopes, issues)
                        }
                    }
                }
            }
        }
        return A2uiParseResult(envelopes = envelopes, issues = issues)
    }

    /**
     * Serializes a standard A2UI v0.9 envelope to strict v0.9 JSON (guaranteed `additionalProperties: false`).
     * Returns null for non-A2UI sidecar envelopes ([GenUiEnvelope.ExtensionMetaUpdate]).
     */
    fun toStrictA2uiJson(envelope: GenUiEnvelope): JsonObject? = when (envelope) {
        is GenUiEnvelope.CreateSurface -> buildJsonObject {
            put("version", GenUiEnvelope.A2UI_VERSION)
            put(
                "createSurface",
                buildJsonObject {
                    put("surfaceId", envelope.surfaceId)
                    put("catalogId", envelope.catalogId)
                    envelope.theme?.let { put("theme", it) }
                    if (envelope.sendDataModel) put("sendDataModel", true)
                },
            )
        }
        is GenUiEnvelope.UpdateComponents -> buildJsonObject {
            put("version", GenUiEnvelope.A2UI_VERSION)
            put(
                "updateComponents",
                buildJsonObject {
                    put("surfaceId", envelope.surfaceId)
                    put(
                        "components",
                        buildJsonArray {
                            envelope.components.forEach { node ->
                                add(
                                    buildJsonObject {
                                        put("id", node.id)
                                        put("component", node.component)
                                        node.accessibility?.let { acc ->
                                            put(
                                                "accessibility",
                                                buildJsonObject {
                                                    acc.label?.let { put("label", it) }
                                                    acc.description?.let { put("description", it) }
                                                },
                                            )
                                        }
                                        node.props.forEach { (k, v) ->
                                            if (k != "id" && k != "component" && k != "accessibility") {
                                                put(k, v)
                                            }
                                        }
                                    },
                                )
                            }
                        },
                    )
                },
            )
        }
        is GenUiEnvelope.UpdateDataModel -> buildJsonObject {
            put("version", GenUiEnvelope.A2UI_VERSION)
            put(
                "updateDataModel",
                buildJsonObject {
                    put("surfaceId", envelope.surfaceId)
                    if (envelope.path.isNotEmpty()) put("path", envelope.path)
                    put("value", envelope.value)
                },
            )
        }
        is GenUiEnvelope.DeleteSurface -> buildJsonObject {
            put("version", GenUiEnvelope.A2UI_VERSION)
            put(
                "deleteSurface",
                buildJsonObject {
                    put("surfaceId", envelope.surfaceId)
                },
            )
        }
        is GenUiEnvelope.ExtensionMetaUpdate -> null
    }

    private fun parseSingleElement(
        el: JsonElement,
        basePath: String,
        strictA2uiV09: Boolean,
        out: MutableList<GenUiEnvelope>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val obj = el as? JsonObject
        if (obj == null) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = basePath,
                message = "A2UI 消息必须是 JSON 对象",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }

        // Separated MyGenshin extension sidecar envelope (not mixed into A2UI v0.9 core objects)
        val extObj = (obj["mygenshinExtension"] as? JsonObject)
            ?: (obj["extensionUpdate"] as? JsonObject)
        if (extObj != null) {
            parseExtensionSidecar(extObj, basePath, out, issues)
            return
        }

        val version = (obj["version"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (strictA2uiV09 && version.isNotEmpty() && version != GenUiEnvelope.A2UI_VERSION) {
            issues += GenUiValidationIssue(
                code = "UNSUPPORTED_VERSION",
                surfaceId = "",
                path = "$basePath/version",
                message = "仅兼容 A2UI ${GenUiEnvelope.A2UI_VERSION}，收到版本：$version",
                severity = GenUiValidationSeverity.WARNING,
            )
        }

        val createObj = obj["createSurface"] as? JsonObject
        val updateCompObj = obj["updateComponents"] as? JsonObject
        val updateDataObj = obj["updateDataModel"] as? JsonObject
        val deleteObj = obj["deleteSurface"] as? JsonObject

        val matchedCount = listOf(createObj, updateCompObj, updateDataObj, deleteObj).count { it != null }
        if (matchedCount != 1) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = basePath,
                message = "A2UI 信封必须且只能包含一个消息类型 (createSurface/updateComponents/updateDataModel/deleteSurface)",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }

        when {
            createObj != null -> parseCreateSurface(createObj, "$basePath/createSurface", strictA2uiV09, out, issues)
            updateCompObj != null -> parseUpdateComponents(updateCompObj, "$basePath/updateComponents", strictA2uiV09, out, issues)
            updateDataObj != null -> parseUpdateDataModel(updateDataObj, "$basePath/updateDataModel", strictA2uiV09, out, issues)
            deleteObj != null -> parseDeleteSurface(deleteObj, "$basePath/deleteSurface", strictA2uiV09, out, issues)
        }
    }

    private fun parseCreateSurface(
        obj: JsonObject,
        path: String,
        strictA2uiV09: Boolean,
        out: MutableList<GenUiEnvelope>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val surfaceId = obj.str("surfaceId")
        val catalogId = obj.str("catalogId").ifBlank { GenUiEnvelope.DEFAULT_CATALOG_ID }
        if (surfaceId.isBlank()) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = "$path/surfaceId",
                message = "createSurface 缺少必填字段 surfaceId",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        checkStrictKeys(obj, CREATE_SURFACE_ALLOWED_KEYS, surfaceId, path, strictA2uiV09, issues)
        out += GenUiEnvelope.CreateSurface(
            surfaceId = surfaceId,
            catalogId = catalogId,
            theme = obj["theme"] as? JsonObject,
            sendDataModel = (obj["sendDataModel"] as? JsonPrimitive)?.booleanOrNull ?: false,
        )
    }

    private fun parseUpdateComponents(
        obj: JsonObject,
        path: String,
        strictA2uiV09: Boolean,
        out: MutableList<GenUiEnvelope>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val surfaceId = obj.str("surfaceId")
        if (surfaceId.isBlank()) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = "$path/surfaceId",
                message = "updateComponents 缺少 surfaceId",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        checkStrictKeys(obj, UPDATE_COMPONENTS_ALLOWED_KEYS, surfaceId, path, strictA2uiV09, issues)
        val arr = obj["components"] as? JsonArray
        if (arr == null || arr.isEmpty()) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = surfaceId,
                path = "$path/components",
                message = "updateComponents.components 必须为非空数组",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }

        val nodes = mutableListOf<GenUiComponentNode>()
        arr.forEachIndexed { idx, el ->
            val compObj = el as? JsonObject
            if (compObj == null) {
                issues += GenUiValidationIssue(
                    code = "VALIDATION_FAILED",
                    surfaceId = surfaceId,
                    path = "$path/components/$idx",
                    message = "组件项必须是 JSON 对象",
                    severity = GenUiValidationSeverity.ERROR,
                )
                return@forEachIndexed
            }
            val id = compObj.str("id")
            val compType = compObj.str("component")
            if (id.isBlank() || compType.isBlank()) {
                issues += GenUiValidationIssue(
                    code = "VALIDATION_FAILED",
                    surfaceId = surfaceId,
                    path = "$path/components/$idx",
                    message = "组件项缺少必填 id 或 component 字段",
                    severity = GenUiValidationSeverity.ERROR,
                )
                return@forEachIndexed
            }
            val acc = (compObj["accessibility"] as? JsonObject)?.let { accObj ->
                GenUiAccessibility(
                    label = accObj["label"],
                    description = accObj["description"],
                )
            }
            val props = buildJsonObject {
                compObj.forEach { (k, v) ->
                    if (k != "id" && k != "component" && k != "accessibility") {
                        put(k, v)
                    }
                }
            }
            nodes += GenUiComponentNode(
                id = id,
                component = compType,
                props = props,
                accessibility = acc,
            )
        }

        if (nodes.isNotEmpty()) {
            out += GenUiEnvelope.UpdateComponents(surfaceId = surfaceId, components = nodes)
        }
    }

    private fun parseUpdateDataModel(
        obj: JsonObject,
        path: String,
        strictA2uiV09: Boolean,
        out: MutableList<GenUiEnvelope>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val surfaceId = obj.str("surfaceId")
        if (surfaceId.isBlank()) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = "$path/surfaceId",
                message = "updateDataModel 缺少 surfaceId",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        checkStrictKeys(obj, UPDATE_DATA_MODEL_ALLOWED_KEYS, surfaceId, path, strictA2uiV09, issues)
        val dataPath = obj.str("path")
        if (dataPath.isNotEmpty() && !JsonPointer.isValidPointer(dataPath)) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = surfaceId,
                path = "$path/path",
                message = "非法 JSON Pointer 路径：$dataPath（必须为空或以 / 开头）",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        val value = obj["value"]
        if (value == null) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = surfaceId,
                path = "$path/value",
                message = "updateDataModel 缺少 value",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        out += GenUiEnvelope.UpdateDataModel(surfaceId = surfaceId, path = dataPath, value = value)
    }

    private fun parseDeleteSurface(
        obj: JsonObject,
        path: String,
        strictA2uiV09: Boolean,
        out: MutableList<GenUiEnvelope>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val surfaceId = obj.str("surfaceId")
        if (surfaceId.isBlank()) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = "$path/surfaceId",
                message = "deleteSurface 缺少 surfaceId",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        checkStrictKeys(obj, DELETE_SURFACE_ALLOWED_KEYS, surfaceId, path, strictA2uiV09, issues)
        out += GenUiEnvelope.DeleteSurface(surfaceId = surfaceId)
    }

    private fun parseExtensionSidecar(
        extObj: JsonObject,
        basePath: String,
        out: MutableList<GenUiEnvelope>,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val surfaceId = extObj.str("surfaceId")
        if (surfaceId.isBlank()) {
            issues += GenUiValidationIssue(
                code = "VALIDATION_FAILED",
                surfaceId = "",
                path = "$basePath/surfaceId",
                message = "扩展信封缺少 surfaceId",
                severity = GenUiValidationSeverity.ERROR,
            )
            return
        }
        val tier = runCatching { GenUiTier.valueOf(extObj.str("tier").uppercase()) }
            .getOrDefault(GenUiTier.L1)

        val logic = (extObj["logic"] as? JsonObject)?.let { lObj ->
            val handlers = (lObj["handlers"] as? JsonObject)
                ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }
                ?.toMap()
                .orEmpty()
            val deps = (lObj["computedDependencies"] as? JsonObject)
                ?.mapNotNull { (k, v) ->
                    val arr = v as? JsonArray ?: return@mapNotNull null
                    k to arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                }
                ?.toMap()
                .orEmpty()
            GenUiReactiveLogic(
                entry = lObj.str("entry").ifBlank { "compute" },
                script = lObj.str("script"),
                handlers = handlers,
                computedDependencies = deps,
            )
        }

        val artifact = (extObj["artifact"] as? JsonObject)?.let { aObj ->
            val html = aObj.str("html")
            if (html.isBlank()) {
                null
            } else {
                GenUiArtifactSpec(
                    artifactId = aObj.str("artifactId").ifBlank { "${surfaceId}_artifact" },
                    title = aObj.str("title").ifBlank { "交互视图" },
                    summary = aObj.str("summary"),
                    tags = (aObj["tags"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                        .orEmpty(),
                    html = html,
                    dataSnapshotPath = aObj.str("dataSnapshotPath").ifBlank { null },
                )
            }
        }

        out += GenUiEnvelope.ExtensionMetaUpdate(
            surfaceId = surfaceId,
            extension = GenUiExtensionMeta(
                tier = tier,
                logic = logic,
                artifact = artifact,
                schemaVersion = (extObj["schemaVersion"] as? JsonPrimitive)?.intOrNull ?: 1,
            ),
        )
    }

    private fun checkStrictKeys(
        obj: JsonObject,
        allowed: Set<String>,
        surfaceId: String,
        path: String,
        strictA2uiV09: Boolean,
        issues: MutableList<GenUiValidationIssue>,
    ) {
        val extras = obj.keys - allowed
        if (extras.isNotEmpty()) {
            issues += GenUiValidationIssue(
                code = "STRICT_SCHEMA_EXTRA_KEYS",
                surfaceId = surfaceId,
                path = path,
                message = "A2UI v0.9 严格模式禁止附加字段：${extras.joinToString(", ")}（请使用 mygenshinExtension 独立扩展信封）",
                severity = if (strictA2uiV09) GenUiValidationSeverity.WARNING else GenUiValidationSeverity.WARNING,
            )
        }
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
}
