package com.mygenshin.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// A pin owns its snapshot and survives deletion of the original conversation.
@Entity(tableName = "pinned_genui_tools", indices = [Index("updatedAtMillis")])
data class PinnedGenUiToolEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val sourceSessionId: String,
    val sourceMessageId: String,
    val surfaceJson: String,
    val userDataModelJson: String,
    val stateRevision: Long,
    val computedRevision: Long,
    val pinnedAtMillis: Long,
    val updatedAtMillis: Long,
)
