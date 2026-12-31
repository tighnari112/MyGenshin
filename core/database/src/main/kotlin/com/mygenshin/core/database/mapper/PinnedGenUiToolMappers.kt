package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.entity.PinnedGenUiToolEntity
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.PinnedGenUiTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private val toolJson = Json { ignoreUnknownKeys = true }

fun PinnedGenUiTool.toEntity() = PinnedGenUiToolEntity(
    id = id,
    title = title,
    category = category,
    sourceSessionId = sourceSessionId,
    sourceMessageId = sourceMessageId,
    // Keep mutable state in one place so edits never need to rewrite the tree.
    surfaceJson = toolJson.encodeToString(
        surface.copy(userDataModel = JsonObject(emptyMap()), stateRevision = 0, computedRevision = 0),
    ),
    userDataModelJson = toolJson.encodeToString(surface.userDataModel),
    stateRevision = surface.stateRevision,
    computedRevision = surface.computedRevision,
    pinnedAtMillis = pinnedAtMillis,
    updatedAtMillis = updatedAtMillis,
)

fun PinnedGenUiToolEntity.toDomain() = PinnedGenUiTool(
    id = id,
    title = title,
    category = category,
    sourceSessionId = sourceSessionId,
    sourceMessageId = sourceMessageId,
    surface = toolJson.decodeFromString<GenUiSurfaceRecord>(surfaceJson).copy(
        userDataModel = runCatching { toolJson.decodeFromString<JsonObject>(userDataModelJson) }
            .getOrDefault(JsonObject(emptyMap())),
        stateRevision = stateRevision,
        computedRevision = computedRevision,
    ),
    pinnedAtMillis = pinnedAtMillis,
    updatedAtMillis = updatedAtMillis,
)
