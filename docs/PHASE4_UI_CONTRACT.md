# MyGenshin Phase 4 UI/UX 与功能实现契约（不含桌面小组件）

> 严格延续 Phase 0 设计系统（`docs/PHASE0_DESIGN_CONTRACT.md`）与 Miuix `0.9.5-rc06` 白名单（`docs/MIUIX_API_CHEATSHEET.md`）。

---

## 0. 已就绪的数据层与导出工具（禁止修改 `:core:model` / `:core:database` / `:core:network` / `:core:ui`）

- 模型与工具（`com.mygenshin.core.model`）：
  - `GachaRepository`、`EnkaRepository`
  - `GachaPoolType`、`GachaRecord`、`GachaPoolStats`、`GachaAccountSummary`、`UigfGachaParser`
  - `EnkaProfile`、`EnkaCharacter`、`EnkaWeapon`、`EnkaArtifact`、`EnkaArtifactStat`
  - `ShareCardTemplate`（`COMPACT` / `DETAILED`）、`CharacterShareCardData`
- 卡片离屏导出工具（`com.mygenshin.core.ui.CharacterCardExporter`）：
  - `CharacterCardExporter.renderCardBitmap(data, template, hideUid, darkTheme): Bitmap`
  - `CharacterCardExporter.saveToGallery(context, bitmap, fileNamePrefix): Result<String>`（API 31+ 无需存储权限）
  - `CharacterCardExporter.createShareIntent(context, bitmap, fileNamePrefix): Result<Intent>`（配合 FileProvider 调起系统分享）

---

## 1. `:feature:profile` — UIGF v4 抽卡记录导入与统计分析（`GachaScreen`）+ Profile 入口

### `GachaRoute` / `GachaScreen` / `GachaViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun GachaRoute(
      gachaRepository: GachaRepository,
      onBack: () -> Unit,
  )
  ```
- **功能与交互**：
  - 独立 `Scaffold` + `GsPage(title = "抽卡分析", navigationIcon = Back, actions = { 导入图标 + 导出/清空图标 })`。
  - **导入方式（两种，放入「导入 UIGF JSON」`OverlayBottomSheet`）**：
    1. **选择本地 JSON 文件**：使用 `rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument())` 打开 `arrayOf("application/json", "text/plain", "*/*")`，通过 `context.contentResolver.openInputStream(uri)` 读取文本并调用 `gachaRepository.importUigfJson(raw)`。
    2. **粘贴 JSON 文本**：Miuix `TextField`（多行）粘贴 UIGF v4 / v3 / v2 JSON 字符串，点「导入记录」解析入库。
  - **空态**：展示 `GsEmptyState("暂无抽卡记录", "支持导入 UIGF v4 / v3 / v2 标准 JSON 文件（兼容胡桃工具箱、Starward 等）", GsIcons.Bookmark, actionText = "导入抽卡记录")`。
  - **非空统计视图**：
    - 若有多个 UID，顶部横滑 UID 切换芯片行。
    - **总览卡片**：总抽数、5★ 总数、消耗原石折算（`totalPulls * 160`，全部等宽数字 `GsTheme.typography.numberTitle`）。
    - **分池统计卡片**（角色活动祈愿 / 武器活动祈愿 / 常驻祈愿 / 集录祈愿）：
      - 展示卡池名、总抽数、**当前已垫抽数**（如 `已垫 42 / 90` + `LinearProgressIndicator`）、平均出金抽数、角色池额外显示**小保底不歪率**（如 `66.7%`）。
      - **5★ 出货历史列表**：横滑或换行芯片展示每个 5★ 名称与抽数（如 `芙宁娜 · 74`，若 `isStandardLoss` 标出「歪」小标签）。
    - **导出与清理**：支持调用 `gachaRepository.exportUigfV4Json(uid)` 配合 `ActivityResultContracts.CreateDocument("application/json")` 导出标准 UIGF v4 文件，或 `OverlayDialog` 确认清空当前 UID 记录。

### `ProfileRoute` / `ProfileScreen` 扩展
- 增加可选参数（带默认值）：
  - `onOpenGacha: () -> Unit = {}`
  - `onOpenEnka: () -> Unit = {}`
- 在「养成与数据」分组 `GsCard` 中新增：
  - `ArrowPreference(title = "抽卡统计分析", summary = "导入 / 导出 UIGF v4 记录", onClick = onOpenGacha)`
  - `ArrowPreference(title = "Enka UID 展柜查询", summary = "免登录查公开角色面板与圣遗物双暴分", onClick = onOpenEnka)`

---

## 2. `:feature:box` — Enka UID 免登录展柜查询（`EnkaShowcaseScreen`）+ Box 入口

### `EnkaShowcaseRoute` / `EnkaShowcaseScreen` / `EnkaShowcaseViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun EnkaShowcaseRoute(
      enkaRepository: EnkaRepository,
      onBack: () -> Unit,
      onOpenCharacterDetail: (characterId: String) -> Unit,
  )
  ```
- **功能与交互**：
  - 独立 `Scaffold` + `GsPage(title = "Enka 展柜查询", navigationIcon = Back)`。
  - **UID 查询卡**：Miuix `TextField`（单行数字，label = "输入 9–10 位原神 UID"）+ `TextButton("查询")`；下方横滑已保存的历史查询 UID 芯片（点击直接加载缓存并可刷新，长按或点删除可移除）。
  - **玩家档案卡**：显示昵称、UID、冒险等阶 `AR ${level}`、世界等级 `WL ${worldLevel}`、签名、成就数、深渊层数，以及刷新按钮。
  - **公开角色展柜列表**：
    - 若 `characters.isEmpty()`：提示「该玩家暂未公开角色展柜，请在游戏内个人资料中开启展示详情」。
    - 顶部横滑展柜角色头像行（`GsAvatar(Medium, image = { GsNetworkImage(...) }, badgeText = "C${constellation}")`），点击切换当前查看的角色详情卡：
      - **核心面板卡**：生命值、攻击力、防御力、暴击率、暴击伤害、元素充能、元素精通、最高元素/物伤加成（等宽数字）+ **圣遗物总双暴分（CV）**；
      - **武器与天赋卡**：武器图标、名、Lv、精炼、基础攻击与副属性 + 天赋等级 `A / E / Q`；
      - **5 件圣遗物卡**：部位、强化等级 `+20`、单件双暴分、主词条、副词条列表；
      - **底部操作按钮**：`TextButton("导出练度卡")`（弹分享预览 `OverlayBottomSheet`，见 §3）与 `TextButton("查看图鉴")`（跳 `onOpenCharacterDetail(avatarId.toString())`）。

### `BoxRoute` / `BoxScreen` 扩展
- 增加可选参数 `onOpenEnka: () -> Unit = {}`：
  - 未登录态在「去登录」下方增加次要入口按钮「免登录 Enka UID 展柜查询」；
  - 已登录态在顶栏 `actions` 增加 `GsIcons.Search` 按钮进入 Enka UID 展柜查询。

---

## 3. `:feature:wiki` — 统一角色详情页「导出练度分享卡」
- 在 `CharacterDetailScreen` 的「我的练度」分段（已拥有角色时）增加「导出练度卡」按钮，点击弹出 `OverlayBottomSheet`：
  - 模板切换：`TabRow` 切换「简洁卡片」/「详表卡片」（`ShareCardTemplate`）
  - 开关：`SwitchPreference(checked = hideUid, onCheckedChange = ..., title = "隐藏 UID")`
  - 实时渲染预览图（`remember(data, template, hideUid, isDark) { CharacterCardExporter.renderCardBitmap(...) }` 用 `Image(bitmap = bmp.asImageBitmap(), ...)` 展示缩略预览）
  - 底部双按钮：「保存到相册」（`CharacterCardExporter.saveToGallery` + 提示结果）与「系统分享」（`CharacterCardExporter.createShareIntent` + `context.startActivity(Intent.createChooser(...))`）。
- Enka 展柜页（`:feature:box`）的「导出练度卡」抽屉遵循完全相同的交互与 `CharacterCardExporter` 调用！

---

## 4. 严格红线
- 仅使用 `docs/MIUIX_API_CHEATSHEET.md` 中验证过的 Miuix `0.9.5-rc06` API。
- 严禁 `androidx.compose.material*`、`feature/` 或 `core/ui/` 中硬编码 `Color(0x...)`、`GsBlur.kt` 外的 blur 引用。
