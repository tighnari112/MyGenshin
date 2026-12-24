package com.mygenshin.app.data

import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomBuildPlanRepository(
    private val buildPlanDao: BuildPlanDao,
) : BuildPlanRepository {

    override fun observePlans(): Flow<List<BuildPlan>> =
        buildPlanDao.observePlans().map { list -> list.map { it.toDomain() } }

    override suspend fun upsertPlan(plan: BuildPlan): Long {
        val existing = if (plan.id == 0L) {
            buildPlanDao.findByTarget(plan.targetType.name, plan.targetId)
        } else {
            null
        }
        val toSave = plan.copy(
            id = existing?.id ?: plan.id,
            updatedAtMillis = System.currentTimeMillis(),
        )
        return buildPlanDao.upsert(toSave.toEntity())
    }

    override suspend fun deletePlan(id: Long) {
        buildPlanDao.deleteById(id)
    }
}
