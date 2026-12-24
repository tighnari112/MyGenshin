package com.mygenshin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mygenshin.core.database.entity.ArtifactEntity
import com.mygenshin.core.database.entity.BuildPlanEntity
import com.mygenshin.core.database.entity.CharacterEntity
import com.mygenshin.core.database.entity.DailyDomainEntity
import com.mygenshin.core.database.entity.MaterialEntity
import com.mygenshin.core.database.entity.StatCurveEntity
import com.mygenshin.core.database.entity.WeaponEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WikiDao {

    @Query("SELECT * FROM wiki_characters ORDER BY rarity DESC, releaseTimestamp DESC, name ASC")
    fun observeCharacters(): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM wiki_characters WHERE id = :id LIMIT 1")
    suspend fun getCharacter(id: String): CharacterEntity?

    @Query("SELECT id, detailJson FROM wiki_characters WHERE detailJson IS NOT NULL")
    suspend fun getCachedCharacterDetails(): List<CachedStringDetail>

    @Query("SELECT COUNT(*) FROM wiki_characters")
    suspend fun countCharacters(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCharacters(items: List<CharacterEntity>)

    @Query("UPDATE wiki_characters SET detailJson = :detailJson WHERE id = :id")
    suspend fun updateCharacterDetail(id: String, detailJson: String)

    @Query("SELECT * FROM wiki_weapons ORDER BY rarity DESC, name ASC")
    fun observeWeapons(): Flow<List<WeaponEntity>>

    @Query("SELECT * FROM wiki_weapons WHERE id = :id LIMIT 1")
    suspend fun getWeapon(id: Int): WeaponEntity?

    @Query("SELECT id, detailJson FROM wiki_weapons WHERE detailJson IS NOT NULL")
    suspend fun getCachedWeaponDetails(): List<CachedIntDetail>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeapons(items: List<WeaponEntity>)

    @Query("UPDATE wiki_weapons SET detailJson = :detailJson WHERE id = :id")
    suspend fun updateWeaponDetail(id: Int, detailJson: String)

    @Query("SELECT * FROM wiki_artifacts ORDER BY maxRarity DESC, sortOrder DESC, name ASC")
    fun observeArtifacts(): Flow<List<ArtifactEntity>>

    @Query("SELECT * FROM wiki_artifacts WHERE id = :id LIMIT 1")
    suspend fun getArtifact(id: Int): ArtifactEntity?

    @Query("SELECT id, detailJson FROM wiki_artifacts WHERE detailJson IS NOT NULL")
    suspend fun getCachedArtifactDetails(): List<CachedIntDetail>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifacts(items: List<ArtifactEntity>)

    @Query("UPDATE wiki_artifacts SET detailJson = :detailJson WHERE id = :id")
    suspend fun updateArtifactDetail(id: Int, detailJson: String)

    @Query("SELECT * FROM wiki_materials ORDER BY rarity DESC, type ASC, id ASC")
    fun observeMaterials(): Flow<List<MaterialEntity>>

    @Query("SELECT * FROM wiki_materials WHERE id IN (:ids)")
    suspend fun getMaterialsByIds(ids: List<Int>): List<MaterialEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMaterials(items: List<MaterialEntity>)

    @Query("SELECT * FROM wiki_daily_domains WHERE dayOfWeek = :dayKey ORDER BY cityId ASC, name ASC")
    fun observeDailyDomains(dayKey: String): Flow<List<DailyDomainEntity>>

    @Query("SELECT * FROM wiki_daily_domains ORDER BY dayOfWeek ASC, cityId ASC, name ASC")
    fun observeAllDailyDomains(): Flow<List<DailyDomainEntity>>

    @Query("DELETE FROM wiki_daily_domains")
    suspend fun clearDailyDomains()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyDomains(items: List<DailyDomainEntity>)

    @Query("SELECT * FROM wiki_stat_curves WHERE kind = :kind LIMIT 1")
    suspend fun getStatCurve(kind: String): StatCurveEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatCurves(items: List<StatCurveEntity>)
}

data class CachedStringDetail(
    val id: String,
    val detailJson: String,
)

data class CachedIntDetail(
    val id: Int,
    val detailJson: String,
)

@Dao
interface BuildPlanDao {

    @Query("SELECT * FROM build_plans ORDER BY updatedAtMillis DESC")
    fun observePlans(): Flow<List<BuildPlanEntity>>

    @Query("SELECT * FROM build_plans WHERE targetType = :targetType AND targetId = :targetId LIMIT 1")
    suspend fun findByTarget(targetType: String, targetId: String): BuildPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plan: BuildPlanEntity): Long

    @Query("DELETE FROM build_plans WHERE id = :id")
    suspend fun deleteById(id: Long)
}
