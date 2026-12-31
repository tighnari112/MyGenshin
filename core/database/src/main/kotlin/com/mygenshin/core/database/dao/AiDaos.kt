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

// Match the exact chronological order used by observeMessages, including timestamp ties.
// A missing anchor or an anchor in a different session selects no rows.
private const val MESSAGE_SUFFIX_IDS = """
    SELECT m.id FROM ai_chat_messages AS m
    JOIN ai_chat_messages AS anchor ON anchor.id = :inclusiveMessageId AND anchor.sessionId = m.sessionId
    WHERE m.sessionId = :sessionId AND
        (m.createdAtMillis > anchor.createdAtMillis OR
         (m.createdAtMillis = anchor.createdAtMillis AND m.id >= anchor.id))
"""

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

    @Transaction
    suspend fun deleteConfigAndReselect(configId: String) {
        deleteConfigById(configId)
        if (getActiveConfig() == null) {
            getAnyConfig()?.let { selectConfigOnly(it.id) }
        }
    }

    @Query("SELECT * FROM ai_chat_sessions ORDER BY updatedAtMillis DESC")
    fun observeSessions(): Flow<List<AiChatSessionEntity>>

    @Query("UPDATE ai_chat_sessions SET title = :newTitle WHERE id = :sessionId")
    suspend fun renameSession(sessionId: String, newTitle: String)

    @Query(
        """
        SELECT * FROM ai_chat_sessions AS s
        WHERE instr(lower(s.title), lower(:query)) > 0 OR EXISTS (
            SELECT 1 FROM ai_chat_messages AS m
            WHERE m.sessionId = s.id AND instr(lower(m.content), lower(:query)) > 0
        )
        ORDER BY s.updatedAtMillis DESC
        """,
    )
    suspend fun searchSessionsByQuery(query: String): List<AiChatSessionEntity>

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

    @Query("SELECT * FROM ai_chat_messages WHERE id = :messageId")
    suspend fun getMessage(messageId: String): AiChatMessageEntity?

    @Query("SELECT * FROM ai_chat_messages WHERE id IN ($MESSAGE_SUFFIX_IDS) ORDER BY createdAtMillis, id")
    suspend fun getMessagesFrom(sessionId: String, inclusiveMessageId: String): List<AiChatMessageEntity>

    @Query("SELECT id FROM ai_chat_messages WHERE sessionId = :sessionId AND role = 'USER' ORDER BY createdAtMillis DESC, id DESC LIMIT 1")
    suspend fun lastUserMessageId(sessionId: String): String?

    @Transaction
    suspend fun deleteLastResponse(sessionId: String) {
        val question = lastUserMessageId(sessionId) ?: return
        val reply = getMessagesFrom(sessionId, question).getOrNull(1) ?: return
        deleteMessagesAndSurfacesFrom(sessionId, reply.id)
    }

    @Query("DELETE FROM ai_ui_surfaces WHERE messageId IN ($MESSAGE_SUFFIX_IDS)")
    suspend fun deleteSurfacesFrom(sessionId: String, inclusiveMessageId: String)

    @Query("DELETE FROM ai_chat_messages WHERE id IN ($MESSAGE_SUFFIX_IDS)")
    suspend fun deleteMessagesFrom(sessionId: String, inclusiveMessageId: String): Int

    @Transaction
    suspend fun deleteMessagesAndSurfacesFrom(sessionId: String, inclusiveMessageId: String) {
        deleteSurfacesFrom(sessionId, inclusiveMessageId)
        if (deleteMessagesFrom(sessionId, inclusiveMessageId) > 0) refreshPreview(sessionId)
    }

    @Query(
        """
        UPDATE ai_chat_sessions SET lastMessagePreview = coalesce((
            SELECT substr(replace(content, char(10), ' '), 1, 45)
            FROM ai_chat_messages WHERE sessionId = :sessionId
            ORDER BY createdAtMillis DESC, id DESC LIMIT 1
        ), '') WHERE id = :sessionId
        """,
    )
    suspend fun refreshPreview(sessionId: String)

    @Query("DELETE FROM ai_chat_messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM ai_chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: String)

    @Query("DELETE FROM ai_ui_surfaces WHERE messageId = :messageId")
    suspend fun deleteSurfacesForMessage(messageId: String)

    @Transaction
    suspend fun deleteMessageWithSurfaces(messageId: String) {
        val message = getMessage(messageId) ?: return
        deleteSurfacesForMessage(messageId)
        deleteMessageById(messageId)
        refreshPreview(message.sessionId)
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
        expectedLastMessageId: String? = null,
    ): Boolean {
        // Editing or truncating the turn while streaming must not resurrect its reply.
        if (expectedLastMessageId != null && getRecentMessagesDesc(session.id, 1).firstOrNull()?.id != expectedLastMessageId) {
            return false
        }
        val current = getSession(session.id) ?: return false
        upsertMessage(assistantMessage)
        if (surfaces.isNotEmpty()) {
            upsertSurfaces(surfaces)
        }
        upsertSession(session.copy(title = current.title))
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
