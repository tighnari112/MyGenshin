package com.mygenshin.feature.box

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.CharacterShareCardData
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaProfile
import java.util.Locale
import kotlin.math.roundToInt

private const val ENKA_UID_MIN_LENGTH = 9
private const val ENKA_UID_MAX_LENGTH = 10

@Immutable
data class EnkaShowcaseUiState(
    val queryUid: String = "",
    val savedProfiles: List<EnkaProfile> = emptyList(),
    val selectedProfile: EnkaProfile? = null,
    val selectedCharacterId: Int? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val showExportSheet: Boolean = false,
) {
    val selectedCharacter: EnkaCharacter?
        get() {
            val characters = selectedProfile?.characters.orEmpty()
            return characters.firstOrNull { it.avatarId == selectedCharacterId }
                ?: characters.firstOrNull()
        }
}

sealed interface EnkaShowcaseAction {
    data class UpdateQueryUid(val value: String) : EnkaShowcaseAction
    data object SubmitQuery : EnkaShowcaseAction
    data class SelectSavedProfile(val uid: String) : EnkaShowcaseAction
    data class DeleteSavedProfile(val uid: String) : EnkaShowcaseAction
    data object RefreshProfile : EnkaShowcaseAction
    data class SelectCharacter(val avatarId: Int) : EnkaShowcaseAction
    data object OpenExportSheet : EnkaShowcaseAction
    data object DismissExportSheet : EnkaShowcaseAction
}

fun isValidEnkaUid(uid: String): Boolean {
    val trimmed = uid.trim()
    return trimmed.length in ENKA_UID_MIN_LENGTH..ENKA_UID_MAX_LENGTH && trimmed.all { it.isDigit() }
}

fun formatEnkaInt(value: Double): String = value.roundToInt().toString()

fun formatEnkaPercent(ratio: Double): String =
    String.format(Locale.US, "%.1f%%", ratio * 100.0)

fun formatEnkaCritValue(value: Double): String =
    String.format(Locale.US, "%.1f", value)

fun enkaTotalCritValue(character: EnkaCharacter): Double {
    val summed = character.artifacts.sumOf { it.critValue }
    return if (summed > 0.0) summed else character.totalArtifactCritValue
}

fun enkaPrimaryStats(character: EnkaCharacter): List<Pair<String, String>> = buildList {
    add("生命值" to formatEnkaInt(character.maxHp))
    add("攻击力" to formatEnkaInt(character.atk))
    add("防御力" to formatEnkaInt(character.def))
    add("暴击率" to formatEnkaPercent(character.critRate))
    add("暴击伤害" to formatEnkaPercent(character.critDmg))
    add("元素充能" to formatEnkaPercent(character.energyRecharge))
    add("元素精通" to formatEnkaInt(character.elementalMastery))
    val bonusLabel = character.elementalBonusName.ifBlank { "元素/物伤加成" }
    val bonusValue = if (character.elementalBonusName.isNotBlank() && character.elementalBonusValue > 0.0) {
        formatEnkaPercent(character.elementalBonusValue)
    } else {
        "—"
    }
    add(bonusLabel to bonusValue)
}

fun enkaWeaponDetail(character: EnkaCharacter): String {
    val weapon = character.weapon ?: return ""
    return "Lv.${weapon.level} · 精${weapon.refinement} · 基础攻击 ${formatEnkaInt(weapon.baseAtk)}"
}

fun enkaSkillSummary(character: EnkaCharacter): String {
    val labels = listOf("A", "E", "Q")
    return character.skillLevels.take(3)
        .mapIndexed { index, level -> "${labels[index]} $level" }
        .joinToString(" / ")
}

fun enkaArtifactSummaries(character: EnkaCharacter): List<Triple<String, String, String>> =
    character.artifacts.map { artifact ->
        val slot = buildString {
            append(artifact.slotName.ifBlank { "圣遗物" })
            append(" +${artifact.level}")
        }
        val main = "${artifact.mainStat.propName} ${artifact.mainStat.valueText}".trim()
        val subs = artifact.subStats.joinToString(" · ") { sub ->
            "${sub.propName} ${sub.valueText}".trim()
        }
        Triple(slot, main, subs)
    }

fun buildEnkaShareCardData(
    uid: String,
    character: EnkaCharacter,
): CharacterShareCardData {
    val buildEval = if (character.artifacts.isNotEmpty()) {
        ArtifactBuildEvaluator.evaluateEnkaCharacter(character)
    } else {
        null
    }
    return CharacterShareCardData(
        characterName = character.name,
        uid = uid,
        element = character.element,
        rarity = character.rarity,
        level = character.level,
        constellation = character.constellation,
        friendship = character.friendship,
        weaponName = character.weapon?.name.orEmpty(),
        weaponDetail = enkaWeaponDetail(character),
        primaryStats = enkaPrimaryStats(character),
        skillSummary = enkaSkillSummary(character),
        artifactSummaries = enkaArtifactSummaries(character),
        totalCritValue = enkaTotalCritValue(character).takeIf { it > 0.0 },
        effectiveRollsSummary = buildEval?.compactSummary.orEmpty(),
    )
}
