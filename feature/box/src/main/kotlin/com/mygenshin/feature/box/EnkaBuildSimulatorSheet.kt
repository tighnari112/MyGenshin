package com.mygenshin.feature.box

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.model.ArtifactBuildArchetype
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.DamageCalcInput
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.GenshinDamageEngine
import com.mygenshin.core.model.GenshinReactionKind
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsSlider
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import java.util.Locale
import kotlin.math.roundToInt

private val SimReactionChoices = listOf(
    GenshinReactionKind.NONE to "直伤",
    GenshinReactionKind.VAPORIZE_1_5 to "蒸发 1.5×",
    GenshinReactionKind.MELT_2_0 to "融化 2.0×",
    GenshinReactionKind.AGGRAVATE to "超激化",
    GenshinReactionKind.STAR_SWIRL to "星扩散",
)

/** Presets and gestures write through the same bounds, including effective stat caps. */
internal class SimDelta(val range: ClosedFloatingPointRange<Float>) {
    private var current by mutableFloatStateOf(0f)
    var value: Float
        get() = current
        set(next) {
            current = next.coerceIn(range)
        }

    val atLimit: Boolean get() = value >= range.endInclusive
}

internal class SimDeltas(
    input: DamageCalcInput,
    rawBase: Double,
    rawCritRatePct: Double = input.critRatePct,
    baseRangeMin: Float = -50f,
    baseRangeMax: Float = 60f,
) {
    val cr = SimDelta(
        maxOf(-35f, -rawCritRatePct.toFloat())..minOf(35f, (100.0 - rawCritRatePct).coerceAtLeast(0.0).toFloat()),
    )
    val cd = SimDelta(maxOf(-65f, (50 - input.critDmgPct).toFloat())..65f)
    val base = SimDelta(maxOf(baseRangeMin, ((100 - input.baseStat) * 100 / rawBase.coerceAtLeast(1.0)).toFloat())..baseRangeMax)
    val em = SimDelta(maxOf(-200f, -input.em.toFloat())..300f)
    val dmg = SimDelta(maxOf(-50f, -input.dmgBonusPct.toFloat())..60f)
    val canAddCrit: Boolean get() = !cr.atLimit && !cd.atLimit

    fun addCrit() {
        if (!canAddCrit) return
        cr.value += 3.3f
        cd.value += 6.6f
    }

    fun reset() {
        listOf(cr, cd, base, em, dmg).forEach { it.value = 0f }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EnkaBuildSimulatorSheet(
    show: Boolean,
    character: EnkaCharacter?,
    onDismiss: () -> Unit,
) {
    GsBottomSheet(
        show = show && character != null,
        title = "${character?.name ?: "角色"} · 圣遗物换装模拟",
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        if (character != null) {
            EnkaBuildSimulatorContent(
                character = character,
                onDismiss = onDismiss,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnkaBuildSimulatorContent(
    character: EnkaCharacter,
    onDismiss: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val spacing = GsTheme.spacing
    val archetype = remember(character) {
        ArtifactBuildEvaluator.evaluateEnkaCharacter(character).archetype
    }
    val isDefScaling = archetype == ArtifactBuildArchetype.DEF_CRIT ||
        archetype == ArtifactBuildArchetype.DEF_ER_SUPPORT
    val baseMainStatPct = if (isDefScaling) 58.3f else 46.6f
    val (baseLabel, currentBaseStat, rawBaseForPct) = remember(character, archetype) {
        when (archetype) {
            ArtifactBuildArchetype.HP_CRIT,
            ArtifactBuildArchetype.HP_CRIT_EM,
            ArtifactBuildArchetype.HP_ER_SUPPORT,
            -> Triple("生命值", character.maxHp.coerceAtLeast(1000.0), character.baseHp.takeIf { it > 0.0 } ?: (character.maxHp * 0.45))

            ArtifactBuildArchetype.DEF_CRIT,
            ArtifactBuildArchetype.DEF_ER_SUPPORT,
            -> Triple("防御力", character.def.coerceAtLeast(500.0), character.baseDef.takeIf { it > 0.0 } ?: (character.def * 0.45))

            else -> Triple("攻击力", character.atk.coerceAtLeast(800.0), character.baseAtk.takeIf { it > 0.0 } ?: (character.atk * 0.45))
        }
    }

    var reaction by remember(character.avatarId) {
        mutableStateOf(
            when (archetype) {
                ArtifactBuildArchetype.ATK_CRIT_EM, ArtifactBuildArchetype.HP_CRIT_EM -> GenshinReactionKind.VAPORIZE_1_5
                ArtifactBuildArchetype.EM_CRIT -> GenshinReactionKind.AGGRAVATE
                else -> GenshinReactionKind.NONE
            },
        )
    }

    val rawCurrentCr = (character.critRate * 100.0).coerceAtLeast(0.0)
    val currentCr = rawCurrentCr.coerceIn(5.0, 100.0)
    val currentCd = (character.critDmg * 100.0).coerceAtLeast(50.0)
    val currentDmgBonus = (character.elementalBonusValue * 100.0).coerceAtLeast(0.0)
    val currentEm = character.elementalMastery.coerceAtLeast(0.0)

    val baselineInput = remember(
        currentBaseStat,
        currentDmgBonus,
        currentCr,
        currentCd,
        currentEm,
        reaction,
        character.level,
    ) {
        DamageCalcInput(
            baseStat = currentBaseStat,
            multiplierPct = 200.0,
            dmgBonusPct = currentDmgBonus,
            critRatePct = currentCr,
            critDmgPct = currentCd,
            em = currentEm,
            reaction = reaction,
            useSkillBaseForStarReaction = reaction == GenshinReactionKind.STAR_SWIRL,
            charLevel = character.level.coerceIn(1, 100),
            enemyLevel = 90,
            enemyResPct = 10.0,
        )
    }

    val deltas = remember(character, isDefScaling) {
        SimDeltas(
            input = baselineInput,
            rawBase = rawBaseForPct,
            rawCritRatePct = rawCurrentCr,
            baseRangeMin = if (isDefScaling) -60f else -50f,
            baseRangeMax = if (isDefScaling) 65f else 60f,
        )
    }
    val simBaseStat = (currentBaseStat + rawBaseForPct * (deltas.base.value / 100.0)).coerceAtLeast(100.0)
    val simCr = (rawCurrentCr + deltas.cr.value).coerceIn(0.0, 100.0)
    val simCd = (currentCd + deltas.cd.value).coerceAtLeast(50.0)
    val simEm = (currentEm + deltas.em.value).coerceAtLeast(0.0)
    val simDmgBonus = (currentDmgBonus + deltas.dmg.value).coerceAtLeast(0.0)

    val (baseRes, comparison) = remember(
        baselineInput,
        simBaseStat,
        simCr,
        simCd,
        simEm,
        simDmgBonus,
    ) {
        val simInput = baselineInput.copy(
            baseStat = simBaseStat,
            critRatePct = simCr,
            critDmgPct = simCd,
            em = simEm,
            dmgBonusPct = simDmgBonus,
        )
        val (b, list) = GenshinDamageEngine.compareBuilds(baselineInput, listOf("模拟" to simInput))
        b to list.first()
    }

    Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live comparison readout card
            val deltaPrefix = if (comparison.deltaPct >= 0.0) "+" else ""
            val deltaColor = when {
                comparison.deltaPct > 0.05 -> colorScheme.primary
                comparison.deltaPct < -0.05 -> colorScheme.error
                else -> colorScheme.onSurfaceVariantSummary
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = "${archetype.displayName} · 200% 倍率",
                        modifier = Modifier.weight(1f),
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    GsText(
                        text = String.format(Locale.US, "%s%.2f%%", deltaPrefix, comparison.deltaPct),
                        style = GsTheme.typography.numberTitle,
                        color = deltaColor,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        GsText(
                            text = "当前期望 / 暴击",
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        GsText(
                            text = "${baseRes.expected.roundToInt()} / ${baseRes.crit.roundToInt()}",
                            style = GsTheme.typography.numberBody,
                            color = colorScheme.onSurface,
                        )
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        GsText(
                            text = "换装后期望 / 暴击",
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        GsText(
                            text = "${comparison.expected.roundToInt()} / ${comparison.crit.roundToInt()}",
                            style = GsTheme.typography.numberBody,
                            color = deltaColor,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .couiVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Reaction switcher
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SimReactionChoices.forEach { (kind, label) ->
                        GsChip(
                            label = label,
                            selected = reaction == kind,
                            onClick = { reaction = kind },
                        )
                    }
                }

                // One-tap artifact swap presets
                GsText(
                    text = "一键换装情景",
                    style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GsChip(
                        label = "暴伤头→暴击头",
                        selected = false,
                        onClick = {
                            deltas.cr.value = 31.1f
                            deltas.cd.value = -62.2f
                        },
                    )
                    GsChip(
                        label = "暴击头→暴伤头",
                        selected = false,
                        onClick = {
                            deltas.cr.value = -31.1f
                            deltas.cd.value = 62.2f
                        },
                    )
                    GsChip(
                        label = "${baseLabel}沙→精通沙",
                        selected = false,
                        onClick = {
                            deltas.base.value = -baseMainStatPct
                            deltas.em.value = 187f
                        },
                    )
                    GsChip(
                        label = "精通沙→${baseLabel}沙",
                        selected = false,
                        onClick = {
                            deltas.base.value = baseMainStatPct
                            deltas.em.value = -187f
                        },
                    )
                    GsChip(
                        label = "属伤杯→${baseLabel}杯",
                        selected = false,
                        onClick = {
                            deltas.dmg.value = -46.6f
                            deltas.base.value = baseMainStatPct
                        },
                    )
                    GsTextButton(
                        text = if (deltas.canAddCrit) "+2 词条双暴" else "双暴已达上限",
                        enabled = deltas.canAddCrit,
                        onClick = deltas::addCrit,
                        modifier = Modifier.heightIn(min = 40.dp),
                    )
                }

                // Fine-grained sliders
                SimDeltaSlider(
                    label = "暴击率变化（换装后 ${String.format(Locale.US, "%.1f%%", simCr)}）",
                    delta = deltas.cr,
                    valueText = String.format(Locale.US, "%+.1f%%", deltas.cr.value),
                )
                SimDeltaSlider(
                    label = "暴击伤害变化（换装后 ${String.format(Locale.US, "%.1f%%", simCd)}）",
                    delta = deltas.cd,
                    valueText = String.format(Locale.US, "%+.1f%%", deltas.cd.value),
                )
                SimDeltaSlider(
                    label = "${baseLabel}% 变化（换装后 ${simBaseStat.roundToInt()}）",
                    delta = deltas.base,
                    valueText = String.format(Locale.US, "%+.1f%%", deltas.base.value),
                )
                SimDeltaSlider(
                    label = "元素精通变化（换装后 ${simEm.roundToInt()}）",
                    delta = deltas.em,
                    valueText = String.format(Locale.US, "%+.0f", deltas.em.value),
                )
                SimDeltaSlider(
                    label = "增伤区变化（换装后 ${String.format(Locale.US, "%.1f%%", simDmgBonus)}）",
                    delta = deltas.dmg,
                    valueText = String.format(Locale.US, "%+.1f%%", deltas.dmg.value),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GsTextButton(
                    text = "重置偏移",
                    onClick = deltas::reset,
                    modifier = Modifier.weight(1f),
                )
                GsTextButton(
                    text = "完成",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    primary = true,
                )
            }
            Spacer(Modifier.height(spacing.xs))
        }
}

@Composable
private fun SimDeltaSlider(
    label: String,
    delta: SimDelta,
    valueText: String,
) {
    val colorScheme = GsTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = label,
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            GsText(
                text = valueText,
                style = GsTheme.typography.numberBody,
                color = colorScheme.primary,
            )
        }
        GsSlider(
            value = delta.value,
            onValueChange = { delta.value = it },
            valueRange = delta.range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
