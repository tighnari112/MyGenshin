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
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = "账号管理",
            navigationIcon = {
                GsActionIcon(
                    symbol = GsIcons.Back,
                    contentDescription = "返回",
                    onClick = { onAction(AccountManageAction.Back) },
                )
            },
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

        OverlayDialog(
            show = state.pendingRemove != null,
            title = "移除账号",
            summary = state.pendingRemove?.let { account ->
                "确认移除「${account.activeRoleNickname.ifBlank { account.nickname }}」（UID ${account.activeGameUid}）？本地保存的加密凭证与缓存也将一并清理。"
            }.orEmpty(),
            onDismissRequest = { onAction(AccountManageAction.DismissRemove) },
        ) {
            val pending = state.pendingRemove
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TextButton(
                        text = "取消",
                        onClick = { onAction(AccountManageAction.DismissRemove) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    TextButton(
                        text = "移除",
                        onClick = {
                            if (pending != null) {
                                onAction(AccountManageAction.ConfirmRemove(pending.id))
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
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
    val colorScheme = MiuixTheme.colorScheme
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
                    Text(
                        text = displayName,
                        style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isActive) {
                        Spacer(Modifier.width(spacing.xs))
                        Box(
                            modifier = Modifier
                                .squircleBackground(colorScheme.primaryContainer, GsTheme.shapes.chip)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "当前",
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(spacing.xxs))
                Text(
                    text = "Lv.${account.activeRoleLevel} · ${account.activeServerName}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Text(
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
                TextButton(
                    text = "设为当前账号",
                    onClick = { onAction(AccountManageAction.SelectAccount(account.id)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            } else {
                TextButton(
                    text = if (isExpanded) "收起游戏角色" else "切换游戏角色 (${account.roles.size})",
                    onClick = { onAction(AccountManageAction.ToggleExpand(account.id)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                text = "移除",
                onClick = { onAction(AccountManageAction.RequestRemove(account)) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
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
            Text(
                text = "选择该账号下的游戏角色（天空岛 / 世界树）",
                style = MiuixTheme.textStyles.footnote2,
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
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = role.nickname,
                style = MiuixTheme.textStyles.body1,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "UID ${role.gameUid} · ${role.serverName}",
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(spacing.sm))
        if (isActiveRole) {
            Text(
                text = "当前角色",
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
                maxLines = 1,
            )
        } else {
            Text(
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
