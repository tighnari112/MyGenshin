package com.mygenshin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.mygenshin.core.database.entity.EnkaProfileEntity
import com.mygenshin.core.database.entity.GachaRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GachaDao {
    @Query("SELECT DISTINCT uid FROM gacha_records ORDER BY uid ASC")
    fun observeTrackedUids(): Flow<List<String>>

    @Query("SELECT * FROM gacha_records WHERE uid = :uid ORDER BY time DESC, id DESC")
    fun observeRecords(uid: String): Flow<List<GachaRecordEntity>>

    @Query("SELECT * FROM gacha_records WHERE uid = :uid ORDER BY time ASC, id ASC")
    suspend fun getRecords(uid: String): List<GachaRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecords(records: List<GachaRecordEntity>)

    @Transaction
    suspend fun upsertRecordsAtomically(records: List<GachaRecordEntity>) {
        if (records.isEmpty()) return
        records.chunked(500).forEach { chunk ->
            upsertRecords(chunk)
        }
    }

    @Query("DELETE FROM gacha_records WHERE uid = :uid")
    suspend fun deleteByUid(uid: String)
}

@Dao
interface EnkaDao {
    @Query("SELECT * FROM enka_profiles ORDER BY fetchedAtMillis DESC")
    fun observeProfiles(): Flow<List<EnkaProfileEntity>>

    @Query("SELECT * FROM enka_profiles WHERE uid = :uid LIMIT 1")
    fun observeProfile(uid: String): Flow<EnkaProfileEntity?>

    @Query("SELECT * FROM enka_profiles WHERE uid = :uid LIMIT 1")
    suspend fun getProfile(uid: String): EnkaProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(entity: EnkaProfileEntity)

    @Query("DELETE FROM enka_profiles WHERE uid = :uid")
    suspend fun deleteProfile(uid: String)
}
