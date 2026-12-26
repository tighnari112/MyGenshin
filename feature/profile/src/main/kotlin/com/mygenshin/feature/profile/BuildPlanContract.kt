package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanResinSchedule
import com.mygenshin.core.model.DayOfWeekKey
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

internal fun currentGenshinDayOfWeek(): DayOfWeekKey {
    val dow: DayOfWeek = ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).minusHours(4).dayOfWeek
        ?: return DayOfWeekKey.MONDAY
    return when (dow) {
        DayOfWeek.MONDAY -> DayOfWeekKey.MONDAY
        DayOfWeek.TUESDAY -> DayOfWeekKey.TUESDAY
        DayOfWeek.WEDNESDAY -> DayOfWeekKey.WEDNESDAY
        DayOfWeek.THURSDAY -> DayOfWeekKey.THURSDAY
        DayOfWeek.FRIDAY -> DayOfWeekKey.FRIDAY
        DayOfWeek.SATURDAY -> DayOfWeekKey.SATURDAY
        DayOfWeek.SUNDAY -> DayOfWeekKey.SUNDAY
    }
}

@Immutable
data class BuildPlanUiState(
    val plans: List<BuildPlan> = emptyList(),
    val pendingDelete: BuildPlan? = null,
    val ownedInventory: Map<Int, Int> = emptyMap(),
    val schedule: BuildPlanResinSchedule? = null,
    val selectedDay: DayOfWeekKey = currentGenshinDayOfWeek(),
)

sealed interface BuildPlanAction {
    data class OpenCharacter(val characterId: String) : BuildPlanAction
    data class OpenWeapon(val weaponId: Int) : BuildPlanAction
    data class RequestDelete(val plan: BuildPlan) : BuildPlanAction
    data object DismissDelete : BuildPlanAction
    data class ConfirmDelete(val planId: Long) : BuildPlanAction
    data class SelectDay(val day: DayOfWeekKey) : BuildPlanAction
    data class UpdateOwnedCount(val materialId: Int, val count: Int) : BuildPlanAction
    data object ClearInventory : BuildPlanAction
    data object Back : BuildPlanAction
}
