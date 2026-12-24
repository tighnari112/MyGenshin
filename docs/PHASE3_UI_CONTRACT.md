# MyGenshin Phase 3 UI/UX 与功能实现契约（AI 助手与 BYOK 配置）

> 严格延续 Phase 0 设计系统（`docs/PHASE0_DESIGN_CONTRACT.md`）与 Miuix `0.9.5-rc06` 白名单（`docs/MIUIX_API_CHEATSHEET.md`）。

---

## 0. 已就绪的领域模型与引擎（禁止修改 `:core:model` / `:core:database` / `:core:network`）

- 模型与解析器（`com.mygenshin.core.model`）：
  - `AiProviderPreset`、`AiProviderConfig`、`AiContextChip`、`AiMessageRole`、`AiToolCallTrace`
  - `AiChatSession`、`AiChatMessage`、`AiTeamSuggestion`、`AiTeamMemberSuggestion`、`AiMessageSegment`、`SavedTeamPlan`、`AiStreamEvent`
  - `AiTeamCardParser.parseSegments(content, wikiCharacters, isStreaming)`（支持实时解析 ```` ```gs-team ````、流式骨架屏 `TeamCardLoading`、本地图鉴防幻觉校验 `isVerified`）
  - `AiConfigRepository`、`AiChatRepository`

---

## 1. `:feature:assistant` 契约（AI 对话 + 工具步骤折叠 + 配队卡片 + 配队收藏）

### `AssistantRoute` / `AssistantScreen` / `AssistantViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun AssistantRoute(
      aiConfigRepository: AiConfigRepository,
      aiChatRepository: AiChatRepository,
      wikiRepository: WikiRepository,
      contentPadding: PaddingValues,
      pendingCharacterContext: Pair<String, String>? = null, // (characterId, characterName) 来自详情页「问问助手」
      onConsumeCharacterContext: () -> Unit = {},
      onOpenAiSettings: () -> Unit,
      onOpenCharacterDetail: (characterId: String) -> Unit,
  )
  ```
- **布局与交互（克制的 HyperOS 风）**：
  - 顶栏 `TopAppBar(title = "助手", subtitle = activeConfig?.let { "${it.name} · ${it.model}" } ?: "未配置模型", actions = { 会话列表/新建对话 + 配队收藏 + 设置 })`（使用 `GsIcons.Add` / `GsIcons.Bookmark` / `GsIcons.Settings`）。
  - **未配置服务商引导条**：若 `activeConfig == null`，在顶部展示一张简洁提示卡 + `TextButton("去配置 AI 服务商", onClick = onOpenAiSettings)`。
  - **空对话快捷场景卡**（消息列表为空时）：
    - 展示 4–5 张快捷场景卡（点一下直接填充并发送，或一键填入输入框）：
      1. 「本期深渊配队」——自动勾选 `@我的Box` + `@本期深渊`，提问「结合我的角色 Box 和本期深渊记录，推荐两队适合通关 12 层的配队方案」
      2. 「下一个养谁」——自动勾选 `@我的Box` + `@养成计划`，提问「结合我的 Box 练度和现有养成计划，建议我接下来优先培养哪位角色？」
      3. 「泛用配队推荐」——提问「给我推荐一套低金高上限的深渊通用配队，附输出手法和替代方案」
      4. 「原石与抽卡规划」——自动勾选 `@我的Box`，提问「结合我当前 Box 短板，给出后续抽卡优先级建议」
  - **对话消息流**：
    - 用户消息：右对齐柔和强调色圆角气泡，上方若有 `contextLabels` 则显示小胶囊标签（如 `@我的Box`）。
    - 助手消息：左对齐 `GsCard`：
      - **工具调用步骤条（可折叠）**：若 `toolTraces.isNotEmpty()`，顶部渲染一行可点击展开的摘要（如「已调用 2 项本地工具 · 点击查看」或运行中显示「正在查询我的角色 Box…」），展开后逐条列出 `displayTitle` 与 `resultSummary`。
      - **富内容分段渲染**：调用 `AiTeamCardParser.parseSegments(msg.content, wikiCharacters, isStreaming)`：
        - `AiMessageSegment.Text`：清晰分段排版显示 Markdown 文本（清理常见 `**加粗**` / 标题符号以保持清爽阅读）。
        - `AiMessageSegment.TeamCardLoading`：展示「正在生成配队方案卡片…」占位骨架卡。
        - `AiMessageSegment.TeamCard`：渲染增强型配队卡片：
          - 标题、副标题、标签胶囊；
          - 若 `suggestion.hasUnverifiedMembers`，显示温和提示「含图鉴未识别角色，请以游戏实际为准」；
          - 4 槽位成员行：已校验成员显示 `GsAvatar(Medium, image = { GsNetworkImage(icon = m.icon, ...) })` 并支持点击跳转 `onOpenCharacterDetail(verifiedCharacterId)`；未识别成员显示「未识别」标记；下方列出角色定位、推荐武器/圣遗物摘要；
          - 输出手法 `rotation` 与替代方案 `substitutes` 文本块；
          - 底部操作行：`TextButton("收藏配队")` 调用 `saveTeamPlan(suggestion)`（已收藏后切换文案「已收藏」）。
      - **消息底部操作**：生成完成后提供「复制」「重新生成」小按钮。
  - **底部固定输入区**（注意避让底栏 `contentPadding.calculateBottomPadding()` 与软键盘 `imePadding()`）：
    - 上方横滑 **透明上下文芯片行**：`@我的Box`、`@本期深渊`、`@养成计划`（点击切换选中/取消），以及从角色详情页带入的 `@角色名`（点可移除）。
    - 下方输入行：Miuix `TextField(value = input, onValueChange = ..., label = "问问配队、养成或机制…", useLabelAsPlaceholder = true, maxLines = 4)` + 发送按钮（流式生成中切换为「停止」按钮，立刻取消协程停止流式输出）。
  - **两个 `OverlayBottomSheet`**：
    1. **历史会话抽屉**：新建对话按钮 + 所有会话列表（显示标题与最后消息摘要，支持切换与删除）。
    2. **配队收藏抽屉**：列出所有 `SavedTeamPlan`，展示成员头像、手法与标签，支持点击成员跳转角色详情页与删除收藏。

---

## 2. `:feature:profile` AI 服务商配置页 + Profile 入口

### `AiSettingsRoute` / `AiSettingsScreen` / `AiSettingsViewModel`
- **路由签名**：
  ```kotlin
  @Composable
  fun AiSettingsRoute(
      aiConfigRepository: AiConfigRepository,
      onBack: () -> Unit,
  )
  ```
- **功能要求**：
  - 独立 `Scaffold` + `GsPage(title = "AI 服务商配置", navigationIcon = Back, actions = { GsIcons.Add 新增配置 })`。
  - **隐私透明声明卡**（固定顶部）：明确说明「API Key 仅通过 Android Keystore AES-256-GCM 加密保存在本机，直连你配置的服务商接口；对话仅发送你输入的文本、主动勾选的上下文标签或工具查询结果摘要，绝不会发送你的米游社 Cookie 或 SToken」。
  - **已保存配置列表**：展示每个 `AiProviderConfig`（名称、预设类型、Model、Tool Calling 开关状态、是否已填 Key），点击选中为当前启用模型，提供「编辑」与「删除（`OverlayDialog` 确认）」按钮。
  - **新增 / 编辑配置 `OverlayBottomSheet`**：
    - 预设快捷芯片行（DeepSeek / OpenAI / Gemini 兼容 / 硅基流动 / 火山方舟 / Ollama / 自定义），点击一键填充 `baseUrl`、`model` 与推荐的 `enableToolCalling`。
    - 表单项（全部使用 Miuix `TextField` / `SwitchPreference`）：配置名称、Base URL、Model 名称、API Key（`PasswordVisualTransformation` + 显示/隐藏切换，编辑已有配置时留空表示保持原 Key 不变）、开启本地 Tool Calling 开关、可选自定义系统提示词。
    - 校验 Base URL 与 Model 非空后保存调用 `aiConfigRepository.saveConfig(config, apiKey)`。

### `ProfileRoute` / `ProfileScreen` 扩展
- 增加可选参数（带默认值）：
  - `activeAiSummary: String = "未配置"`
  - `onOpenAiSettings: () -> Unit = {}`
- 在「养成与数据」分组中新增：`ArrowPreference(title = "AI 服务商配置", summary = activeAiSummary, onClick = onOpenAiSettings)`。

---

## 3. `:feature:wiki` 角色详情页「问问助手」情境入口
- 在 `CharacterDetailRoute` 与 `CharacterDetailScreen` 增加可选参数（默认 `null`）：
  - `onAskAssistant: ((characterId: String, characterName: String) -> Unit)? = null`
- 当 `onAskAssistant != null` 且 `state.detail != null` 时，在 `CharacterDetailScreen` 顶栏 `actions` 增加 `GsActionIcon(GsIcons.TabAssistant, "问问助手")` 图标按钮，点击回调 `onAskAssistant(detail.summary.id, detail.summary.name)`！

---

## 4. 严格红线
- 仅使用 `docs/MIUIX_API_CHEATSHEET.md` 中验证过的 Miuix `0.9.5-rc06` API。
- 严禁 `androidx.compose.material*`、`feature/` 或 `core/ui/` 中硬编码 `Color(0x...)`、`GsBlur.kt` 外的 blur 引用。
