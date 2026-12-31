package com.mygenshin.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull

object AppBackupCodec {
    private const val MAX_BYTES = 16 * 1024 * 1024
    private const val MAX_DEPTH = 64
    private const val INVALID_FORMAT = "备份 JSON 损坏、缺少必要字段或字段格式不正确"
    private const val SENSITIVE = "备份包含敏感凭证，已拒绝处理"

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        encodeDefaults = true
        maxNestingDepth = MAX_DEPTH
        exceptionsWithDebugInfo = false
    }

    fun encode(envelope: AppBackupEnvelope): String {
        validate(envelope)
        val root = json.encodeToJsonElement(envelope)
        checkContent(root)
        return json.encodeToString(root).also(::checkSize)
    }

    fun decode(jsonText: String): Result<AppBackupEnvelope> = try {
        checkSize(jsonText)
        val root = parse { json.parseToJsonElement(jsonText) }
        val version = (root as? JsonObject)?.get("schemaVersion") as? JsonPrimitive
        checkVersion(requireNotNull(version?.takeUnless { it.isString }?.intOrNull) {
            "备份缺少有效的 schemaVersion 版本号"
        })
        checkContent(root)
        val envelope = parse { json.decodeFromJsonElement<AppBackupEnvelope>(root) }
        validate(envelope)
        Result.success(envelope)
    } catch (e: IllegalArgumentException) {
        Result.failure(e)
    }

    fun summarize(envelope: AppBackupEnvelope) = AppBackupSummary(
        gachaRecordCount = envelope.gachaRecords.size,
        buildPlanCount = envelope.buildPlans.size,
        savedTeamCount = envelope.savedTeams.size,
        pinnedGenUiToolCount = envelope.pinnedGenUiTools.size,
        chatSessionCount = envelope.chatSessions.size,
        chatMessageCount = envelope.chatMessages.size,
        materialInventoryCount = envelope.materialInventory.size,
    )

    // Never propagate JSON excerpts (potentially containing private chat text) into a UI error.
    private inline fun <T> parse(block: () -> T): T = try {
        block()
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException(INVALID_FORMAT)
    }

    private fun checkSize(text: String) {
        require(text.length <= MAX_BYTES && text.encodeToByteArray().size <= MAX_BYTES) {
            "备份文件超过 16 MB 上限"
        }
    }

    private fun checkVersion(version: Int) {
        require(version == 1) { "不支持的备份版本 $version" }
    }

    private fun validate(data: AppBackupEnvelope) {
        checkVersion(data.schemaVersion)
        require(data.exportedAtMillis >= 0) { "备份导出时间无效" }
        require(data.materialInventory.all { (id, count) -> id > 0 && count >= 0 }) { "材料编号或数量无效" }
        require(data.gachaRecords.all { it.id.isNotBlank() && it.uid.isNotBlank() && it.rankType in 3..5 }) {
            "祈愿记录缺少标识或星级无效"
        }
        require(data.buildPlans.all { it.targetId.isNotBlank() }) { "养成计划缺少目标编号" }
        require(data.pinnedGenUiTools.all { it.id.isNotBlank() && it.surface.surfaceId.isNotBlank() }) {
            "固定工具缺少标识"
        }
        require(data.chatSessions.all { it.id.isNotBlank() } &&
            data.chatMessages.all { it.id.isNotBlank() && it.sessionId.isNotBlank() }
        ) { "聊天记录缺少消息或会话标识" }
    }

    // GenUI props/state contain arbitrary JSON. Inspect decoded keys (including Unicode escapes)
    // and common credential assignments in text, without dropping or rewriting user content.
    private const val SECRET = """(?:(?:raw|web|set[-_])?cookie(?:[_-]?token|header)?(?:_v2)?|[sl]token(?:_v2)?|""" +
        """(?:ai[_-]?)?api[_-]?key|device[_-]?(?:fp|id)|account[_-]?(?:id|mid)(?:_v2)?|ltuid(?:_v2)?|""" +
        """mid|authorization|(?:access|refresh)[_-]?token|authkey|login[_-]?ticket|game[_-]?token)"""
    private val sensitiveKey = Regex(SECRET, RegexOption.IGNORE_CASE)
    private val credential = Regex(
        """(?<![a-z0-9_])(?:$SECRET["']?\s*[:=：]|Bearer\s+[\w.\-]{8,}|sk-[\w-]{16,})""",
        RegexOption.IGNORE_CASE,
    )

    private fun checkContent(value: JsonElement, depth: Int = 0) {
        require(depth <= MAX_DEPTH) { "备份嵌套层级过深" }
        when (value) {
            is JsonObject -> value.forEach { (key, child) ->
                require(!sensitiveKey.matches(key.trim()) && !credential.containsMatchIn(key)) { SENSITIVE }
                checkContent(child, depth + 1)
            }
            is JsonArray -> value.forEach { checkContent(it, depth + 1) }
            is JsonPrimitive -> if (value.isString) {
                require(!credential.containsMatchIn(value.content)) { SENSITIVE }
            }
        }
    }
}
