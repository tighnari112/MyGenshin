package com.mygenshin.core.model

import kotlinx.serialization.Required
import kotlinx.serialization.Serializable

/** Explicit allow-list of portable data. Account and provider configuration stay on the device. */
@Serializable
data class AppBackupEnvelope(
    @Required val schemaVersion: Int = 1,
    val appVersion: String = "",
    val exportedAtMillis: Long,
    val gachaRecords: List<GachaRecord> = emptyList(),
    val buildPlans: List<BuildPlan> = emptyList(),
    val savedTeams: List<SavedTeamPlan> = emptyList(),
    val pinnedGenUiTools: List<PinnedGenUiToolBackup> = emptyList(),
    val chatSessions: List<AiChatSession> = emptyList(),
    val chatMessages: List<AiChatMessage> = emptyList(),
    val materialInventory: Map<Int, Int> = emptyMap(),
)

@Serializable
data class PinnedGenUiToolBackup(
    val id: String,
    val title: String,
    val category: String,
    val sourceSessionId: String,
    val sourceMessageId: String,
    val surface: GenUiSurfaceRecord,
    val pinnedAtMillis: Long,
    val updatedAtMillis: Long,
)

fun PinnedGenUiTool.toBackup() = PinnedGenUiToolBackup(
    id, title, category, sourceSessionId, sourceMessageId, surface, pinnedAtMillis, updatedAtMillis,
)

fun PinnedGenUiToolBackup.toDomain() = PinnedGenUiTool(
    id, title, category, sourceSessionId, sourceMessageId, surface, pinnedAtMillis, updatedAtMillis,
)

data class AppBackupSummary(
    val gachaRecordCount: Int,
    val buildPlanCount: Int,
    val savedTeamCount: Int,
    val pinnedGenUiToolCount: Int,
    val chatSessionCount: Int,
    val chatMessageCount: Int,
    /** Number of distinct material IDs. */
    val materialInventoryCount: Int,
)
