package com.mygenshin.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface AiConfigRepository {
    fun observeConfigs(): Flow<List<AiProviderConfig>>
    fun observeActiveConfig(): Flow<AiProviderConfig?>

    suspend fun saveConfig(config: AiProviderConfig, apiKey: String? = null)
    suspend fun selectConfig(configId: String)
    suspend fun deleteConfig(configId: String)
    suspend fun loadApiKey(configId: String): String?

    suspend fun fetchModels(
        baseUrl: String,
        apiKey: String?,
        existingConfigId: String? = null,
    ): Result<List<AiDiscoveredModel>>
}

interface AiChatRepository {
    fun observeSessions(): Flow<List<AiChatSession>>
    fun observeMessages(sessionId: String): Flow<List<AiChatMessage>>
    fun observeSurfaces(sessionId: String): Flow<List<GenUiSurfaceRecord>>
    fun observeSavedTeams(): Flow<List<SavedTeamPlan>>

    suspend fun createSession(title: String = "新对话"): AiChatSession
    suspend fun deleteSession(sessionId: String)
    suspend fun renameSession(sessionId: String, newTitle: String) {}
    suspend fun deleteMessage(messageId: String) {}
    suspend fun truncateSessionFrom(sessionId: String, inclusiveMessageId: String) {}
    suspend fun searchSessions(query: String): List<AiChatSession> = emptyList()

    fun continueLastResponse(
        sessionId: String,
        generationOptions: AiChatGenerationOptions = AiChatGenerationOptions(),
    ): Flow<AiStreamEvent> = emptyFlow()

    suspend fun saveTeamPlan(suggestion: AiTeamSuggestion): Long
    suspend fun deleteSavedTeam(id: Long)
    suspend fun updateSurfaceUserState(
        surfaceId: String,
        userDataModel: kotlinx.serialization.json.JsonObject,
        stateRevision: Long,
        computedRevision: Long,
    )

    fun sendMessageStreaming(
        sessionId: String,
        userText: String,
        contextChips: List<AiContextChip>,
        reuseExistingUserMessage: Boolean = false,
        generationOptions: AiChatGenerationOptions = AiChatGenerationOptions(),
    ): Flow<AiStreamEvent>
}
