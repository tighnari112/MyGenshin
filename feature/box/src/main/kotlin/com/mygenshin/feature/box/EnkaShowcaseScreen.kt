package com.mygenshin.feature.box

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.icon.Icon
import com.itos.coui.layout.Item
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.ArtifactBuildEvaluation
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.ArtifactPieceEvaluation
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.EnkaArtifact
import com.mygenshin.core.model.EnkaArtifactStat
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.EnkaRepository
import com.mygenshin.core.model.EnkaWeapon
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.ShareCardTemplate
import com.mygenshin.core.ui.CharacterCardExporter
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsIconButton
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsSwitchPreference
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import kotlinx.coroutines.launch

@Composable
fun EnkaShowcaseRoute(
    enkaRepository: EnkaRepository,
    onBack: () -> Unit,
    onOpenCharacterDetail: (characterId: String) -> Unit,
) {
    val viewModel: EnkaShowcaseViewModel = viewModel(
        factory = EnkaShowcaseViewModel.factory(enkaRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    EnkaShowcaseScreen(
        state = state,
        onAction = viewModel::onAction,
        onBack = onBack,
        onOpenCharacterDetail = onOpenCharacterDetail,
    )
}

@Composable
fun EnkaShowcaseScreen(
    state: EnkaShowcaseUiState,
    onAction: (EnkaShowcaseAction) -> Unit,
    onBack: () -> Unit = {},
    onOpenCharacterDetail: (characterId: String) -> Unit = {},
) {
    val selectedBuildEval: ArtifactBuildEvaluation? = remember(state.selectedCharacter) {
        state.selectedCharacter?.takeIf { it.artifacts.isNotEmpty() }?.let {
            ArtifactBuildEvaluator.evaluateEnkaCharacter(it)
        }
    }
    var showSimulatorSheet by remember(state.selectedCharacter?.avatarId) { mutableStateOf(false) }
    val rankedCharacters = remember(state.selectedProfile?.characters) {
        state.selectedProfile?.characters
            ?.map { ch -> ch to ArtifactBuildEvaluator.evaluateEnkaCharacter(ch) }
            ?.sortedByDescending { it.second.totalEffectiveRolls }
            .orEmpty()
    }
    GsPage(
        contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        title = "Enka 展柜查询",
    ) {
        item(key = "enka_uid_query") {
            EnkaUidQueryCard(state = state, onAction = onAction)
        }
        val profile = state.selectedProfile
        if (profile != null) {
            item(key = "enka_player_profile") {
                EnkaPlayerProfileCard(
                    profile = profile,
                    isLoading = state.isLoading,
                    onRefresh = { onAction(EnkaShowcaseAction.RefreshProfile) },
                )
            }
            if (profile.characters.isEmpty()) {
                item(key = "enka_characters_empty") {
                    GsCard {
                        GsEmptyState(
                            title = "该玩家暂未公开角色展柜",
                            description = "请在游戏内个人资料中开启展示详情",
                            icon = GsIcons.TabBox,
                        )
                    }
                }
            } else {
                if (rankedCharacters.size >= 2) {
                    item(key = "enka_effective_rolls_leaderboard") {
                        EnkaEffectiveRollsLeaderboardCard(
                            ranked = rankedCharacters,
                            selectedAvatarId = state.selectedCharacter?.avatarId,
                            onSelect = { avatarId ->
                                onAction(EnkaShowcaseAction.SelectCharacter(avatarId))
                            },
                        )
                    }
                }
                item(key = "enka_character_selector") {
                    EnkaCharacterSelector(
                        characters = profile.characters,
                        selectedAvatarId = state.selectedCharacter?.avatarId,
                        onSelect = { avatarId ->
                            onAction(EnkaShowcaseAction.SelectCharacter(avatarId))
                        },
                    )
                }
                val character = state.selectedCharacter
                if (character != null) {
                    item(key = "enka_character_stats_${character.avatarId}") {
                        EnkaCharacterStatsCard(
                            character = character,
                            profileUid = profile.uid,
                            buildEval = selectedBuildEval,
                        )
                    }
                    item(key = "enka_character_actions_${character.avatarId}") {
                        EnkaCharacterActionsCard(
                            onSimulate = { showSimulatorSheet = true },
                            onExport = { onAction(EnkaShowcaseAction.OpenExportSheet) },
                            onOpenDetail = {
                                onOpenCharacterDetail(character.avatarId.toString())
                            },
                        )
                    }
                    item(key = "enka_character_weapon_${character.avatarId}") {
                        EnkaWeaponTalentCard(character = character)
                    }
                    character.artifacts.take(5).forEachIndexed { idx, artifact ->
                        item(key = "enka_artifact_${character.avatarId}_${artifact.equipType}_${artifact.itemId}") {
                            EnkaArtifactCard(
                                artifact = artifact,
                                pieceEvaluation = selectedBuildEval?.pieces?.getOrNull(idx),
                            )
                        }
                    }
                }
            }
        }
    }

    val selectedProfile = state.selectedProfile
    val selectedCharacter = state.selectedCharacter
    EnkaExportSheet(
        show = state.showExportSheet && selectedProfile != null && selectedCharacter != null,
        uid = selectedProfile?.uid,
        character = selectedCharacter,
        onDismiss = { onAction(EnkaShowcaseAction.DismissExportSheet) },
    )
    EnkaBuildSimulatorSheet(
        show = showSimulatorSheet && selectedCharacter != null,
        character = selectedCharacter,
        onDismiss = { showSimulatorSheet = false },
    )
}

@Composable
private fun EnkaUidQueryCard(
    state: EnkaShowcaseUiState,
    onAction: (EnkaShowcaseAction) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        GsText(
            text = "免登录查询 Enka 公开角色展柜",
            style = GsTheme.textStyles.subtitle,
            color = colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        GsTextField(
            value = state.queryUid,
            onValueChange = { onAction(EnkaShowcaseAction.UpdateQueryUid(it)) },
            modifier = Modifier.fillMaxWidth(),
            label = "输入 9–10 位原神 UID",
            useLabelAsPlaceholder = true,
            singleLine = true,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsTextButton(
                text = if (state.isLoading) "查询中…" else "查询",
                onClick = { onAction(EnkaShowcaseAction.SubmitQuery) },
                primary = true,
            )
        }
        if (state.isLoading) {
            GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
        }
        if (state.errorMessage != null) {
            GsText(
                text = state.errorMessage,
                style = GsTheme.textStyles.body2,
                color = colorScheme.error,
            )
            Spacer(Modifier.height(6.dp))
        }
        if (state.savedProfiles.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            GsText(
                text = "历史查询",
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.savedProfiles.forEach { saved ->
                    EnkaSavedProfileChip(
                        uid = saved.uid,
                        nickname = saved.nickname,
                        selected = saved.uid == state.selectedProfile?.uid,
                        onSelect = {
                            onAction(EnkaShowcaseAction.SelectSavedProfile(saved.uid))
                        },
                        onDelete = {
                            onAction(EnkaShowcaseAction.DeleteSavedProfile(saved.uid))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EnkaSavedProfileChip(
    uid: String,
    nickname: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GsChip(
            label = if (nickname.isNotBlank()) "$nickname · $uid" else uid,
            selected = selected,
            onClick = onSelect,
        )
        GsIconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = GsIcons.Close,
                contentDescription = "删除历史 UID $uid",
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun EnkaPlayerProfileCard(
    profile: EnkaProfile,
    isLoading: Boolean,
    onRefresh: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = profile.nickname.ifBlank { "旅行者" },
                    style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = "UID ${profile.uid}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            GsTextButton(
                text = if (isLoading) "刷新中…" else "刷新",
                onClick = onRefresh,
                primary = true,
            )
        }
        if (profile.signature.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            GsText(
                text = profile.signature,
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EnkaStatTile(
                label = "冒险等阶",
                value = "AR ${profile.level}",
                modifier = Modifier.weight(1f),
            )
            EnkaStatTile(
                label = "世界等级",
                value = "WL ${profile.worldLevel}",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EnkaStatTile(
                label = "成就数",
                value = profile.finishAchievementNum.toString(),
                modifier = Modifier.weight(1f),
            )
            EnkaStatTile(
                label = "深渊层数",
                value = enkaAbyssText(profile),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun enkaAbyssText(profile: EnkaProfile): String = when {
    profile.towerFloorIndex <= 0 -> "未挑战"
    profile.towerLevelIndex > 0 -> "${profile.towerFloorIndex}-${profile.towerLevelIndex}"
    else -> "${profile.towerFloorIndex} 层"
}

@Composable
private fun EnkaCharacterSelector(
    characters: List<EnkaCharacter>,
    selectedAvatarId: Int?,
    onSelect: (Int) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val shapes = GsTheme.shapes
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    ) {
        GsText(
            text = "公开角色展柜（${characters.size}）",
            modifier = Modifier.padding(horizontal = 12.dp),
            style = GsTheme.textStyles.subtitle,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            characters.forEach { character ->
                val selected = character.avatarId == selectedAvatarId
                Column(
                    modifier = Modifier
                        .width(76.dp)
                        .gsClip(shapes.chip)
                        .gsBackground(
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                            cornerRadius = shapes.chip,
                        )
                        .then(
                            if (selected) {
                                Modifier.gsBorder(
                                    width = 1.5.dp,
                                    color = colorScheme.primary,
                                    cornerRadius = shapes.chip,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .gsSpringPress()
                        .gsClickable { onSelect(character.avatarId) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GsAvatar(
                        name = character.name,
                        rarity = character.rarity,
                        element = character.element,
                        size = GsAvatarSize.Medium,
                        badgeText = "C${character.constellation}",
                        image = {
                            GsNetworkImage(
                                icon = character.icon,
                                contentDescription = character.name,
                                modifier = Modifier.matchParentSize(),
                                fallback = {
                                    GsText(
                                        text = character.name.take(1),
                                        style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                                        color = colors.onRarity,
                                    )
                                },
                            )
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    GsText(
                        text = character.name,
                        style = GsTheme.textStyles.footnote2,
                        color = if (selected) colorScheme.primary else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun EnkaCharacterStatsCard(
    character: EnkaCharacter,
    profileUid: String,
    buildEval: ArtifactBuildEvaluation? = null,
) {
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val stats = remember(character) { enkaPrimaryStats(character) }
    val totalCv = remember(character) { enkaTotalCritValue(character) }
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsAvatar(
                name = character.name,
                rarity = character.rarity,
                element = character.element,
                size = GsAvatarSize.Small,
                image = {
                    GsNetworkImage(
                        icon = character.icon,
                        contentDescription = character.name,
                        modifier = Modifier.matchParentSize(),
                        fallback = {
                            GsText(
                                text = character.name.take(1),
                                style = GsTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onRarity,
                            )
                        },
                    )
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                GsText(
                    text = character.name,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = "Lv.${character.level} · C${character.constellation} · 好感 ${character.friendship}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = "圣遗物总双暴分 (CV)",
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                GsText(
                    text = formatEnkaCritValue(totalCv),
                    style = GsTheme.typography.numberTitle,
                    color = colorScheme.primary,
                    maxLines = 1,
                )
            }
            if (buildEval != null) {
                Column(
                    modifier = Modifier.weight(1.3f),
                    horizontalAlignment = Alignment.End,
                ) {
                    GsText(
                        text = "${buildEval.archetype.displayName} · ${buildEval.grade.code} ${buildEval.grade.label}",
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    GsText(
                        text = String.format(java.util.Locale.US, "有效 %.1f 词条", buildEval.totalEffectiveRolls),
                        style = GsTheme.typography.numberTitle,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            } else {
                GsText(
                    text = "UID $profileUid",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        stats.chunked(2).forEachIndexed { index, rowStats ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowStats.forEach { (label, value) ->
                    EnkaStatTile(
                        label = label,
                        value = value,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowStats.size < 2) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EnkaWeaponTalentCard(character: EnkaCharacter) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        GsText(
            text = "武器与天赋",
            style = GsTheme.textStyles.subtitle,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(8.dp))
        val weapon = character.weapon
        if (weapon != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EnkaIconBox(
                    icon = weapon.icon,
                    contentDescription = weapon.name,
                    rarity = weapon.rarity,
                    size = 56.dp,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                ) {
                    GsText(
                        text = weapon.name,
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    GsText(
                        text = "Lv.${weapon.level} · 精炼 ${weapon.refinement} 阶",
                        style = GsTheme.typography.numberCaption,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                    if (weapon.baseAtk > 0.0 || weapon.subStatName.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        val detail = buildList {
                            if (weapon.baseAtk > 0.0) {
                                add("基础攻击 ${formatEnkaInt(weapon.baseAtk)}")
                            }
                            if (weapon.subStatName.isNotBlank()) {
                                add("${weapon.subStatName} ${weapon.subStatValueText}".trim())
                            }
                        }.joinToString(" · ")
                        GsText(
                            text = detail,
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            GsText(
                text = "未检测到已装备武器",
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(12.dp))
        GsText(
            text = "天赋等级",
            style = GsTheme.textStyles.subtitle,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val levels = character.skillLevels
            listOf("A · 普攻", "E · 战技", "Q · 爆发").forEachIndexed { index, label ->
                val level = levels.getOrNull(index)
                EnkaStatTile(
                    label = label,
                    value = if (level != null) "Lv.$level" else "—",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EnkaArtifactCard(
    artifact: EnkaArtifact,
    pieceEvaluation: ArtifactPieceEvaluation? = null,
) {
    val colorScheme = GsTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EnkaIconBox(
                icon = artifact.icon,
                contentDescription = artifact.slotName.ifBlank { "圣遗物" },
                rarity = artifact.rarity,
                size = 48.dp,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = artifact.slotName.ifBlank { "圣遗物" },
                        modifier = Modifier.weight(1f),
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    EnkaTag(text = "+${artifact.level}")
                }
                Spacer(Modifier.height(2.dp))
                GsText(
                    text = artifact.setName.ifBlank { "圣遗物" },
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                GsText(
                    text = if (pieceEvaluation != null) {
                        String.format(
                            java.util.Locale.US,
                            "有效 %.1f · %s",
                            pieceEvaluation.effectiveRolls,
                            pieceEvaluation.grade.code,
                        )
                    } else {
                        "单件 CV"
                    },
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                GsText(
                    text = "CV ${formatEnkaCritValue(artifact.critValue)}",
                    style = GsTheme.typography.numberBody,
                    color = colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "主词条",
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            GsText(
                text = "${artifact.mainStat.propName} ${artifact.mainStat.valueText}".trim(),
                style = GsTheme.typography.numberBody,
                color = colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (artifact.subStats.isEmpty()) {
            GsText(
                text = "暂无副词条",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                artifact.subStats.forEach { sub ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GsText(
                            text = sub.propName,
                            modifier = Modifier.weight(1f),
                            style = GsTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(8.dp))
                        GsText(
                            text = sub.valueText,
                            style = GsTheme.typography.numberBody,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EnkaEffectiveRollsLeaderboardCard(
    ranked: List<Pair<EnkaCharacter, ArtifactBuildEvaluation>>,
    selectedAvatarId: Int?,
    onSelect: (Int) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    var expanded by remember(ranked) { mutableStateOf(false) }
    val topRanks = ranked.indices.filter { it < 3 || ranked[it].first.avatarId == selectedAvatarId }
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "有效词条排行",
                modifier = Modifier.weight(1f),
                style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            if (ranked.size > topRanks.size || expanded) {
                GsTextButton(
                    text = if (expanded) "收起" else "展开全部",
                    modifier = Modifier.heightIn(min = 44.dp),
                    onClick = { expanded = !expanded },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val indices = if (expanded) ranked.indices.toList() else topRanks
            indices.forEach { idx ->
                val (ch, eval) = ranked[idx]
                val selected = ch.avatarId == selectedAvatarId
                Item(
                    modifier = Modifier.gsClip(GsTheme.shapes.tag).gsBackground(
                        if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        GsTheme.shapes.tag,
                    ),
                    onClick = { onSelect(ch.avatarId) },
                    title = { GsText("#${idx + 1}  ${ch.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    summary = { GsText(eval.archetype.displayName, style = GsTheme.textStyles.footnote2) },
                    trailing = {
                        GsText(
                            text = String.format(java.util.Locale.US, "%.1f · %s", eval.totalEffectiveRolls, eval.grade.code),
                            style = GsTheme.typography.numberBody,
                            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.primary,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun EnkaCharacterActionsCard(
    onSimulate: () -> Unit,
    onExport: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GsTextButton(
                    text = "换装模拟",
                    onClick = onSimulate,
                    primary = true,
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GsTextButton(
                    text = "导出练度卡",
                    onClick = onExport,
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GsTextButton(
                    text = "查看图鉴",
                    onClick = onOpenDetail,
                )
            }
        }
    }
}

@Composable
private fun EnkaStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueStyle: TextStyle? = null,
) {
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = modifier
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        GsText(
            text = value,
            style = valueStyle ?: GsTheme.typography.numberBody,
            color = colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun EnkaTag(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    Box(
        modifier = modifier
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsText(
            text = text,
            style = GsTheme.typography.badge,
            color = colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun EnkaIconBox(
    icon: String,
    contentDescription: String,
    rarity: Rarity,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
) {
    val colors = GsTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .gsClip(cornerRadius = GsTheme.shapes.avatarMedium)
            .background(colors.rarity(rarity).brush()),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = contentDescription,
            modifier = Modifier.matchParentSize(),
            fallback = {
                GsText(
                    text = contentDescription.take(1),
                    style = GsTheme.textStyles.body2,
                    color = colors.onRarity,
                    maxLines = 1,
                )
            },
        )
    }
}

@Composable
private fun EnkaExportSheet(
    show: Boolean,
    uid: String?,
    character: EnkaCharacter?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appDark = GsTheme.isDark
    val colorScheme = GsTheme.colorScheme
    var template by remember { mutableStateOf(ShareCardTemplate.DETAILED) }
    var cardDark by remember(appDark) { mutableStateOf(appDark) }
    var hideUid by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var rendering by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val cardData = remember(uid, character) {
        if (uid != null && character != null) buildEnkaShareCardData(uid, character) else null
    }

    LaunchedEffect(show, cardData, template, hideUid, cardDark) {
        if (!show || cardData == null) {
            bitmap = null
            rendering = false
            return@LaunchedEffect
        }
        rendering = true
        feedback = null
        bitmap = try {
            CharacterCardExporter.renderCardBitmapAsync(
                context = context,
                data = cardData,
                template = template,
                hideUid = hideUid,
                darkTheme = cardDark,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            feedback = "渲染失败：${e.message ?: "未知错误"}"
            null
        } finally {
            rendering = false
        }
    }

    GsBottomSheet(
        show = show,
        title = "导出角色面板卡",
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        val activeCharacter = character ?: return@GsBottomSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .couiVerticalScroll(rememberScrollState()),
        ) {
            GsSegmentedTabs(
                tabs = ShareCardTemplate.entries.map { it.displayName },
                selectedIndex = template.ordinal,
                onSelect = { index ->
                    template = ShareCardTemplate.entries[index.coerceIn(0, ShareCardTemplate.entries.lastIndex)]
                    feedback = null
                },
            )
            Spacer(Modifier.height(10.dp))
            GsSwitchPreference(
                checked = cardDark,
                onCheckedChange = {
                    cardDark = it
                    feedback = null
                },
                title = "深色典藏风格",
                summary = "关闭后切换为清透浅色卡片",
            )
            Spacer(Modifier.height(6.dp))
            GsSwitchPreference(
                checked = hideUid,
                onCheckedChange = {
                    hideUid = it
                    feedback = null
                },
                title = "隐藏 UID",
                summary = "导出图片中隐藏玩家 UID",
            )
            Spacer(Modifier.height(10.dp))
            val previewBitmap = bitmap
            if (previewBitmap != null) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "练度卡预览",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .gsClip(GsTheme.shapes.cardInner),
                        contentScale = ContentScale.Fit,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GsInfiniteProgressIndicator()
                        GsText(
                            text = "正在渲染高清面板卡…",
                            style = GsTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (feedback != null) {
                Spacer(Modifier.height(8.dp))
                val message = feedback.orEmpty()
                GsText(
                    text = message,
                    style = GsTheme.textStyles.body2,
                    color = if (message.contains("失败")) colorScheme.error else colorScheme.primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    GsTextButton(
                        text = if (saving) "保存中…" else "保存到相册",
                        enabled = !saving && !rendering && previewBitmap != null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val target = previewBitmap ?: return@GsTextButton
                            if (!saving) {
                                saving = true
                                feedback = null
                                scope.launch {
                                    val result = CharacterCardExporter.saveToGallery(
                                        context = context,
                                        bitmap = target,
                                        fileNamePrefix = "character_${activeCharacter.avatarId}",
                                    )
                                    feedback = result.fold(
                                        onSuccess = { "已保存到相册：$it" },
                                        onFailure = { "保存失败：${it.message ?: "未知错误"}" },
                                    )
                                    saving = false
                                }
                            }
                        },
                        primary = true,
                    )
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    GsTextButton(
                        text = "系统分享",
                        enabled = !saving && !rendering && previewBitmap != null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val target = previewBitmap ?: return@GsTextButton
                            if (saving) return@GsTextButton
                            saving = true
                            feedback = null
                            scope.launch {
                                try {
                                    val result = CharacterCardExporter.createShareIntent(
                                        context = context,
                                        bitmap = target,
                                        fileNamePrefix = "character_${activeCharacter.avatarId}",
                                    )
                                    result.onSuccess { intent ->
                                        runCatching {
                                            context.startActivity(
                                                Intent.createChooser(intent, "分享角色练度卡"),
                                            )
                                        }.onFailure { error ->
                                            feedback = "分享失败：${error.message ?: "无法调起系统分享"}"
                                        }
                                    }.onFailure { error ->
                                        feedback = "分享失败：${error.message ?: "未知错误"}"
                                    }
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private val PreviewEnkaArtifact = EnkaArtifact(
    itemId = 1,
    equipType = "EQUIP_BRACER",
    slotName = "生之花",
    setName = "绝缘之旗印",
    icon = "UI_RelicIcon_15020_4",
    rarity = Rarity.FIVE,
    level = 20,
    mainStat = EnkaArtifactStat(
        propId = "FIGHT_PROP_HP",
        propName = "生命值",
        valueText = "4780",
        rawValue = 4780.0,
    ),
    subStats = listOf(
        EnkaArtifactStat("FIGHT_PROP_CRITICAL", "暴击率", "10.5%", 10.5),
        EnkaArtifactStat("FIGHT_PROP_CRITICAL_HURT", "暴击伤害", "21.0%", 21.0),
    ),
    critValue = 42.0,
)

private val PreviewEnkaCharacter = EnkaCharacter(
    avatarId = 10000052,
    name = "雷电将军",
    element = ElementType.ELECTRO,
    rarity = Rarity.FIVE,
    icon = "UI_AvatarIcon_Shougun",
    level = 90,
    friendship = 10,
    constellation = 2,
    maxHp = 18752.0,
    atk = 1420.0,
    def = 812.0,
    critRate = 0.68,
    critDmg = 1.82,
    energyRecharge = 2.74,
    elementalMastery = 65.0,
    elementalBonusName = "雷伤加成",
    elementalBonusValue = 0.466,
    skillLevels = listOf(9, 9, 10),
    weapon = EnkaWeapon(
        itemId = 13501,
        name = "薙草之稻光",
        icon = "UI_EquipIcon_Pole_Narukami",
        rarity = Rarity.FIVE,
        level = 90,
        promoteLevel = 6,
        refinement = 1,
        baseAtk = 608.0,
        subStatName = "元素充能效率",
        subStatValueText = "55.1%",
    ),
    artifacts = listOf(PreviewEnkaArtifact),
    totalArtifactCritValue = 42.0,
)

private val PreviewEnkaProfile = EnkaProfile(
    uid = "100000001",
    nickname = "旅行者",
    signature = "一心净土",
    level = 60,
    worldLevel = 9,
    finishAchievementNum = 1280,
    towerFloorIndex = 12,
    towerLevelIndex = 3,
    characters = listOf(PreviewEnkaCharacter),
)

@Preview(name = "Enka Showcase Light", showBackground = true)
@Composable
private fun EnkaShowcaseLightPreview() {
    GsPreviewSurface(dark = false) {
        EnkaShowcaseScreen(
            state = EnkaShowcaseUiState(
                queryUid = PreviewEnkaProfile.uid,
                savedProfiles = listOf(PreviewEnkaProfile),
                selectedProfile = PreviewEnkaProfile,
                selectedCharacterId = PreviewEnkaCharacter.avatarId,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Enka Showcase Dark", showBackground = true)
@Composable
private fun EnkaShowcaseDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        EnkaShowcaseScreen(
            state = EnkaShowcaseUiState(
                queryUid = PreviewEnkaProfile.uid,
                savedProfiles = listOf(PreviewEnkaProfile),
                selectedProfile = PreviewEnkaProfile,
                selectedCharacterId = PreviewEnkaCharacter.avatarId,
            ),
            onAction = {},
        )
    }
}
