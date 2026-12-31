package com.mygenshin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Query(
        """
        SELECT id, name, element, weaponType, rarity, region, regionDisplayName,
               specialProp, specialPropName, icon, route, releaseTimestamp,
               (detailJson IS NOT NULL AND detailJson != '') AS hasDetailCached
        FROM wiki_characters
        ORDER BY rarity DESC, releaseTimestamp DESC, name ASC
        """,
    )
    fun observeCharacterSummaries(): Flow<List<CharacterSummaryRow>>

    @Query(
        """
        SELECT id, name, element, weaponType, rarity, region, regionDisplayName,
               specialProp, specialPropName, icon, route, releaseTimestamp,
               (detailJson IS NOT NULL AND detailJson != '') AS hasDetailCached
        FROM wiki_characters
        ORDER BY rarity DESC, releaseTimestamp DESC, name ASC
        """,
    )
    suspend fun getCharacterSummaries(): List<CharacterSummaryRow>

    @Query("SELECT * FROM wiki_characters WHERE id = :id LIMIT 1")
    suspend fun getCharacter(id: String): CharacterEntity?

    @Query("SELECT id, detailJson FROM wiki_characters WHERE detailJson IS NOT NULL")
    suspend fun getCachedCharacterDetails(): List<CachedStringDetail>

    @Query("SELECT COUNT(*) FROM wiki_characters")
    suspend fun countCharacters(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCharacters(items: List<CharacterEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCharactersIgnore(items: List<CharacterEntity>): List<Long>

    @Query(
        """
        UPDATE wiki_characters
        SET name = :name, element = :element, weaponType = :weaponType, rarity = :rarity,
            region = :region, regionDisplayName = :regionDisplayName,
            specialProp = :specialProp, specialPropName = :specialPropName,
            icon = :icon, route = :route, releaseTimestamp = :releaseTimestamp
        WHERE id = :id
        """,
    )
    suspend fun updateCharacterMetadata(
        id: String,
        name: String,
        element: String?,
        weaponType: String,
        rarity: Int,
        region: String,
        regionDisplayName: String,
        specialProp: String,
        specialPropName: String,
        icon: String,
        route: String,
        releaseTimestamp: Long,
    )

    /**
     * Atomically upserts character catalog metadata without clobbering any concurrent
     * detailJson written while the network catalog fetch was in flight.
     */
    @Transaction
    suspend fun upsertCharactersPreservingDetails(items: List<CharacterEntity>) {
        if (items.isEmpty()) return
        val results = insertCharactersIgnore(items)
        for (i in items.indices) {
            if (results.getOrNull(i) == -1L) {
                val c = items[i]
                updateCharacterMetadata(
                    id = c.id,
                    name = c.name,
                    element = c.element,
                    weaponType = c.weaponType,
                    rarity = c.rarity,
                    region = c.region,
                    regionDisplayName = c.regionDisplayName,
                    specialProp = c.specialProp,
                    specialPropName = c.specialPropName,
                    icon = c.icon,
                    route = c.route,
                    releaseTimestamp = c.releaseTimestamp,
                )
                if (!c.detailJson.isNullOrBlank()) {
                    updateCharacterDetailIfMissing(c.id, c.detailJson)
                }
            }
        }
    }

    @Query("UPDATE wiki_characters SET detailJson = :detailJson WHERE id = :id AND (detailJson IS NULL OR detailJson = '')")
    suspend fun updateCharacterDetailIfMissing(id: String, detailJson: String)

    @Query("UPDATE wiki_characters SET detailJson = :detailJson WHERE id = :id")
    suspend fun updateCharacterDetail(id: String, detailJson: String)

    @Query("SELECT * FROM wiki_weapons ORDER BY rarity DESC, name ASC")
    fun observeWeapons(): Flow<List<WeaponEntity>>

    @Query(
        """
        SELECT id, name, weaponType, rarity, specialProp, specialPropName, icon, route,
               (detailJson IS NOT NULL AND detailJson != '') AS hasDetailCached
        FROM wiki_weapons
        ORDER BY rarity DESC, name ASC
        """,
    )
    fun observeWeaponSummaries(): Flow<List<WeaponSummaryRow>>

    @Query(
        """
        SELECT id, name, weaponType, rarity, specialProp, specialPropName, icon, route,
               (detailJson IS NOT NULL AND detailJson != '') AS hasDetailCached
        FROM wiki_weapons
        ORDER BY rarity DESC, name ASC
        """,
    )
    suspend fun getWeaponSummaries(): List<WeaponSummaryRow>

    @Query("SELECT * FROM wiki_weapons WHERE id = :id LIMIT 1")
    suspend fun getWeapon(id: Int): WeaponEntity?

    @Query("SELECT id, detailJson FROM wiki_weapons WHERE detailJson IS NOT NULL")
    suspend fun getCachedWeaponDetails(): List<CachedIntDetail>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeapons(items: List<WeaponEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWeaponsIgnore(items: List<WeaponEntity>): List<Long>

    @Query(
        """
        UPDATE wiki_weapons
        SET name = :name, weaponType = :weaponType, rarity = :rarity,
            specialProp = :specialProp, specialPropName = :specialPropName,
            icon = :icon, route = :route
        WHERE id = :id
        """,
    )
    suspend fun updateWeaponMetadata(
        id: Int,
        name: String,
        weaponType: String,
        rarity: Int,
        specialProp: String,
        specialPropName: String,
        icon: String,
        route: String,
    )

    @Transaction
    suspend fun upsertWeaponsPreservingDetails(items: List<WeaponEntity>) {
        if (items.isEmpty()) return
        val results = insertWeaponsIgnore(items)
        for (i in items.indices) {
            if (results.getOrNull(i) == -1L) {
                val w = items[i]
                updateWeaponMetadata(
                    id = w.id,
                    name = w.name,
                    weaponType = w.weaponType,
                    rarity = w.rarity,
                    specialProp = w.specialProp,
                    specialPropName = w.specialPropName,
                    icon = w.icon,
                    route = w.route,
                )
            }
        }
    }

    @Query("UPDATE wiki_weapons SET detailJson = :detailJson WHERE id = :id")
    suspend fun updateWeaponDetail(id: Int, detailJson: String)

    @Query("SELECT * FROM wiki_artifacts ORDER BY maxRarity DESC, sortOrder DESC, name ASC")
    fun observeArtifacts(): Flow<List<ArtifactEntity>>

    @Query(
        """
        SELECT id, name, maxRarity, twoPieceBonus, fourPieceBonus, icon, route, sortOrder,
               (detailJson IS NOT NULL AND detailJson != '') AS hasDetailCached
        FROM wiki_artifacts
        ORDER BY maxRarity DESC, sortOrder DESC, name ASC
        """,
    )
    fun observeArtifactSummaries(): Flow<List<ArtifactSummaryRow>>

    @Query(
        """
        SELECT id, name, maxRarity, twoPieceBonus, fourPieceBonus, icon, route, sortOrder,
               (detailJson IS NOT NULL AND detailJson != '') AS hasDetailCached
        FROM wiki_artifacts
        ORDER BY maxRarity DESC, sortOrder DESC, name ASC
        """,
    )
    suspend fun getArtifactSummaries(): List<ArtifactSummaryRow>

    @Query("SELECT * FROM wiki_artifacts WHERE id = :id LIMIT 1")
    suspend fun getArtifact(id: Int): ArtifactEntity?

    @Query("SELECT id, detailJson FROM wiki_artifacts WHERE detailJson IS NOT NULL")
    suspend fun getCachedArtifactDetails(): List<CachedIntDetail>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifacts(items: List<ArtifactEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtifactsIgnore(items: List<ArtifactEntity>): List<Long>

    @Query(
        """
        UPDATE wiki_artifacts
        SET name = :name, maxRarity = :maxRarity, twoPieceBonus = :twoPieceBonus,
            fourPieceBonus = :fourPieceBonus, icon = :icon, route = :route, sortOrder = :sortOrder
        WHERE id = :id
        """,
    )
    suspend fun updateArtifactMetadata(
        id: Int,
        name: String,
        maxRarity: Int,
        twoPieceBonus: String,
        fourPieceBonus: String,
        icon: String,
        route: String,
        sortOrder: Int,
    )

    @Transaction
    suspend fun upsertArtifactsPreservingDetails(items: List<ArtifactEntity>) {
        if (items.isEmpty()) return
        val results = insertArtifactsIgnore(items)
        for (i in items.indices) {
            if (results.getOrNull(i) == -1L) {
                val a = items[i]
                updateArtifactMetadata(
                    id = a.id,
                    name = a.name,
                    maxRarity = a.maxRarity,
                    twoPieceBonus = a.twoPieceBonus,
                    fourPieceBonus = a.fourPieceBonus,
                    icon = a.icon,
                    route = a.route,
                    sortOrder = a.sortOrder,
                )
            }
        }
    }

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

    @Transaction
    suspend fun replaceDailyDomains(items: List<DailyDomainEntity>) {
        clearDailyDomains()
        if (items.isNotEmpty()) {
            upsertDailyDomains(items)
        }
    }

    @Query("SELECT * FROM wiki_stat_curves WHERE kind = :kind LIMIT 1")
    suspend fun getStatCurve(kind: String): StatCurveEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatCurves(items: List<StatCurveEntity>)

    @Transaction
    suspend fun syncMetadataAtomically(
        characters: List<CharacterEntity>,
        weapons: List<WeaponEntity>,
        artifacts: List<ArtifactEntity>,
        materials: List<MaterialEntity>,
        dailyDomains: List<DailyDomainEntity>,
        statCurves: List<StatCurveEntity>,
    ) {
        if (characters.isNotEmpty()) upsertCharactersPreservingDetails(characters)
        if (weapons.isNotEmpty()) upsertWeaponsPreservingDetails(weapons)
        if (artifacts.isNotEmpty()) upsertArtifactsPreservingDetails(artifacts)
        if (materials.isNotEmpty()) upsertMaterials(materials)
        if (dailyDomains.isNotEmpty()) replaceDailyDomains(dailyDomains)
        if (statCurves.isNotEmpty()) upsertStatCurves(statCurves)
    }
}

data class CharacterSummaryRow(
    val id: String,
    val name: String,
    val element: String?,
    val weaponType: String,
    val rarity: Int,
    val region: String,
    val regionDisplayName: String,
    val specialProp: String,
    val specialPropName: String,
    val icon: String,
    val route: String,
    val releaseTimestamp: Long,
    val hasDetailCached: Boolean,
)

data class WeaponSummaryRow(
    val id: Int,
    val name: String,
    val weaponType: String,
    val rarity: Int,
    val specialProp: String,
    val specialPropName: String,
    val icon: String,
    val route: String,
    val hasDetailCached: Boolean,
)

data class ArtifactSummaryRow(
    val id: Int,
    val name: String,
    val maxRarity: Int,
    val twoPieceBonus: String,
    val fourPieceBonus: String,
    val icon: String,
    val route: String,
    val sortOrder: Int,
    val hasDetailCached: Boolean,
)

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

    @Transaction
    suspend fun upsertByTarget(plan: BuildPlanEntity): Long {
        val existing = findByTarget(plan.targetType, plan.targetId)
        return upsert(plan.copy(id = existing?.id ?: plan.id))
    }

    @Query("DELETE FROM build_plans WHERE id = :id")
    suspend fun deleteById(id: Long)
}
