package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.entity.AiChatMessageEntity
import com.mygenshin.core.database.entity.AiChatSessionEntity
import com.mygenshin.core.database.entity.AiProviderConfigEntity
import com.mygenshin.core.database.entity.SavedTeamPlanEntity
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatSession
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.SavedTeamPlan
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val aiMapperJson = Json { ignoreUnknownKeys = true }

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
    toolTracesJson = aiMapperJson.encodeToString(toolTraces),
    contextLabelsJson = aiMapperJson.encodeToString(contextLabels),
    promptTokens = promptTokens,
    completionTokens = completionTokens,
    totalTokens = totalTokens,
    isUsageEstimated = isUsageEstimated,
    tokensPerSecond = tokensPerSecond,
    createdAtMillis = createdAtMillis,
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
