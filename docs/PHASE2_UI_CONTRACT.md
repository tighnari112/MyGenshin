# MyGenshin Phase 2 UI/UX 与功能实现契约（国服米游社接入）

> 严格延续 Phase 0 设计系统（`docs/PHASE0_DESIGN_CONTRACT.md`）与 Miuix `0.9.5-rc06` 白名单（`docs/MIUIX_API_CHEATSHEET.md`）。

---

## 0. 已就绪的数据层契约（禁止修改 `:core:model` / `:core:database` / `:core:network`）

- 核心模型（`com.mygenshin.core.model`）：
  - `AccountRepository`、`PlayerDataRepository`
  - `MiyousheAccount`、`GenshinGameRole`、`QrLoginSession`、`QrLoginPollResult`
  - `DailyNote`、`LiveDailyNoteEstimate`、`ExpeditionInfo`、`ResinEstimator`
  - `OwnedCharacter`、`OwnedWeapon`、`OwnedArtifact`、`OwnedArtifactSubStat`、`OwnedSkillLevel`
  - `BattleChronicle`、`WorldExplorationSummary`、`SpiralAbyssRecord`、`AbyssFloorSummary`
  - `MiyousheApiException`（含 `Kind.VERIFICATION_REQUIRED`、`Kind.COOKIE_EXPIRED`、`Kind.RATE_LIMITED` 等）
- 公共 UI 组件（`com.mygenshin.core.ui`）：
  - `GsQrCodeImage(content = ..., size = 200.dp)`（原生 ZXing 二维码渲染）
  - `GsResinRing`、`GsAvatar`、`GsNetworkImage`、`GsElementChip`、`GsCard`、`GsPage`、`GsEmptyState`、`GsSectionHeader`

---

## 1. `:feature:profile` 契约（登录 + 账号管理 + 战绩中心）

### 1.1 米游社登录页 `AccountLoginRoute` / `AccountLoginScreen` / `AccountLoginViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun AccountLoginRoute(
      accountRepository: AccountRepository,
      onBack: () -> Unit,
      onLoginSuccess: () -> Unit,
  )
  ```
- **三种登录模式（顶部 `TabRow` 切换：`扫码登录` / `网页登录` / `手动 Cookie`）**：
  1. **扫码登录**：
     - 进入自动调用 `accountRepository.startQrLogin()` 获取 `QrLoginSession`，用 `GsQrCodeImage(content = session.url)` 渲染二维码。
     - 每 2.5 秒轮询 `accountRepository.pollQrLogin(session)`，展示清晰状态：`请使用「米游社 App」扫码` / `已扫码，请在米游社确认登录` / `二维码已过期（点击刷新）`。
     - 收到 `Confirmed(accountId, gameToken)` 后自动调用 `accountRepository.completeQrLogin(accountId, gameToken)`，成功后回调 `onLoginSuccess()`。
  2. **网页登录（内置 Android `WebView`）**：
     - 使用 `AndroidView` 加载 `https://user.mihoyo.com/`（开启 JavaScript + DOM Storage + CookieManager，绝不做任何自动化绕过验证码行为！）。
     - 顶部提示条说明「请在下方登录米游社通行证，登录完成后点击「提取凭证并绑定」」。
     - 点击按钮读取 `CookieManager.getInstance().getCookie("https://user.mihoyo.com")` 与 `"https://m.miyoushe.com"` 合并后调用 `accountRepository.loginWithCookie(cookie)`。
  3. **手动 Cookie / SToken**：
     - 使用 Miuix `TextField`（或基础 `BasicTextField` 放进超椭圆输入容器；注意只用 `docs/MIUIX_API_CHEATSHEET.md` 验证过的组件！）输入完整 Cookie 字符串，附隐私说明「凭证仅通过 Android Keystore AES-256-GCM 加密保存在本机，直连米游社官方接口，不经过任何第三方服务器」，点击「验证并登录」调用 `accountRepository.loginWithCookie(raw)`。

### 1.2 多账号管理页 `AccountManageRoute` / `AccountManageScreen`
- **路由签名**：
  ```kotlin
  @Composable
  fun AccountManageRoute(
      accountRepository: AccountRepository,
      onBack: () -> Unit,
      onAddAccount: () -> Unit,
  )
  ```
- 展示所有已绑定 `MiyousheAccount`，支持一键切换当前激活账号、展开切换同账号下的多 UID（天空岛/世界树）、右上角 `+` 添加新账号、`OverlayDialog` 二次确认移除账号。

### 1.3 战绩中心页 `BattleChronicleRoute` / `BattleChronicleScreen` / `BattleChronicleViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun BattleChronicleRoute(
      accountRepository: AccountRepository,
      playerDataRepository: PlayerDataRepository,
      onBack: () -> Unit,
      onOpenLogin: () -> Unit,
  )
  ```
- 未登录时展示 `GsEmptyState` + 「去登录」。
- 已登录时：
  - 概览四宫格卡：活跃天数、成就数、拥有角色数、深境螺旋最高进度 + 幻想真境剧诗摘要（全部等宽数字 `GsTheme.typography.numberTitle`）。
  - **深境螺旋**：`TabRow` 切换「本期深渊」/「上期深渊」，显示最高层数、总星数、战斗场次与第 9–12 层星级条。
  - **大世界探索度**：各地区名称、探索百分比（`explorationPercentage / 10.0`% + `LinearProgressIndicator`）与声望/供奉等级。
  - 遇 `VERIFICATION_REQUIRED` 时展示清晰的「米游社安全验证」提示卡（引导去米游社 App 或网页完成验证，不绕过）。

### 1.4 `ProfileRoute` 升级
- 增加参数：`activeAccount: MiyousheAccount? = null`、`onOpenAccountManage: () -> Unit = {}`、`onOpenLogin: () -> Unit = {}`、`onOpenBattleChronicle: () -> Unit = {}`。
- 「账号」分组：
  - 未登录：`ArrowPreference("米游社账号", summary = "点击登录国服米游社", onClick = onOpenLogin)`
  - 已登录：`ArrowPreference(title = "${activeAccount.activeRoleNickname} · Lv.${activeAccount.activeRoleLevel}", summary = "UID ${activeAccount.activeGameUid} · ${activeAccount.activeServerName}", onClick = onOpenAccountManage)` + `ArrowPreference("战绩中心", summary = "深境螺旋 · 幻想真境剧诗 · 世界探索", onClick = onOpenBattleChronicle)`。

---

## 2. `:feature:today` 实时便笺升级契约

- **路由签名**：
  ```kotlin
  @Composable
  fun TodayRoute(
      wikiRepository: WikiRepository,
      buildPlanRepository: BuildPlanRepository,
      accountRepository: AccountRepository,
      playerDataRepository: PlayerDataRepository,
      contentPadding: PaddingValues,
      onOpenLogin: () -> Unit,
      onOpenAccountManage: () -> Unit,
      onOpenWiki: () -> Unit,
      onOpenBuildPlans: () -> Unit,
      onOpenCharacter: (String) -> Unit,
      onOpenWeapon: (Int) -> Unit,
  )
  ```
- **实时便笺区块升级**：
  - 未登录：保持「尚未绑定米游社账号」空态卡，点「去登录」触发 `onOpenLogin()`。
  - 已登录：
    - 顶栏 subtitle 显示 `${activeRoleNickname} · UID ${activeGameUid}`；提供刷新按钮（同时刷新便笺）。
    - **树脂主卡**：左侧 `GsResinRing(current = live.currentResin, max = live.maxResin)`，右侧实时每秒推算的倒计时（使用 `LaunchedEffect` 每秒 tick 更新 `nowMillis` 并调用 `ResinEstimator.estimate(note, nowMillis)`，绝不轮询服务器！）：显示 `live.resinRecoverySummary`、倒计时时钟 `ResinEstimator.formatDurationClock(...)` 与 `live.syncedAgoText`。
    - **便笺状态 2×2 小卡网格**：
      - 每日委托：`finishedTaskNum / totalTaskNum` + 是否已领额外奖励
      - 洞天宝钱：`live.currentHomeCoin / live.maxHomeCoin`
      - 值得铭记的强敌（周本减半）：`剩余 remainResinDiscountNum / resinDiscountNumLimit`
      - 参量质变仪：`已就绪` / `transformerRecoveryText` / `未获取`
    - **探索派遣条**：显示 `currentExpeditionNum / maxExpeditionNum` 与每个派遣角色的头像和剩余时间/已完成状态。
    - **风控提示卡**：当 `refreshDailyNote` 返回 `VERIFICATION_REQUIRED` 时，展示显眼但克制的「需要完成安全验证」卡片（附说明文字与重试按钮），**保留上次缓存的便笺数据不被清空**。
  - 保留 Phase 1 已完成的「今日可刷材料」与「活动日历」区块。

---

## 3. `:feature:box` 我的角色 Box 契约

- **路由签名**：
  ```kotlin
  @Composable
  fun BoxRoute(
      accountRepository: AccountRepository,
      playerDataRepository: PlayerDataRepository,
      contentPadding: PaddingValues,
      onOpenLogin: () -> Unit,
      onOpenCharacterDetail: (characterId: String) -> Unit,
  )
  ```
- 未登录：展示 `GsEmptyState("尚未登录米游社", "登录后同步你已拥有的全部角色与练度", GsIcons.TabBox, actionText = "去登录", onAction = onOpenLogin)`。
- 已登录：
  - 进入若本地角色为空自动拉取一次 `refreshOwnedCharacters(force = false)`；顶栏提供 `GsIcons.Refresh` 强制同步与 `GsIcons.Filter` 打开筛选/排序抽屉。
  - 顶部汇总卡：已拥有角色总数、5★ 数量、满级（Lv.90）数量、满好感（Lv.10）数量（等宽数字）。
  - 横滑 7 元素快捷筛选行 + 排序（等级优先 / 稀有度优先 / 命座优先 / 好感优先）。
  - 3 列自适应网格：每张卡展示 `GsAvatar(Medium, image = { GsNetworkImage(...) }, badgeText = "C${activedConstellationNum}")` + 角色名 + `Lv.${level}` + 武器名（如有）。
  - 点击任意角色 -> 调用 `onOpenCharacterDetail(character.id.toString())` 进入统一角色详情页并默认定位到「我的练度」分段！

---

## 4. `:feature:wiki` 统一角色详情页扩展（「我的练度」分段）

- 在 `CharacterDetailRoute` 中增加可选参数（默认 `null` 保持向后兼容）：
  - `accountRepository: AccountRepository? = null`
  - `playerDataRepository: PlayerDataRepository? = null`
- 当已登录且玩家拥有该角色（`characterId.toIntOrNull()` 在 `playerDataRepository.observeOwnedCharacter(uid, id)` 中存在）：
  - 分段 `TabRow` 自动扩展第 5 项：`概览 / 天赋 / 命座 / 材料 / 我的练度`（index = 4）。
  - 切到「我的练度」分段且 `!owned.hasFullDetail` 时，自动调用 `playerDataRepository.refreshOwnedCharacterDetail(id)` 拉取完整装备、圣遗物与技能等级（附手动刷新按钮）。
  - **「我的练度」分段内容**：
    1. 角色实装卡片：等级 `Lv.${owned.level}`、命座 `C${owned.activedConstellationNum}`、好感度 `Lv.${owned.fetter}`、技能等级行（如有）。
    2. 当前武器卡片：图标、武器名、等级 `Lv.${weapon.level}`、精炼 `R${weapon.affixLevel}`、主/副属性。
    3. 圣遗物 5 部位列表：每件显示部位、套装名、强化 `+${level}`、主词条、以及所有副词条（等宽数字）。
    4. 快捷操作按钮「按当前等级加入养成计划」：自动将 `fromLevel = owned.level` 预填入养成计划抽屉！

---

## 5. 严格红线
- 严禁 `androidx.compose.material*`、`feature/` 或 `core/ui/` 中硬编码 `Color(0x...)`、`GsBlur.kt` 外的 blur 调用。
- 严禁任何自动绕过米游社验证码/极验/人机校验的代码。
- 仅使用 `docs/MIUIX_API_CHEATSHEET.md` 中验证过的 Miuix `0.9.5-rc06` API。
