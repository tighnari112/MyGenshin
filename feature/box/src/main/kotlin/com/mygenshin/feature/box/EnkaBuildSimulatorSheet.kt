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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.ArtifactBuildArchetype
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.DamageCalcInput
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.GenshinDamageEngine
import com.mygenshin.core.model.GenshinReactionKind
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.gsBottomSheetSurface
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

private val SimReactionChoices = listOf(
    GenshinReactionKind.NONE to "直伤",
    GenshinReactionKind.VAPORIZE_1_5 to "蒸发 1.5×",
    GenshinReactionKind.MELT_2_0 to "融化 2.0×",
    GenshinReactionKind.AGGRAVATE to "超激化",
    GenshinReactionKind.STAR_SWIRL to "星扩散",
)

/**
 * Interactive single-artifact swap & substat delta simulator powered directly by
 * [GenshinDamageEngine] and [ArtifactBuildEvaluator] — runs 100% locally at 120Hz.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EnkaBuildSimulatorSheet(
    show: Boolean,
    character: EnkaCharacter,
    onDismiss: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val archetype = remember(character) {
        ArtifactBuildEvaluator.evaluateEnkaCharacter(character).archetype
    }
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

    var deltaCrPct by remember(character.avatarId) { mutableFloatStateOf(0f) }
    var deltaCdPct by remember(character.avatarId) { mutableFloatStateOf(0f) }
    var deltaBasePct by remember(character.avatarId) { mutableFloatStateOf(0f) }
    var deltaEm by remember(character.avatarId) { mutableFloatStateOf(0f) }
    var deltaDmgPct by remember(character.avatarId) { mutableFloatStateOf(0f) }
    var reaction by remember(character.avatarId) {
        mutableStateOf(
            when (archetype) {
                ArtifactBuildArchetype.ATK_CRIT_EM, ArtifactBuildArchetype.HP_CRIT_EM -> GenshinReactionKind.VAPORIZE_1_5
                ArtifactBuildArchetype.EM_CRIT -> GenshinReactionKind.AGGRAVATE
                else -> GenshinReactionKind.NONE
            },
        )
    }

    val currentCr = (character.critRate * 100.0).coerceIn(5.0, 100.0)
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

    val simBaseStat = (currentBaseStat + rawBaseForPct * (deltaBasePct / 100.0)).coerceAtLeast(100.0)
    val simCr = (currentCr + deltaCrPct).coerceIn(0.0, 100.0)
    val simCd = (currentCd + deltaCdPct).coerceAtLeast(50.0)
    val simEm = (currentEm + deltaEm).coerceAtLeast(0.0)
    val simDmgBonus = (currentDmgBonus + deltaDmgPct).coerceAtLeast(0.0)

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

    OverlayBottomSheet(
        show = show,
        title = "${character.name} · 圣遗物换装模拟",
        onDismissRequest = onDismiss,
        surface = gsBottomSheetSurface(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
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
                    .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "等效 200% 倍率期望对比（${archetype.displayName}）",
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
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
                        Text(
                            text = "当前期望 / 暴击",
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "${baseRes.expected.roundToInt()} / ${baseRes.crit.roundToInt()}",
                            style = GsTheme.typography.numberBody,
                            color = colorScheme.onSurface,
                        )
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(
                            text = "换装后期望 / 暴击",
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "${comparison.expected.roundToInt()} / ${comparison.crit.roundToInt()}",
                            style = GsTheme.typography.numberBody,
                            color = deltaColor,
                        )
                    }
                }
            }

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
            Text(
                text = "一键换装情景",
                style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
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
                        deltaCrPct = 31.1f
                        deltaCdPct = -62.2f
                    },
                )
                GsChip(
                    label = "暴击头→暴伤头",
                    selected = false,
                    onClick = {
                        deltaCrPct = -31.1f
                        deltaCdPct = 62.2f
                    },
                )
                GsChip(
                    label = "${baseLabel}沙→精通沙",
                    selected = false,
                    onClick = {
                        deltaBasePct = -46.6f
                        deltaEm = 187f
                    },
                )
                GsChip(
                    label = "精通沙→${baseLabel}沙",
                    selected = false,
                    onClick = {
                        deltaBasePct = 46.6f
                        deltaEm = -187f
                    },
                )
                GsChip(
                    label = "属伤杯→${baseLabel}杯",
                    selected = false,
                    onClick = {
                        deltaDmgPct = -46.6f
                        deltaBasePct = 46.6f
                    },
                )
                GsChip(
                    label = "+2 词条双暴",
                    selected = false,
                    onClick = {
                        deltaCrPct += 3.3f
                        deltaCdPct += 6.6f
                    },
                )
            }

            // Fine-grained sliders
            SimDeltaSlider(
                label = "暴击率变化（当前 ${String.format(Locale.US, "%.1f%%", simCr)}）",
                value = deltaCrPct,
                valueRange = -35f..35f,
                valueText = String.format(Locale.US, "%+.1f%%", deltaCrPct),
                onValueChange = { deltaCrPct = it },
            )
            SimDeltaSlider(
                label = "暴击伤害变化（当前 ${String.format(Locale.US, "%.1f%%", simCd)}）",
                value = deltaCdPct,
                valueRange = -65f..65f,
                valueText = String.format(Locale.US, "%+.1f%%", deltaCdPct),
                onValueChange = { deltaCdPct = it },
            )
            SimDeltaSlider(
                label = "${baseLabel}% 变化（当前 ${simBaseStat.roundToInt()}）",
                value = deltaBasePct,
                valueRange = -50f..60f,
                valueText = String.format(Locale.US, "%+.1f%%", deltaBasePct),
                onValueChange = { deltaBasePct = it },
            )
            SimDeltaSlider(
                label = "元素精通变化（当前 ${simEm.roundToInt()}）",
                value = deltaEm,
                valueRange = -200f..300f,
                valueText = String.format(Locale.US, "%+.0f", deltaEm),
                onValueChange = { deltaEm = it },
            )
            SimDeltaSlider(
                label = "增伤区变化（当前 ${String.format(Locale.US, "%.1f%%", simDmgBonus)}）",
                value = deltaDmgPct,
                valueRange = -50f..60f,
                valueText = String.format(Locale.US, "%+.1f%%", deltaDmgPct),
                onValueChange = { deltaDmgPct = it },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "重置偏移",
                    onClick = {
                        deltaCrPct = 0f
                        deltaCdPct = 0f
                        deltaBasePct = 0f
                        deltaEm = 0f
                        deltaDmgPct = 0f
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(),
                )
                TextButton(
                    text = "完成",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            Spacer(Modifier.height(spacing.xs))
        }
    }
}

@Composable
private fun SimDeltaSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = valueText,
                style = GsTheme.typography.numberBody,
                color = colorScheme.primary,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
