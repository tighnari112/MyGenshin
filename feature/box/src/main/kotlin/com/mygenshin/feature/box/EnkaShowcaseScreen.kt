package com.mygenshin.feature.box

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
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
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.gsBottomSheetSurface
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = "Enka 展柜查询",
            contentPadding = innerPadding,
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
        if (selectedProfile != null && selectedCharacter != null) {
            EnkaExportSheet(
                show = state.showExportSheet,
                uid = selectedProfile.uid,
                character = selectedCharacter,
                onDismiss = { onAction(EnkaShowcaseAction.DismissExportSheet) },
            )
            EnkaBuildSimulatorSheet(
                show = showSimulatorSheet,
                character = selectedCharacter,
                onDismiss = { showSimulatorSheet = false },
            )
        }
    }
}

@Composable
private fun EnkaUidQueryCard(
    state: EnkaShowcaseUiState,
    onAction: (EnkaShowcaseAction) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Text(
            text = "免登录查询 Enka 公开角色展柜",
            style = MiuixTheme.textStyles.subtitle,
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
            TextButton(
                text = if (state.isLoading) "查询中…" else "查询",
                onClick = { onAction(EnkaShowcaseAction.SubmitQuery) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
        if (state.isLoading) {
            InfiniteProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
        }
        if (state.errorMessage != null) {
            Text(
                text = state.errorMessage,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.error,
            )
            Spacer(Modifier.height(6.dp))
        }
        if (state.savedProfiles.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "历史查询",
                style = MiuixTheme.textStyles.footnote1,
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
    val colorScheme = MiuixTheme.colorScheme
    val shapes = GsTheme.shapes
    Row(
        modifier = Modifier
            .height(36.dp)
            .squircleClip(shapes.chip)
            .squircleBackground(
                color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                cornerRadius = shapes.chip,
            )
            .squircleBorder(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.55f),
                cornerRadius = shapes.chip,
            )
            .clickable(onClick = onSelect)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (nickname.isNotBlank()) "$nickname · $uid" else uid,
            style = MiuixTheme.textStyles.body2,
            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(GsIcons.Close, weight = SymbolWeights.Regular),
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
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.nickname.ifBlank { "旅行者" },
                    style = GsTheme.emphasized(MiuixTheme.textStyles.title3, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "UID ${profile.uid}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            TextButton(
                text = if (isLoading) "刷新中…" else "刷新",
                onClick = onRefresh,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
        if (profile.signature.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = profile.signature,
                style = MiuixTheme.textStyles.body2,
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
    val colorScheme = MiuixTheme.colorScheme
    val colors = GsTheme.colors
    val shapes = GsTheme.shapes
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    ) {
        Text(
            text = "公开角色展柜（${characters.size}）",
            modifier = Modifier.padding(horizontal = 12.dp),
            style = MiuixTheme.textStyles.subtitle,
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
                        .squircleClip(shapes.chip)
                        .squircleBackground(
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                            cornerRadius = shapes.chip,
                        )
                        .then(
                            if (selected) {
                                Modifier.squircleBorder(
                                    width = 1.5.dp,
                                    color = colorScheme.primary,
                                    cornerRadius = shapes.chip,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable { onSelect(character.avatarId) }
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
                                    Text(
                                        text = character.name.take(1),
                                        style = GsTheme.emphasized(MiuixTheme.textStyles.title3, FontWeight.SemiBold),
                                        color = colors.onRarity,
                                    )
                                },
                            )
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = character.name,
                        style = MiuixTheme.textStyles.footnote2,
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
    val colorScheme = MiuixTheme.colorScheme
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
                            Text(
                                text = character.name.take(1),
                                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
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
                Text(
                    text = character.name,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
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
                Text(
                    text = "圣遗物总双暴分 (CV)",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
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
                    Text(
                        text = "${buildEval.archetype.displayName} · ${buildEval.grade.code} ${buildEval.grade.label}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = String.format(java.util.Locale.US, "有效 %.1f 词条", buildEval.totalEffectiveRolls),
                        style = GsTheme.typography.numberTitle,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            } else {
                Text(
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
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        Text(
            text = "武器与天赋",
            style = MiuixTheme.textStyles.subtitle,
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
                    Text(
                        text = weapon.name,
                        style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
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
                        Text(
                            text = detail,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            Text(
                text = "未检测到已装备武器",
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "天赋等级",
            style = MiuixTheme.textStyles.subtitle,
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
    val colorScheme = MiuixTheme.colorScheme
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
                    Text(
                        text = artifact.slotName.ifBlank { "圣遗物" },
                        modifier = Modifier.weight(1f),
                        style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    EnkaTag(text = "+${artifact.level}")
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artifact.setName.ifBlank { "圣遗物" },
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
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
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Text(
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
            Text(
                text = "主词条",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            Text(
                text = "${artifact.mainStat.propName} ${artifact.mainStat.valueText}".trim(),
                style = GsTheme.typography.numberBody,
                color = colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (artifact.subStats.isEmpty()) {
            Text(
                text = "暂无副词条",
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                artifact.subStats.forEach { sub ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = sub.propName,
                            modifier = Modifier.weight(1f),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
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
    val colorScheme = MiuixTheme.colorScheme
    var expanded by remember(ranked) { mutableStateOf(false) }
    val topRanks = ranked.indices.filter { it < 3 || ranked[it].first.avatarId == selectedAvatarId }
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "有效词条排行",
                modifier = Modifier.weight(1f),
                style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            if (ranked.size > topRanks.size || expanded) {
                TextButton(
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleClip(GsTheme.shapes.tag)
                        .squircleBackground(
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            cornerRadius = GsTheme.shapes.tag,
                        )
                        .clickable { onSelect(ch.avatarId) }
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "#${idx + 1}",
                        style = GsTheme.typography.numberCaption,
                        color = when {
                            selected -> colorScheme.onPrimaryContainer
                            idx == 0 -> colorScheme.primary
                            else -> colorScheme.onSurfaceVariantSummary
                        },
                    )
                    Text(
                        text = ch.name,
                        modifier = Modifier.weight(1f),
                        style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.Medium),
                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = eval.archetype.displayName,
                        style = MiuixTheme.textStyles.footnote2,
                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                    Text(
                        text = String.format(java.util.Locale.US, "%.1f · %s", eval.totalEffectiveRolls, eval.grade.code),
                        style = GsTheme.typography.numberBody,
                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.primary,
                        maxLines = 1,
                    )
                }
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
                TextButton(
                    text = "换装模拟",
                    onClick = onSimulate,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                TextButton(
                    text = "导出练度卡",
                    onClick = onExport,
                    colors = ButtonDefaults.textButtonColors(),
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                TextButton(
                    text = "查看图鉴",
                    onClick = onOpenDetail,
                    colors = ButtonDefaults.textButtonColors(),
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
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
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
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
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
            .squircleClip(cornerRadius = GsTheme.shapes.avatarMedium)
            .background(colors.rarity(rarity).brush()),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = contentDescription,
            modifier = Modifier.matchParentSize(),
            fallback = {
                Text(
                    text = contentDescription.take(1),
                    style = MiuixTheme.textStyles.body2,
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
    uid: String,
    character: EnkaCharacter,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = GsTheme.isDark
    val colorScheme = MiuixTheme.colorScheme
    var template by remember { mutableStateOf(ShareCardTemplate.COMPACT) }
    var hideUid by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val cardData = remember(uid, character) { buildEnkaShareCardData(uid, character) }
    val bitmap = if (show) {
        remember(cardData, template, hideUid, isDark) {
            CharacterCardExporter.renderCardBitmap(cardData, template, hideUid, isDark)
        }
    } else {
        null
    }
    OverlayBottomSheet(
        show = show,
        title = "导出练度卡",
        onDismissRequest = onDismiss,
        surface = gsBottomSheetSurface(),
    ) {
        if (bitmap == null) return@OverlayBottomSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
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
            SwitchPreference(
                checked = hideUid,
                onCheckedChange = {
                    hideUid = it
                    feedback = null
                },
                title = "隐藏 UID",
                summary = "导出图片中隐藏玩家 UID",
            )
            Spacer(Modifier.height(10.dp))
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "练度卡预览",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .squircleClip(GsTheme.shapes.cardInner),
                contentScale = ContentScale.Fit,
            )
            if (feedback != null) {
                Spacer(Modifier.height(8.dp))
                val message = feedback.orEmpty()
                Text(
                    text = message,
                    style = MiuixTheme.textStyles.body2,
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
                    TextButton(
                        text = if (saving) "保存中…" else "保存到相册",
                        onClick = {
                            if (!saving) {
                                saving = true
                                feedback = null
                                scope.launch {
                                    val result = CharacterCardExporter.saveToGallery(
                                        context = context,
                                        bitmap = bitmap,
                                        fileNamePrefix = "character_${character.avatarId}",
                                    )
                                    feedback = result.fold(
                                        onSuccess = { "已保存到相册：$it" },
                                        onFailure = { "保存失败：${it.message ?: "未知错误"}" },
                                    )
                                    saving = false
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    TextButton(
                        text = "系统分享",
                        onClick = {
                            feedback = null
                            scope.launch {
                                val result = CharacterCardExporter.createShareIntent(
                                    context = context,
                                    bitmap = bitmap,
                                    fileNamePrefix = "character_${character.avatarId}",
                                )
                                result.fold(
                                    onSuccess = { intent ->
                                        runCatching {
                                            context.startActivity(
                                                Intent.createChooser(intent, "分享角色练度卡"),
                                            )
                                        }.onFailure { error ->
                                            feedback = "分享失败：${error.message ?: "无法调起系统分享"}"
                                        }
                                    },
                                    onFailure = { error ->
                                        feedback = "分享失败：${error.message ?: "未知错误"}"
                                    },
                                )
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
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
