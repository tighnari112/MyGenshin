package com.mygenshin.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsDialog
import com.itos.coui.layout.Scaffold
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface

@Composable
fun AccountManageRoute(
    accountRepository: AccountRepository,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
) {
    val viewModel: AccountManageViewModel = viewModel(
        factory = AccountManageViewModel.factory(accountRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AccountManageScreen(
        state = state,
        onAction = { action ->
            when (action) {
                AccountManageAction.Back -> onBack()
                AccountManageAction.AddAccount -> onAddAccount()
                else -> viewModel.onAction(action)
            }
        },
    )
}

@Composable
fun AccountManageScreen(
    state: AccountManageUiState,
    onAction: (AccountManageAction) -> Unit,
) {
    Scaffold(containerColor = GsTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = "账号管理",
            actions = {
                GsActionIcon(
                    symbol = GsIcons.Add,
                    contentDescription = "添加账号",
                    onClick = { onAction(AccountManageAction.AddAccount) },
                )
            },
            contentPadding = innerPadding,
        ) {
            if (state.accounts.isEmpty()) {
                item(key = "accounts_empty") {
                    GsCard {
                        GsEmptyState(
                            title = "尚未绑定米游社账号",
                            description = "登录国服米游社账号后，即可同步实时便笺、角色盒子与战绩数据",
                            icon = GsIcons.TabProfile,
                            actionText = "添加账号",
                            onAction = { onAction(AccountManageAction.AddAccount) },
                        )
                    }
                }
            } else {
                items(
                    items = state.accounts,
                    key = { "account_${it.id}" },
                ) { account ->
                    AccountCard(
                        account = account,
                        isActive = account.id == state.activeAccountId || account.isSelected,
                        isExpanded = state.expandedAccountId == account.id,
                        onAction = onAction,
                    )
                }
            }
        }

        val pendingRemove = state.pendingRemove
        GsDialog(
            show = pendingRemove != null,
            title = "移除账号",
            summary = pendingRemove?.let { account ->
                "确认移除「${account.activeRoleNickname.ifBlank { account.nickname }}」（UID ${account.activeGameUid}）？本地保存的加密凭证与缓存也将一并清理。"
            }.orEmpty(),
            onDismissRequest = { onAction(AccountManageAction.DismissRemove) },
            confirmText = "移除",
            confirmDanger = true,
            onConfirm = {
                if (pendingRemove != null) {
                    onAction(AccountManageAction.ConfirmRemove(pendingRemove.id))
                }
            },
            dismissText = "取消",
        )
    }
}

@Composable
private fun AccountCard(
    account: MiyousheAccount,
    isActive: Boolean,
    isExpanded: Boolean,
    onAction: (AccountManageAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val displayName = account.activeRoleNickname.ifBlank { account.nickname.ifBlank { "米游社账号" } }
    GsCard(
        onClick = {
            if (isActive) {
                onAction(AccountManageAction.ToggleExpand(account.id))
            } else {
                onAction(AccountManageAction.SelectAccount(account.id))
            }
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsAvatar(
                name = displayName,
                rarity = Rarity.FIVE,
                size = GsAvatarSize.Medium,
            )
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = displayName,
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isActive) {
                        Spacer(Modifier.width(spacing.xs))
                        Box(
                            modifier = Modifier
                                .gsBackground(colorScheme.primaryContainer, GsTheme.shapes.chip)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            GsText(
                                text = "当前",
                                style = GsTheme.textStyles.footnote2,
                                color = colorScheme.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(spacing.xxs))
                GsText(
                    text = "Lv.${account.activeRoleLevel} · ${account.activeServerName}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                GsText(
                    text = "UID ${account.activeGameUid}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isActive) {
                GsTextButton(
                    text = "设为当前账号",
                    onClick = { onAction(AccountManageAction.SelectAccount(account.id)) },
                    primary = true,
                )
            } else {
                GsTextButton(
                    text = if (isExpanded) "收起游戏角色" else "切换游戏角色 (${account.roles.size})",
                    onClick = { onAction(AccountManageAction.ToggleExpand(account.id)) },
                    primary = true,
                )
            }
            Spacer(Modifier.weight(1f))
            GsTextButton(
                text = "移除",
                onClick = { onAction(AccountManageAction.RequestRemove(account)) },
                primary = true,
            )
        }
        if (isExpanded && account.roles.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs)
                    .height(1.dp)
                    .background(colorScheme.dividerLine),
            )
            GsText(
                text = "选择该账号下的游戏角色（天空岛 / 世界树）",
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(spacing.xs))
            account.roles.forEach { role ->
                GameRoleRow(
                    role = role,
                    isActiveRole = isActive && role.gameUid == account.activeGameUid,
                    onClick = {
                        onAction(AccountManageAction.SelectGameRole(account.id, role.gameUid))
                    },
                )
            }
        }
    }
}

@Composable
private fun GameRoleRow(
    role: GenshinGameRole,
    isActiveRole: Boolean,
    onClick: () -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .clickable(onClick = onClick)
            .padding(vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            GsText(
                text = role.nickname,
                style = GsTheme.textStyles.body1,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            GsText(
                text = "UID ${role.gameUid} · ${role.serverName}",
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(spacing.sm))
        if (isActiveRole) {
            GsText(
                text = "当前角色",
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.primary,
                maxLines = 1,
            )
        } else {
            GsText(
                text = "Lv.${role.level}",
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
}

private val previewRoles = listOf(
    GenshinGameRole(
        gameUid = "100000001",
        server = "cn_gf01",
        serverName = "天空岛",
        nickname = "旅行者",
        level = 60,
        isChosen = true,
    ),
    GenshinGameRole(
        gameUid = "500000002",
        server = "cn_qd01",
        serverName = "世界树",
        nickname = "小号旅行者",
        level = 45,
    ),
)

private val previewAccounts = listOf(
    MiyousheAccount(
        id = "10001",
        nickname = "旅行者",
        activeGameUid = "100000001",
        activeServer = "cn_gf01",
        activeServerName = "天空岛",
        activeRoleNickname = "旅行者",
        activeRoleLevel = 60,
        roles = previewRoles,
        isSelected = true,
    ),
    MiyousheAccount(
        id = "10002",
        nickname = "备用账号",
        activeGameUid = "100000003",
        activeServer = "cn_qd01",
        activeServerName = "世界树",
        activeRoleNickname = "备用角色",
        activeRoleLevel = 55,
        roles = listOf(
            GenshinGameRole(
                gameUid = "100000003",
                server = "cn_qd01",
                serverName = "世界树",
                nickname = "备用角色",
                level = 55,
                isChosen = true,
            ),
        ),
    ),
)

@Preview(name = "Account Manage Light", showBackground = true)
@Composable
private fun AccountManageLightPreview() {
    GsPreviewSurface(dark = false) {
        AccountManageScreen(
            state = AccountManageUiState(
                accounts = previewAccounts,
                activeAccountId = "10001",
                expandedAccountId = "10001",
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Account Manage Dark", showBackground = true)
@Composable
private fun AccountManageDarkPreview() {
    GsPreviewSurface(dark = true) {
        AccountManageScreen(
            state = AccountManageUiState(
                accounts = previewAccounts,
                activeAccountId = "10001",
                pendingRemove = previewAccounts.last(),
            ),
            onAction = {},
        )
    }
}
