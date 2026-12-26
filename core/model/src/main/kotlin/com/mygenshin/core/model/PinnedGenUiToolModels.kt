package com.mygenshin.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

data class PinnedGenUiTool(
    val id: String,
    val title: String,
    val category: String = "自定义工具",
    val sourceSessionId: String = "",
    val sourceMessageId: String = "",
    val surface: GenUiSurfaceRecord,
    val pinnedAtMillis: Long,
    val updatedAtMillis: Long,
)

interface PinnedGenUiToolRepository {
    fun observeTools(): Flow<List<PinnedGenUiTool>>
    suspend fun getTool(id: String): PinnedGenUiTool?
    suspend fun pinSurface(title: String, category: String, surface: GenUiSurfaceRecord): PinnedGenUiTool
    suspend fun updateToolState(id: String, userDataModel: JsonObject, stateRevision: Long, computedRevision: Long)
    suspend fun renameTool(id: String, newTitle: String)
    suspend fun deleteTool(id: String)
}
