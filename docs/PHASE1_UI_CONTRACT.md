# MyGenshin Phase 1 UI/UX 与功能实现契约

> 延续 Phase 0 的「克制的 HyperOS 原生风」（`docs/PHASE0_DESIGN_CONTRACT.md`）与 Miuix `0.9.5-rc06` 严格 API 白名单（`docs/MIUIX_API_CHEATSHEET.md`）。

---

## 0. 已就绪的数据层契约（禁止修改 `:core:model` / `:core:database` / `:core:network`）

- 领域模型与计算器（包 `com.mygenshin.core.model`）：
  - `WikiRepository`、`BuildPlanRepository`
  - `WikiCharacter`、`WikiCharacterDetail`、`WikiWeapon`、`WikiWeaponDetail`、`WikiArtifact`、`WikiArtifactDetail`、`WikiMaterial`、`DailyDomain`、`DayOfWeekKey`、`BuildPlan`、`BuildPlanTargetType`、`MaterialRequirement`、`WikiSyncStatus`
  - `GenshinStatCalculator`（`calculateCharacterStats`、`calculateWeaponStats`、`formatPropValue`、`resolvePromoteLevel`）
  - `BuildPlanCalculator`（`calculateCharacterRequirements`、`calculateWeaponRequirements`、`aggregatePlans`）
  - `GenshinTextFormatter`（`matchesSearch`、`formatTalentRow`、`cleanDescription`）
- 图片组件（包 `com.mygenshin.core.ui`）：
  - `GsNetworkImage(icon = ..., contentDescription = ..., fallback = { ... })`
  - 与 `GsAvatar` 配合：`GsAvatar(name = ..., rarity = ..., element = ..., image = { GsNetworkImage(icon = item.icon, contentDescription = item.name) })`

---

## 1. `:feature:wiki` 契约

### 1.1 `WikiRoute` / `WikiScreen` / `WikiViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun WikiRoute(
      wikiRepository: WikiRepository,
      contentPadding: PaddingValues,
      onOpenCharacter: (characterId: String) -> Unit,
      onOpenWeapon: (weaponId: Int) -> Unit,
  )
  ```
- **核心能力**：
  - 首次进入若本地为空自动触发 `wikiRepository.syncMetadataIfEmpty()`；顶栏右侧提供 `GsIcons.Refresh` 手动强制刷新（`forceSyncMetadata()`）和 `GsIcons.Filter` 打开高级筛选抽屉。
  - 顶部内嵌 `SearchBar` + `InputField`（占位符「搜索名称、拼音、别名（如 雷神/草神）」），通过 `GenshinTextFormatter.matchesSearch(query, name, route)` 实时过滤。
  - 顶部 `TabRow` 切换 4 分类：`角色` / `武器` / `圣遗物` / `材料`。
  - **快捷筛选行**（`LazyRow` 横滑）：
    - 角色 Tab：7 元素 `GsElementChip` + 星级芯片（5★ / 4★）+「筛选」按钮；
    - 武器 Tab：5 武器类型芯片（单手剑/双手剑/长柄/弓/法器）+ 星级芯片（5★/4★/3★）；
    - 圣遗物 Tab：5★ / 4★ 筛选；
    - 材料 Tab：按主要分类（全部 / 天赋素材 / 武器突破 / 角色培养 / 区域特产）筛选。
  - **高级筛选与排序 `OverlayBottomSheet`**：支持元素、武器类型、星级、地区筛选，以及排序方式（星级优先 / 最新上线 / 名称）。
  - **列表展示**：
    - 角色 / 武器：使用 3 列自适应网格卡片（`GsAvatar(Medium)` + 名称 + 副信息如元素/武器或副属性）；支持长按进入多选对比模式（最多选 3 个同类别，底部出现「对比 (n/3)」条，点击弹 `OverlayBottomSheet` 横向对比详情基础信息与属性）。
    - 圣遗物：卡片列表（左侧 48dp `GsNetworkImage` 圣遗物图标，右侧名称 + 2 件套摘要），点击弹 `OverlayBottomSheet` 展示 2 件套 / 4 件套完整效果及加载 `getArtifactDetail(id)` 后的 5 个部位列表。
    - 材料：卡片列表（左侧 44dp 超椭圆稀有度底色 + `GsNetworkImage`，右侧名称 + 分类标签），点击弹 `OverlayBottomSheet` 展示材料图标、星级、分类，以及从 `observeAllDailyDomains()` 反查出的掉落秘境与开放星期！
  - **状态覆盖**：同步中展示 `InfiniteProgressIndicator` + 进度说明；同步失败且本地为空时展示 `GsEmptyState` + 「重试」按钮。

### 1.2 统一角色详情页 `CharacterDetailRoute` / `CharacterDetailScreen` / `CharacterDetailViewModel`
- **路由签名**（预留 `initialTab` 给 Phase 2 Box 入口）：
  ```kotlin
  @Composable
  fun CharacterDetailRoute(
      characterId: String,
      wikiRepository: WikiRepository,
      buildPlanRepository: BuildPlanRepository,
      onBack: () -> Unit,
      initialTab: Int = 0,
  )
  ```
- **视觉与交互**：
  - 使用独立 `Scaffold`（无底栏），通过外层局部 `GsTheme(config = baseConfig.copy(accentElement = detail.summary.element))` 仅在详情页赋予对应元素微弱强调色（外壳依然克制，不做整页大面积染色）。
  - 顶部 `GsPage(title = detail.summary.name, subtitle = detail.title, navigationIcon = Back, actions = { 加入养成计划图标 + 刷新 })`。
  - **头部名片卡**：`GsAvatar(Large)` + 名称/称号/星级标签 + `GsElementChip` + 武器类型/地区标签 + 简介与中/日 CV、命之座、生日。
  - **分段 `TabRow`**：`概览` / `天赋` / `命座` / `材料`（共 4 段）。
    - **概览**：等级选择芯片行（`1 / 20 / 40 / 50 / 60 / 70 / 80 / 90` + 在 20~80 节点显示「突破后」开关 `Switch`）+ 实时计算的 4 项数值卡（生命值 / 攻击力 / 防御力 / 突破属性，全部使用 `GsTheme.typography.numberTitle` 等宽数字）。
    - **天赋**：列出普攻 / 元素战技 / 元素爆发 / 固有天赋卡片。每个战斗天赋默认展示说明 + **默认折叠的倍率表**（可展开/收起，内含 `Lv.1 / 6 / 8 / 9 / 10` 快捷切换与 `− / +` 步进，调用 `GenshinTextFormatter.formatTalentRow` 渲染每一行倍率）。
    - **命座**：C1–C6 卡片列表（左侧 `C1`~`C6` 胶囊编号或技能图标，右侧名称与清理后的描述）。
    - **材料**：展示该角色突破与天赋相关材料列表 + 醒目 `TextButton("加入养成计划")` 按钮。
  - **「加入养成计划」`OverlayBottomSheet`**：
    - 可选当前等级 / 目标等级（常用节点 `1 / 20 / 40 / 50 / 60 / 70 / 80 / 90`），当前 / 目标 A/E/Q 天赋等级（`1..10` 步进按钮）。
    - 实时调用 `BuildPlanCalculator.calculateCharacterRequirements(...)` 预览所需摩拉、经验书及突破/天赋材料清单。
    - 点「保存到养成计划」调用 `buildPlanRepository.upsertPlan(...)` 并收起抽屉提示已保存。

### 1.3 武器详情页 `WeaponDetailRoute` / `WeaponDetailScreen` / `WeaponDetailViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun WeaponDetailRoute(
      weaponId: Int,
      wikiRepository: WikiRepository,
      buildPlanRepository: BuildPlanRepository,
      onBack: () -> Unit,
  )
  ```
- **视觉与交互**：
  - 独立 `Scaffold` + `GsPage(title = detail.summary.name, navigationIcon = Back)`。
  - 头部卡：大号武器超椭圆图标 + 名称 + 星级 + 武器类型 + 武器故事简介。
  - **面板计算卡**：等级节点（`1 / 20 / 40 / 50 / 60 / 70 / 80 / 90`，3★ 以下按上限裁剪）+ 突破开关，实时计算基础攻击力与副属性（等宽数字）。
  - **精炼特效卡**：`R1 / R2 / R3 / R4 / R5` 切换行（若有精炼效果），展示特效名称与对应精炼阶级的描述。
  - **突破材料卡** + 「加入养成计划」`OverlayBottomSheet`（选当前/目标等级 -> `BuildPlanCalculator.calculateWeaponRequirements(...)` 预览并保存）。

---

## 2. `:feature:profile` 养成计划页 & Profile 扩展契约

### 2.1 `BuildPlanRoute` / `BuildPlanScreen` / `BuildPlanViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun BuildPlanRoute(
      buildPlanRepository: BuildPlanRepository,
      onBack: () -> Unit,
      onOpenCharacter: (String) -> Unit,
      onOpenWeapon: (Int) -> Unit,
  )
  ```
- **内容**：
  - 独立 `Scaffold` + `GsPage(title = "养成计划", navigationIcon = Back)`。
  - 若暂无计划：展示 `GsEmptyState("暂无养成计划", "在图鉴角色或武器详情页点击「加入养成计划」即可自动汇总材料", GsIcons.Bookmark)`。
  - 有计划时：
    1. 分组「材料需求总计」：调用 `BuildPlanCalculator.aggregatePlans(plans)` 展示合并后的材料网格/列表（含超椭圆稀有度图标、材料名、等宽数字数量，摩拉与经验书置顶）。
    2. 分组「计划列表 (n)」：每个计划一张 `GsCard`，显示 `GsAvatar(Medium)`（带 `GsNetworkImage`）、名称、目标摘要（如 `Lv.1 → 90 · 天赋 1/1/1 → 9/9/9` 或 `Lv.1 → 90`）、点击跳转到对应角色/武器详情页、右侧删除按钮（确认后 `deletePlan(id)`）。

### 2.2 `ProfileRoute` 扩展
- 在现有 `ProfileRoute` 上增加参数（保持向后兼容或清晰传参）：
  - `activePlanCount: Int`
  - `lastWikiSyncMillis: Long`
  - `isWikiSyncing: Boolean`
  - `onOpenBuildPlans: () -> Unit`
  - `onSyncWiki: () -> Unit`
- 在「我的」页新增分组「养成与数据」：
  - `ArrowPreference(title = "养成计划", summary = if (activePlanCount > 0) "进行中 $activePlanCount 项" else "暂无计划", onClick = onOpenBuildPlans)`
  - `ArrowPreference(title = "离线图鉴数据", summary = ..., onClick = onSyncWiki)`（展示上次同步时间或同步中状态）

---

## 3. `:feature:today` 今日可刷材料联动契约

- **路由签名**：
  ```kotlin
  @Composable
  fun TodayRoute(
      wikiRepository: WikiRepository,
      buildPlanRepository: BuildPlanRepository,
      contentPadding: PaddingValues,
      onOpenWiki: () -> Unit,
      onOpenBuildPlans: () -> Unit,
      onOpenCharacter: (String) -> Unit,
      onOpenWeapon: (Int) -> Unit,
  )
  ```
- **「今日可刷材料」卡片升级**：
  - 根据系统当前星期（`java.time.LocalDate.now().dayOfWeek` 映射到 `DayOfWeekKey`），同时允许在卡片内切换查看 `今日 / 周一..周日`。
  - 优先匹配**当前养成计划中今日开放的秘境材料**：
    - 高亮展示每个待刷材料（图标 + 材料名 + 所需总数 + 关联角色/武器名 + 掉落秘境与地区），点击可进入养成计划或对应详情页。
  - 若尚无养成计划或今天无匹配计划材料：
    - 若图鉴已同步：展示今日开放的秘境精选列表（区分「精通秘境（天赋书）」与「炼武秘境（武器突破）」），顶部/底部附「去图鉴添加养成计划」入口。
    - 若图鉴尚未同步：展示一键「立即同步图鉴数据」引导。

---

## 4. 严格架构与验收红线
- 遵守 `AGENTS.md` 与 `docs/MIUIX_API_CHEATSHEET.md`：
  - 禁止 `androidx.compose.material*`
  - 禁止在 `feature/` 与 `core/ui/` 中硬编码 `Color(0x...)`
  - 禁止在 `GsBlur.kt` 之外引入 `top.yukonga.miuix.kmp.blur`
  - 禁止使用 `docs/PHASE0_DESIGN_CONTRACT.md` §0 明确禁止的未验证 Miuix 参数
- 所有 `Screen` 保持纯 UI + `@Preview` 可预览，不直接持有 `ViewModel` 或 `Repository`。
