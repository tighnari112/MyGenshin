package com.mygenshin.app.data

import com.mygenshin.core.database.dao.PinnedGenUiToolDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.PinnedGenUiTool
import com.mygenshin.core.model.PinnedGenUiToolRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.UUID

class PinnedGenUiToolRepositoryImpl(
    private val dao: PinnedGenUiToolDao,
) : PinnedGenUiToolRepository {

    override fun observeTools(): Flow<List<PinnedGenUiTool>> =
        dao.observeTools().map { rows ->
            rows.mapNotNull { row ->
                runCatching { row.toDomain() }.getOrNull()
            }
        }

    override suspend fun getTool(id: String): PinnedGenUiTool? =
        dao.getTool(id)?.let { row -> runCatching { row.toDomain() }.getOrNull() }

    override suspend fun pinSurface(
        title: String,
        category: String,
        surface: GenUiSurfaceRecord,
    ): PinnedGenUiTool {
        val now = System.currentTimeMillis()
        val id = "pin_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val resolvedTitle = title.trim().ifBlank { inferSurfaceTitle(surface) }
        val resolvedCategory = category.trim().ifBlank { inferSurfaceCategory(surface) }
        val isolatedSurface = surface.copy(
            surfaceId = id,
            updatedAtMillis = now,
        )
        val tool = PinnedGenUiTool(
            id = id,
            title = resolvedTitle,
            category = resolvedCategory,
            sourceSessionId = surface.sessionId,
            sourceMessageId = surface.surfaceId,
            surface = isolatedSurface,
            pinnedAtMillis = now,
            updatedAtMillis = now,
        )
        dao.insertTool(tool.toEntity())
        return tool
    }

    override suspend fun updateToolState(
        id: String,
        userDataModel: JsonObject,
        stateRevision: Long,
        computedRevision: Long,
    ) {
        dao.updateToolState(
            id = id,
            userDataModelJson = userDataModel.toString(),
            stateRevision = stateRevision,
            computedRevision = computedRevision,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun renameTool(id: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        dao.renameTool(
            id = id,
            newTitle = trimmed.take(40),
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun deleteTool(id: String) {
        dao.deleteTool(id)
    }

    private fun inferSurfaceTitle(surface: GenUiSurfaceRecord): String {
        val root = surface.components.firstOrNull { it.id == "root" }
            ?: surface.components.firstOrNull()
        val rootTitle = (root?.props?.get("title") as? JsonPrimitive)?.contentOrNull?.trim()
        if (!rootTitle.isNullOrBlank()) return rootTitle.take(36)
        val firstHeading = surface.components.firstNotNullOfOrNull { node ->
            val propTitle = (node.props["title"] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!propTitle.isNullOrBlank()) return@firstNotNullOfOrNull propTitle
            val textProp = node.props["text"]
            val lit = (textProp as? JsonPrimitive)?.contentOrNull
                ?: (textProp as? JsonObject)?.get("literalString")?.let { (it as? JsonPrimitive)?.contentOrNull }
            lit?.trim()?.takeIf { it.length in 2..28 }
        }
        return firstHeading?.take(36) ?: "AI 交互工具"
    }

    private fun inferSurfaceCategory(surface: GenUiSurfaceRecord): String = when {
        surface.components.any { it.component == "CanvasView" } -> "可视化分析"
        surface.extensionMeta?.logic != null -> "交互计算器"
        surface.components.any { it.component == "GsTeamRoster" } -> "配队方案"
        else -> "实用卡片"
    }
}
