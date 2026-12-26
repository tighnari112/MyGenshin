package com.mygenshin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.mygenshin.core.database.entity.AiChatMessageEntity
import com.mygenshin.core.database.entity.AiChatSessionEntity
import com.mygenshin.core.database.entity.AiProviderConfigEntity
import com.mygenshin.core.database.entity.AiUiSurfaceEntity
import com.mygenshin.core.database.entity.SavedTeamPlanEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AiDao {
    @Query("SELECT * FROM ai_provider_configs ORDER BY isSelected DESC, updatedAtMillis DESC")
    fun observeConfigs(): Flow<List<AiProviderConfigEntity>>

    @Query("SELECT * FROM ai_provider_configs WHERE isSelected = 1 LIMIT 1")
    fun observeActiveConfig(): Flow<AiProviderConfigEntity?>

    @Query("SELECT * FROM ai_provider_configs WHERE isSelected = 1 LIMIT 1")
    suspend fun getActiveConfig(): AiProviderConfigEntity?

    @Query("SELECT * FROM ai_provider_configs ORDER BY updatedAtMillis DESC LIMIT 1")
    suspend fun getAnyConfig(): AiProviderConfigEntity?

    @Query("UPDATE ai_provider_configs SET isSelected = 0")
    suspend fun clearSelectedConfig()

    @Query("UPDATE ai_provider_configs SET isSelected = 1 WHERE id = :configId")
    suspend fun markSelectedConfig(configId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConfig(entity: AiProviderConfigEntity)

    @Query("DELETE FROM ai_provider_configs WHERE id = :configId")
    suspend fun deleteConfigById(configId: String)

    @Transaction
    suspend fun selectConfigOnly(configId: String) {
        clearSelectedConfig()
        markSelectedConfig(configId)
    }

    @Transaction
    suspend fun upsertAndSelectConfig(entity: AiProviderConfigEntity) {
        clearSelectedConfig()
        upsertConfig(entity.copy(isSelected = true))
    }

    @Query("SELECT * FROM ai_chat_sessions ORDER BY updatedAtMillis DESC")
    fun observeSessions(): Flow<List<AiChatSessionEntity>>

    @Query("SELECT * FROM ai_chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): AiChatSessionEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM ai_chat_sessions WHERE id = :sessionId)")
    suspend fun sessionExists(sessionId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(entity: AiChatSessionEntity)

    @Query("DELETE FROM ai_chat_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY createdAtMillis ASC, id ASC")
    fun observeMessages(sessionId: String): Flow<List<AiChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getMessages(sessionId: String): List<AiChatMessageEntity>

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY createdAtMillis DESC, id DESC LIMIT :limit")
    suspend fun getRecentMessagesDesc(sessionId: String, limit: Int): List<AiChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(entity: AiChatMessageEntity)

    @Query("DELETE FROM ai_chat_messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM ai_chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: String)

    @Query("DELETE FROM ai_ui_surfaces WHERE messageId = :messageId")
    suspend fun deleteSurfacesForMessage(messageId: String)

    @Transaction
    suspend fun deleteMessageWithSurfaces(messageId: String) {
        deleteSurfacesForMessage(messageId)
        deleteMessageById(messageId)
    }

    @Transaction
    suspend fun commitUserTurn(
        session: AiChatSessionEntity,
        userMessage: AiChatMessageEntity,
    ) {
        upsertSession(session)
        upsertMessage(userMessage)
    }

    /**
     * Atomically commits the assistant message, its GenUI surfaces, and updated session preview
     * ONLY if the session has not been deleted concurrently.
     */
    @Transaction
    suspend fun commitAssistantTurnIfSessionExists(
        session: AiChatSessionEntity,
        assistantMessage: AiChatMessageEntity,
        surfaces: List<AiUiSurfaceEntity>,
    ): Boolean {
        if (!sessionExists(session.id)) return false
        upsertMessage(assistantMessage)
        if (surfaces.isNotEmpty()) {
            upsertSurfaces(surfaces)
        }
        upsertSession(session)
        return true
    }

    @Query("SELECT * FROM ai_ui_surfaces WHERE sessionId = :sessionId ORDER BY orderIndex ASC, updatedAtMillis ASC")
    fun observeSurfaces(sessionId: String): Flow<List<AiUiSurfaceEntity>>

    @Query("SELECT * FROM ai_ui_surfaces WHERE messageId = :messageId ORDER BY orderIndex ASC")
    suspend fun getSurfacesForMessage(messageId: String): List<AiUiSurfaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSurface(entity: AiUiSurfaceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSurfaces(entities: List<AiUiSurfaceEntity>)

    @Query(
        """
        UPDATE ai_ui_surfaces
        SET userDataModelJson = :userDataModelJson,
            stateRevision = :stateRevision,
            computedRevision = :computedRevision,
            updatedAtMillis = :updatedAtMillis
        WHERE surfaceId = :surfaceId
          AND stateRevision <= :stateRevision
        """,
    )
    suspend fun updateSurfaceUserState(
        surfaceId: String,
        userDataModelJson: String,
        stateRevision: Long,
        computedRevision: Long,
        updatedAtMillis: Long,
    )

    @Query("DELETE FROM ai_ui_surfaces WHERE sessionId = :sessionId")
    suspend fun deleteSurfacesForSession(sessionId: String)

    @Query("DELETE FROM ai_ui_surfaces WHERE surfaceId = :surfaceId")
    suspend fun deleteSurfaceById(surfaceId: String)

    @Transaction
    suspend fun deleteSessionWithMessages(sessionId: String) {
        deleteSurfacesForSession(sessionId)
        deleteMessagesForSession(sessionId)
        deleteSessionById(sessionId)
    }

    @Query("SELECT * FROM saved_team_plans ORDER BY createdAtMillis DESC")
    fun observeSavedTeams(): Flow<List<SavedTeamPlanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedTeam(entity: SavedTeamPlanEntity): Long

    @Query("DELETE FROM saved_team_plans WHERE id = :id")
    suspend fun deleteSavedTeamById(id: Long)
}
