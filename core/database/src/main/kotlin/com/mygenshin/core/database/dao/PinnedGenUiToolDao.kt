package com.mygenshin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mygenshin.core.database.entity.PinnedGenUiToolEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PinnedGenUiToolDao {
    @Query("SELECT * FROM pinned_genui_tools ORDER BY updatedAtMillis DESC, id ASC")
    fun observeTools(): Flow<List<PinnedGenUiToolEntity>>

    @Query("SELECT * FROM pinned_genui_tools WHERE id = :id")
    suspend fun getTool(id: String): PinnedGenUiToolEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTool(entity: PinnedGenUiToolEntity)

    @Query(
        """
        UPDATE pinned_genui_tools
        SET userDataModelJson = :userDataModelJson,
            stateRevision = :stateRevision,
            computedRevision = :computedRevision,
            updatedAtMillis = :updatedAtMillis
        WHERE id = :id AND stateRevision <= :stateRevision
        """,
    )
    suspend fun updateToolState(
        id: String,
        userDataModelJson: String,
        stateRevision: Long,
        computedRevision: Long,
        updatedAtMillis: Long,
    ): Int

    @Query("UPDATE pinned_genui_tools SET title = :newTitle, updatedAtMillis = :updatedAtMillis WHERE id = :id")
    suspend fun renameTool(id: String, newTitle: String, updatedAtMillis: Long)

    @Query("DELETE FROM pinned_genui_tools WHERE id = :id")
    suspend fun deleteTool(id: String)
}
