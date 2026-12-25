package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.entity.AiChatMessageEntity
import com.mygenshin.core.database.entity.AiChatSessionEntity
import com.mygenshin.core.database.entity.AiProviderConfigEntity
import com.mygenshin.core.database.entity.AiUiSurfaceEntity
import com.mygenshin.core.database.entity.SavedTeamPlanEntity
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatSession
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiExtensionMeta
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.GenUiTier
import com.mygenshin.core.model.GenUiValidationIssue
import com.mygenshin.core.model.SavedTeamPlan
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

private val aiMapperJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

fun AiProviderConfigEntity.toDomain(): AiProviderConfig = AiProviderConfig(
    id = id,
    name = name,
    preset = runCatching { AiProviderPreset.valueOf(preset) }.getOrDefault(AiProviderPreset.CUSTOM),
    baseUrl = baseUrl,
    model = model,
    temperature = temperature,
    contextLength = contextLength,
    maxOutputTokens = maxOutputTokens,
    supportsReasoning = supportsReasoning,
    enableToolCalling = enableToolCalling,
    customSystemPrompt = customSystemPrompt,
    hasApiKey = hasApiKey,
    isSelected = isSelected,
    updatedAtMillis = updatedAtMillis,
)

fun AiProviderConfig.toEntity(): AiProviderConfigEntity = AiProviderConfigEntity(
    id = id,
    name = name,
    preset = preset.name,
    baseUrl = baseUrl,
    model = model,
    temperature = temperature,
    contextLength = contextLength,
    maxOutputTokens = maxOutputTokens,
    supportsReasoning = supportsReasoning,
    enableToolCalling = enableToolCalling,
    customSystemPrompt = customSystemPrompt,
    hasApiKey = hasApiKey,
    isSelected = isSelected,
    updatedAtMillis = updatedAtMillis,
)

fun AiChatSessionEntity.toDomain(): AiChatSession = AiChatSession(
    id = id,
    title = title,
    lastMessagePreview = lastMessagePreview,
    updatedAtMillis = updatedAtMillis,
)

fun AiChatSession.toEntity(): AiChatSessionEntity = AiChatSessionEntity(
    id = id,
    title = title,
    lastMessagePreview = lastMessagePreview,
    updatedAtMillis = updatedAtMillis,
)

fun AiChatMessageEntity.toDomain(): AiChatMessage = AiChatMessage(
    id = id,
    sessionId = sessionId,
    role = runCatching { AiMessageRole.valueOf(role) }.getOrDefault(AiMessageRole.ASSISTANT),
    content = content,
    blocks = runCatching { aiMapperJson.decodeFromString<List<AiContentBlock>>(blocksJson) }
        .getOrDefault(emptyList()),
    toolTraces = runCatching { aiMapperJson.decodeFromString<List<AiToolCallTrace>>(toolTracesJson) }
        .getOrDefault(emptyList()),
    contextLabels = runCatching { aiMapperJson.decodeFromString<List<String>>(contextLabelsJson) }
        .getOrDefault(emptyList()),
    promptTokens = promptTokens,
    completionTokens = completionTokens,
    totalTokens = totalTokens,
    isUsageEstimated = isUsageEstimated,
    tokensPerSecond = tokensPerSecond,
    createdAtMillis = createdAtMillis,
)

fun AiChatMessage.toEntity(): AiChatMessageEntity = AiChatMessageEntity(
    id = id,
    sessionId = sessionId,
    role = role.name,
    content = content,
    blocksJson = aiMapperJson.encodeToString(blocks),
    toolTracesJson = aiMapperJson.encodeToString(toolTraces),
    contextLabelsJson = aiMapperJson.encodeToString(contextLabels),
    promptTokens = promptTokens,
    completionTokens = completionTokens,
    totalTokens = totalTokens,
    isUsageEstimated = isUsageEstimated,
    tokensPerSecond = tokensPerSecond,
    createdAtMillis = createdAtMillis,
)

fun AiUiSurfaceEntity.toDomain(): GenUiSurfaceRecord = GenUiSurfaceRecord(
    surfaceId = surfaceId,
    messageId = messageId,
    sessionId = sessionId,
    catalogId = catalogId,
    tier = runCatching { GenUiTier.valueOf(tier) }.getOrDefault(GenUiTier.L1),
    components = runCatching { aiMapperJson.decodeFromString<List<GenUiComponentNode>>(componentsJson) }
        .getOrDefault(emptyList()),
    initialDataModel = runCatching { aiMapperJson.parseToJsonElement(initialDataModelJson).jsonObject }
        .getOrDefault(buildJsonObject {}),
    userDataModel = runCatching { aiMapperJson.parseToJsonElement(userDataModelJson).jsonObject }
        .getOrDefault(buildJsonObject {}),
    stateRevision = stateRevision,
    computedRevision = computedRevision,
    extensionMeta = extensionMetaJson?.let { raw ->
        runCatching { aiMapperJson.decodeFromString<GenUiExtensionMeta>(raw) }.getOrNull()
    },
    provenance = runCatching { aiMapperJson.decodeFromString<GenUiProvenanceRecord>(provenanceJson) }
        .getOrDefault(GenUiProvenanceRecord()),
    validationIssues = runCatching { aiMapperJson.decodeFromString<List<GenUiValidationIssue>>(validationIssuesJson) }
        .getOrDefault(emptyList()),
    orderIndex = orderIndex,
    updatedAtMillis = updatedAtMillis,
)

fun GenUiSurfaceRecord.toEntity(): AiUiSurfaceEntity = AiUiSurfaceEntity(
    surfaceId = surfaceId,
    messageId = messageId,
    sessionId = sessionId,
    catalogId = catalogId,
    tier = tier.name,
    componentsJson = aiMapperJson.encodeToString(components),
    initialDataModelJson = initialDataModel.toString(),
    userDataModelJson = userDataModel.toString(),
    stateRevision = stateRevision,
    computedRevision = computedRevision,
    extensionMetaJson = extensionMeta?.let { aiMapperJson.encodeToString(it) },
    provenanceJson = aiMapperJson.encodeToString(provenance),
    validationIssuesJson = aiMapperJson.encodeToString(validationIssues),
    orderIndex = orderIndex,
    updatedAtMillis = updatedAtMillis,
)

fun SavedTeamPlanEntity.toDomain(): SavedTeamPlan = SavedTeamPlan(
    id = id,
    title = title,
    subtitle = subtitle,
    members = runCatching { aiMapperJson.decodeFromString<List<AiTeamMemberSuggestion>>(membersJson) }
        .getOrDefault(emptyList()),
    rotation = rotation,
    substitutes = substitutes,
    tags = runCatching { aiMapperJson.decodeFromString<List<String>>(tagsJson) }
        .getOrDefault(emptyList()),
    createdAtMillis = createdAtMillis,
)

fun SavedTeamPlan.toEntity(): SavedTeamPlanEntity = SavedTeamPlanEntity(
    id = id,
    title = title,
    subtitle = subtitle,
    membersJson = aiMapperJson.encodeToString(members),
    rotation = rotation,
    substitutes = substitutes,
    tagsJson = aiMapperJson.encodeToString(tags),
    createdAtMillis = createdAtMillis,
)
