package com.mygenshin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.mygenshin.core.database.entity.BattleChronicleCacheEntity
import com.mygenshin.core.database.entity.DailyNoteCacheEntity
import com.mygenshin.core.database.entity.MiyousheAccountEntity
import com.mygenshin.core.database.entity.OwnedCharacterEntity
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM miyoushe_accounts ORDER BY isSelected DESC, updatedAtMillis DESC")
    fun observeAccounts(): Flow<List<MiyousheAccountEntity>>

    @Query("SELECT * FROM miyoushe_accounts WHERE isSelected = 1 LIMIT 1")
    fun observeActiveAccount(): Flow<MiyousheAccountEntity?>

    @Query("SELECT * FROM miyoushe_accounts WHERE isSelected = 1 LIMIT 1")
    suspend fun getActiveAccount(): MiyousheAccountEntity?

    @Query("SELECT * FROM miyoushe_accounts WHERE id = :accountId LIMIT 1")
    suspend fun getAccount(accountId: String): MiyousheAccountEntity?

    @Query("SELECT * FROM miyoushe_accounts ORDER BY updatedAtMillis DESC LIMIT 1")
    suspend fun getAnyAccount(): MiyousheAccountEntity?

    @Query("UPDATE miyoushe_accounts SET isSelected = 0")
    suspend fun clearSelected()

    @Query("UPDATE miyoushe_accounts SET isSelected = 1 WHERE id = :accountId")
    suspend fun markSelected(accountId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: MiyousheAccountEntity)

    @Query("DELETE FROM miyoushe_accounts WHERE id = :accountId")
    suspend fun deleteById(accountId: String)

    @Transaction
    suspend fun selectOnly(accountId: String) {
        clearSelected()
        markSelected(accountId)
    }

    @Transaction
    suspend fun upsertAndSelect(account: MiyousheAccountEntity) {
        clearSelected()
        upsert(account.copy(isSelected = true))
    }

    @Transaction
    suspend fun deleteAndReselect(accountId: String) {
        deleteById(accountId)
        if (getActiveAccount() == null) {
            getAnyAccount()?.let { selectOnly(it.id) }
        }
    }
}

@Dao
interface PlayerCacheDao {
    @Query("SELECT * FROM daily_note_cache WHERE gameUid = :gameUid LIMIT 1")
    fun observeDailyNote(gameUid: String): Flow<DailyNoteCacheEntity?>

    @Query("SELECT * FROM daily_note_cache WHERE gameUid = :gameUid LIMIT 1")
    suspend fun getDailyNote(gameUid: String): DailyNoteCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyNote(entity: DailyNoteCacheEntity)

    @Query("SELECT * FROM owned_characters WHERE gameUid = :gameUid ORDER BY level DESC, rarity DESC, constellation DESC, characterId ASC")
    fun observeOwnedCharacters(gameUid: String): Flow<List<OwnedCharacterEntity>>

    @Query("SELECT * FROM owned_characters WHERE gameUid = :gameUid AND characterId = :characterId LIMIT 1")
    fun observeOwnedCharacter(gameUid: String, characterId: Int): Flow<OwnedCharacterEntity?>

    @Query("SELECT * FROM owned_characters WHERE gameUid = :gameUid")
    suspend fun getOwnedCharacters(gameUid: String): List<OwnedCharacterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOwnedCharacters(entities: List<OwnedCharacterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOwnedCharacter(entity: OwnedCharacterEntity)

    @Query("DELETE FROM owned_characters WHERE gameUid = :gameUid")
    suspend fun clearOwnedCharacters(gameUid: String)

    @Query("SELECT * FROM battle_chronicle_cache WHERE gameUid = :gameUid LIMIT 1")
    fun observeBattleChronicle(gameUid: String): Flow<BattleChronicleCacheEntity?>

    @Query("SELECT * FROM battle_chronicle_cache WHERE gameUid = :gameUid LIMIT 1")
    suspend fun getBattleChronicle(gameUid: String): BattleChronicleCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBattleChronicle(entity: BattleChronicleCacheEntity)

    @Query("DELETE FROM daily_note_cache WHERE gameUid = :gameUid")
    suspend fun clearDailyNote(gameUid: String)

    @Query("DELETE FROM battle_chronicle_cache WHERE gameUid = :gameUid")
    suspend fun clearBattleChronicle(gameUid: String)

    @Transaction
    suspend fun clearAllForUid(gameUid: String) {
        clearDailyNote(gameUid)
        clearOwnedCharacters(gameUid)
        clearBattleChronicle(gameUid)
    }

    @Transaction
    suspend fun upsertOwnedCharactersPreservingDetails(
        gameUid: String,
        incoming: List<OwnedCharacterEntity>,
    ) {
        val existingById = getOwnedCharacters(gameUid).associateBy { it.characterId }
        val merged = incoming.map { row ->
            val old = existingById[row.characterId]
            if (old != null && old.hasFullDetail && !row.hasFullDetail) {
                val oldDomain = old.toDomain()
                val newDomain = row.toDomain()
                if (oldDomain != null && newDomain != null) {
                    newDomain.copy(
                        weapon = oldDomain.weapon ?: newDomain.weapon,
                        artifacts = oldDomain.artifacts.ifEmpty { newDomain.artifacts },
                        skills = oldDomain.skills.ifEmpty { newDomain.skills },
                        hasFullDetail = true,
                    ).toEntity()
                } else {
                    old
                }
            } else {
                row
            }
        }
        upsertOwnedCharacters(merged)
    }
}
