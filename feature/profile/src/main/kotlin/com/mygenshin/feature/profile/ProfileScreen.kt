package com.mygenshin.feature.profile

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ThemeModeOptions = listOf("跟随系统", "浅色", "深色")

@Composable
fun ProfileRoute(
    contentPadding: PaddingValues,
    themeConfig: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
    onOpenCatalog: () -> Unit,
    activePlanCount: Int = 0,
    lastWikiSyncMillis: Long = 0L,
    isWikiSyncing: Boolean = false,
    onOpenBuildPlans: () -> Unit = {},
    onSyncWiki: () -> Unit = {},
    activeAccount: MiyousheAccount? = null,
    onOpenAccountManage: () -> Unit = {},
    onOpenLogin: () -> Unit = {},
    onOpenBattleChronicle: () -> Unit = {},
    activeAiSummary: String = "未配置",
    onOpenAiSettings: () -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenEnka: () -> Unit = {},
) {
    val viewModel: ProfileViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ProfileScreen(
        state = state.copy(themeConfig = themeConfig),
        onAction = { action ->
            when (action) {
                is ProfileAction.SetThemeMode ->
                    onThemeConfigChange(themeConfig.copy(mode = action.mode))
                is ProfileAction.SetReduceEffects ->
                    onThemeConfigChange(themeConfig.copy(reduceEffects = action.on))
                ProfileAction.OpenCatalog -> onOpenCatalog()
                ProfileAction.Account -> {
                    if (activeAccount == null) onOpenLogin() else onOpenAccountManage()
                }
                else -> viewModel.onAction(action)
            }
        },
        contentPadding = contentPadding,
        activePlanCount = activePlanCount,
        lastWikiSyncMillis = lastWikiSyncMillis,
        isWikiSyncing = isWikiSyncing,
        onOpenBuildPlans = onOpenBuildPlans,
        onSyncWiki = onSyncWiki,
        activeAccount = activeAccount,
        onOpenAccountManage = onOpenAccountManage,
        onOpenLogin = onOpenLogin,
        onOpenBattleChronicle = onOpenBattleChronicle,
        activeAiSummary = activeAiSummary,
        onOpenAiSettings = onOpenAiSettings,
        onOpenGacha = onOpenGacha,
        onOpenEnka = onOpenEnka,
    )
}

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    onAction: (ProfileAction) -> Unit,
    contentPadding: PaddingValues,
    activePlanCount: Int = 0,
    lastWikiSyncMillis: Long = 0L,
    isWikiSyncing: Boolean = false,
    onOpenBuildPlans: () -> Unit = {},
    onSyncWiki: () -> Unit = {},
    activeAccount: MiyousheAccount? = null,
    onOpenAccountManage: () -> Unit = {},
    onOpenLogin: () -> Unit = {},
    onOpenBattleChronicle: () -> Unit = {},
    activeAiSummary: String = "未配置",
    onOpenAiSettings: () -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenEnka: () -> Unit = {},
) {
    GsPage(
        title = "我的",
        actions = {
            GsActionIcon(
                symbol = GsIcons.Settings,
                contentDescription = "设置",
                onClick = { onAction(ProfileAction.Settings) },
            )
        },
        contentPadding = contentPadding,
    ) {
        item(key = "account_header") {
            GsSectionHeader(title = "账号")
        }
        item(key = "account_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                if (activeAccount == null) {
                    ArrowPreference(
                        title = "米游社账号",
                        summary = "点击登录国服米游社",
                        onClick = onOpenLogin,
                    )
                } else {
                    ArrowPreference(
                        title = "${activeAccount.activeRoleNickname} · Lv.${activeAccount.activeRoleLevel}",
                        summary = "UID ${activeAccount.activeGameUid} · ${activeAccount.activeServerName}",
                        onClick = onOpenAccountManage,
                    )
                    ArrowPreference(
                        title = "战绩中心",
                        summary = "深境螺旋 · 幻想真境剧诗 · 世界探索",
                        onClick = onOpenBattleChronicle,
                    )
                }
            }
        }
        item(key = "data_header") {
            GsSectionHeader(title = "养成与数据")
        }
        item(key = "data_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "养成计划",
                    summary = if (activePlanCount > 0) "进行中 $activePlanCount 项" else "暂无计划",
                    onClick = onOpenBuildPlans,
                )
                ArrowPreference(
                    title = "AI 服务商配置",
                    summary = activeAiSummary,
                    onClick = onOpenAiSettings,
                )
                ArrowPreference(
                    title = "离线图鉴数据",
                    summary = wikiSyncSummary(
                        lastWikiSyncMillis = lastWikiSyncMillis,
                        isSyncing = isWikiSyncing,
                    ),
                    onClick = onSyncWiki,
                )
                ArrowPreference(
                    title = "抽卡统计分析",
                    summary = "导入 / 导出 UIGF v4 记录",
                    onClick = onOpenGacha,
                )
                ArrowPreference(
                    title = "Enka UID 展柜查询",
                    summary = "免登录查公开角色面板与圣遗物双暴分",
                    onClick = onOpenEnka,
                )
            }
        }
        item(key = "appearance_header") {
            GsSectionHeader(title = "外观")
        }
        item(key = "appearance_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                OverlayDropdownPreference(
                    items = ThemeModeOptions,
                    selectedIndex = state.themeConfig.mode.ordinal,
                    title = "主题模式",
                    onSelectedIndexChange = { index ->
                        onAction(ProfileAction.SetThemeMode(GsThemeMode.entries[index]))
                    },
                )
                SwitchPreference(
                    checked = state.themeConfig.reduceEffects,
                    onCheckedChange = { onAction(ProfileAction.SetReduceEffects(it)) },
                    title = "降低视觉特效",
                    summary = "关闭实时模糊与动画",
                )
            }
        }
        item(key = "dev_header") {
            GsSectionHeader(title = "开发者")
        }
        item(key = "dev_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "设计系统预览",
                    summary = "Catalog",
                    onClick = { onAction(ProfileAction.OpenCatalog) },
                )
            }
        }
        item(key = "about_header") {
            GsSectionHeader(title = "关于")
        }
        item(key = "about_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "关于",
                    summary = "0.1.0-alpha01",
                    onClick = { onAction(ProfileAction.About) },
                )
            }
        }
    }
}

private val wikiSyncFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())

private fun wikiSyncSummary(lastWikiSyncMillis: Long, isSyncing: Boolean): String = when {
    isSyncing -> "正在同步…"
    lastWikiSyncMillis > 0L -> {
        val formatted = runCatching {
            Instant.ofEpochMilli(lastWikiSyncMillis)
                .atZone(ZoneId.systemDefault())
                .format(wikiSyncFormatter)
        }.getOrNull()
        if (formatted != null) "已同步 · $formatted" else "已同步"
    }
    else -> "点击同步中文图鉴"
}

@Preview(name = "Profile Light", showBackground = true)
@Composable
private fun ProfileLightPreview() {
    GsPreviewSurface(dark = false) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Profile Dark", showBackground = true)
@Composable
private fun ProfileDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Profile With Data Light", showBackground = true)
@Composable
private fun ProfileWithDataPreview() {
    GsPreviewSurface(dark = false) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
            activePlanCount = 2,
            lastWikiSyncMillis = 1_766_000_000_000L,
        )
    }
}

@Preview(name = "Profile Logged In Light", showBackground = true)
@Composable
private fun ProfileLoggedInPreview() {
    GsPreviewSurface(dark = false) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
            activeAccount = MiyousheAccount(
                id = "10001",
                nickname = "旅行者",
                activeGameUid = "100000001",
                activeServer = "cn_gf01",
                activeServerName = "天空岛",
                activeRoleNickname = "旅行者",
                activeRoleLevel = 60,
                isSelected = true,
            ),
        )
    }
}
