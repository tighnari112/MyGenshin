package com.mygenshin.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "ai_provider_configs")
data class AiProviderConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val preset: String,
    val baseUrl: String,
    val model: String,
    val temperature: Float,
    val contextLength: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsReasoning: Boolean = false,
    val enableToolCalling: Boolean,
    val customSystemPrompt: String,
    val hasApiKey: Boolean,
    val isSelected: Boolean,
    val updatedAtMillis: Long,
)

@Entity(tableName = "ai_chat_sessions")
data class AiChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val lastMessagePreview: String,
    val updatedAtMillis: Long,
)

@Entity(
    tableName = "ai_chat_messages",
    indices = [
        Index(value = ["sessionId", "createdAtMillis", "id"]),
    ],
)
data class AiChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val blocksJson: String = "[]",
    val toolTracesJson: String,
    val contextLabelsJson: String,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val isUsageEstimated: Boolean = false,
    val tokensPerSecond: Float? = null,
    val createdAtMillis: Long,
    val status: String = "COMPLETED",
)

@Entity(
    tableName = "ai_ui_surfaces",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["messageId"]),
    ],
)
data class AiUiSurfaceEntity(
    @PrimaryKey val surfaceId: String,
    val messageId: String,
    val sessionId: String,
    val catalogId: String,
    val tier: String,
    val componentsJson: String,
    val initialDataModelJson: String,
    val userDataModelJson: String,
    val stateRevision: Long = 0L,
    val computedRevision: Long = 0L,
    val extensionMetaJson: String? = null,
    val provenanceJson: String = "{}",
    val validationIssuesJson: String = "[]",
    val orderIndex: Int = 0,
    val updatedAtMillis: Long = 0L,
)

@Entity(tableName = "saved_team_plans")
data class SavedTeamPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val subtitle: String,
    val membersJson: String,
    val rotation: String,
    val substitutes: String,
    val tagsJson: String,
    val createdAtMillis: Long,
)
