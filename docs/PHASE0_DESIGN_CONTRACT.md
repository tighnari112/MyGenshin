# MyGenshin Phase 0 设计系统契约 v1.0（交给 DeepSeek 实现）

我没有改仓库里的任何文件。为核对 API，我把 Gradle 缓存里的 `0.9.5-rc06` AAR 解压到对话的 scratch 目录，用 `javap` 查了签名。

**API 依据**：只用 `docs/MIUIX_API_CHEATSHEET.md` 里有的 API。有 5 处 cheatsheet 没写全，我在 AAR 里查到了，契约要用到它们，统一列在 §0。

---

## 0. 交付前请父 agent 先补进 cheatsheet

| 项 | AAR 核实结果 | 契约用途 |
|---|---|---|
| `PressFeedbackType` 包名 | `top.yukonga.miuix.kmp.utils.PressFeedbackType` | `GsCard` 可点击时用 |
| `VariableSymbol` 类型 | `top.yukonga.miuix.kmp.symbol.VariableSymbol` | `GsIcons` 的字段类型 |
| `rememberLayerBackdrop()` 返回类型 | `top.yukonga.miuix.kmp.blur.LayerBackdrop`（`textureBlur` 接收它的父类 `Backdrop`） | 模糊封装 |
| `BlurColors()` | 有无参构造 | 模糊封装 |
| `squircleClip/Background/Border` | 都是 `@Composable` 的 Modifier 扩展 | 只能在组合函数里调用 |

**明确禁止使用**（AAR 里有，但 cheatsheet 没写参数名）：
- `Icon` 的 tint 参数
- `Slider` / `SliderPreference` 的参数
- `CircularProgressIndicator` 的颜色参数
- `lightColorScheme(...)` 的参数
- `TextButton` / `SwitchPreference` 的 `modifier` 和 `enabled`

---

## 1. `:core:designsystem`

**文件布局**（`com.mygenshin.core.designsystem`）：
```
theme/GsTheme.kt      GsThemeMode, GsThemeConfig, GsTheme(), object GsTheme, Local*
theme/GsColors.kt     GsElementColors, GsGradient, GsResinState, gsResinStateOf(), GsColors, LightGsColors, DarkGsColors
theme/GsShapes.kt  theme/GsSpacing.kt  theme/GsTypography.kt
icon/GsIcons.kt
effect/GsEffects.kt  effect/GsBlur.kt   ← 全项目唯一允许 import top.yukonga.miuix.kmp.blur.* 的文件
```

### 1.1 GsColors

```kotlin
@Immutable data class GsElementColors(val primary: Color, val container: Color, val onContainer: Color)
@Immutable data class GsGradient(val start: Color, val end: Color) {
    fun brush(): Brush = Brush.linearGradient(listOf(start, end)) // 左上 → 右下
}
enum class GsResinState { Normal, NearFull, Full }
/** 纯函数，必须有单元测试：current >= max → Full；current >= ceil(max * 0.8) → NearFull；否则 Normal */
fun gsResinStateOf(current: Int, max: Int): GsResinState

@Immutable data class GsColors(
    val pyro: GsElementColors, val hydro: GsElementColors, val anemo: GsElementColors,
    val electro: GsElementColors, val dendro: GsElementColors, val cryo: GsElementColors, val geo: GsElementColors,
    val rarity5: GsGradient, val rarity4: GsGradient, val rarity3: GsGradient, val rarityLow: GsGradient,
    val resinNormal: Color, val resinNearFull: Color, val resinFull: Color, val resinTrack: Color,
    val onRarity: Color, val avatarScrim: Color,
) {
    fun element(type: ElementType): GsElementColors = when (type) { PYRO -> pyro; HYDRO -> hydro; ... }
    fun rarity(r: Rarity): GsGradient = when (r) { FIVE -> rarity5; FOUR -> rarity4; THREE -> rarity3; ONE, TWO -> rarityLow }
    fun resin(s: GsResinState): Color = when (s) { Normal -> resinNormal; NearFull -> resinNearFull; Full -> resinFull }
}
```

**元素色**（primary / container / onContainer）

| 元素 | 亮色 | 暗色 |
|---|---|---|
| PYRO | `0xFFE0592A` / `0xFFFDE9E1` / `0xFF8A2E0F` | `0xFFFF8A5C` / `0xFF4A2418` / `0xFFFFD2C0` |
| HYDRO | `0xFF1E88D9` / `0xFFE2F1FC` / `0xFF0B4F86` | `0xFF5CB8FF` / `0xFF15324A` / `0xFFCDE8FF` |
| ANEMO | `0xFF17977C` / `0xFFDFF5EF` / `0xFF0B5A49` | `0xFF5FD6B6` / `0xFF123E35` / `0xFFC6F2E6` |
| ELECTRO | `0xFF8E5CC7` / `0xFFF0E8FA` / `0xFF55307F` | `0xFFC39BF0` / `0xFF33244A` / `0xFFEADCFB` |
| DENDRO | `0xFF5F9A1A` / `0xFFEDF5DC` / `0xFF3D5E0E` | `0xFFA8D65A` / `0xFF2B3A14` / `0xFFE0F2C2` |
| CRYO | `0xFF2794B3` / `0xFFE0F4F8` / `0xFF0F5869` | `0xFF8FDCEB` / `0xFF173C45` / `0xFFD3F3F9` |
| GEO | `0xFFB87A0B` / `0xFFFBF0D9` / `0xFF6E4A05` | `0xFFF2C14E` / `0xFF42330F` / `0xFFFBE7B5` |

**对比度**：我用 WCAG 公式算过。
- 亮色 primary 对白底在 3.4–4.7:1 之间，满足非文本 ≥3:1。
- onContainer 对 container 在 6.6–8.3:1 之间，满足文本 ≥4.5:1。
- 暗色 primary 对 `#242424` 都 ≥6.6:1。
- **规则**：文字只能用 `onContainer`。primary 只用于圆点、描边、圆环、渐变。

**稀有度渐变**（start → end）

| | 亮色 | 暗色 |
|---|---|---|
| 5★ | `0xFFA8692E` → `0xFFC98F45` | `0xFF8E5A2B` → `0xFFB9864A` |
| 4★ | `0xFF5E4FA2` → `0xFF9576C7` | `0xFF4C3F86` → `0xFF7A60AA` |
| 3★ | `0xFF3A6FB0` → `0xFF6E95CC` | `0xFF2F5A8F` → `0xFF54779F` |
| 1–2★ | `0xFF6B7280` → `0xFF9CA3AF` | `0xFF4B5260` → `0xFF6F7684` |

**树脂与杂项**

| token | 亮色 | 暗色 |
|---|---|---|
| resinNormal | `0xFF2F7CF6` | `0xFF5A9BFF` |
| resinNearFull | `0xFFD66E00` | `0xFFFFA733` |
| resinFull | `0xFFE5484D` | `0xFFFF6B6B` |
| resinTrack | `0x14000000` | `0x1FFFFFFF` |
| onRarity | `0xFFFFFFFF` | `0xFFFFFFFF` |
| avatarScrim | `0x66000000` | `0x66000000` |

元素色和稀有度色**不跟随 Monet 变化**，它们代表游戏身份。外壳颜色一律用 `MiuixTheme.colorScheme`。

### 1.2 GsShapes / GsSpacing / GsTypography

```kotlin
@Immutable data class GsShapes(          // 全部是 Dp 圆角，直接传给 Card(cornerRadius=) / squircle*(cornerRadius=)
    val card: Dp = CardDefaults.CornerRadius,
    val cardInner: Dp = 12.dp,           // 卡片内的色块和空槽
    val avatarSmall: Dp = 10.dp, val avatarMedium: Dp = 14.dp, val avatarLarge: Dp = 18.dp,
    val chip: Dp = 14.dp,                // chip 高 28dp 的一半，做成胶囊
    val tag: Dp = 8.dp, val swatch: Dp = 8.dp,
)
@Immutable data class GsSpacing(
    val xxs: Dp = 2.dp, val xs: Dp = 4.dp, val sm: Dp = 8.dp, val md: Dp = 12.dp,
    val lg: Dp = 16.dp, val xl: Dp = 24.dp, val xxl: Dp = 32.dp,
    val pageHorizontal: Dp = 12.dp,      // 卡片左右外边距（Miuix 惯例）
    val cardGap: Dp = 12.dp,             // 卡片底部外边距
    val cardInner: Dp = 16.dp,
)
@Immutable data class GsTypography(      // 只放数字样式；其他文字直接用 MiuixTheme.textStyles.*
    val numberDisplay: TextStyle,  // = textStyles.title2.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)
    val numberTitle: TextStyle,    // = textStyles.title4.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)
    val numberBody: TextStyle,     // = textStyles.body1.copy(fontFeatureSettings = "tnum")
    val numberCaption: TextStyle,  // = textStyles.footnote1.copy(fontFeatureSettings = "tnum")
    val badge: TextStyle,          // = textStyles.footnote2.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)
)
```

**数字字体规则**：数值、倒计时、等级（Lv.90）、命座（C6）、Hex 文本必须用 `number*` 或 `badge`，这样变化时不跳宽。

**语义映射**（字号不写死）：

| 用途 | 样式 |
|---|---|
| 卡片标题 | `main` + `FontWeight.Medium` |
| 摘要 | `body2`，颜色 `onSurfaceVariantSummary` |
| 分组标题 | `SmallTitle` |
| chip 文字 | `footnote1` |
| 空态标题 | `title4` |
| 空态描述 | `body2` |

### 1.3 GsTheme / GsThemeConfig

```kotlin
enum class GsThemeMode { System, Light, Dark }
@Immutable data class GsThemeConfig(
    val mode: GsThemeMode = GsThemeMode.System,
    val monet: Boolean = false,
    val accentElement: ElementType? = null,
    val reduceEffects: Boolean = false,
)
@Immutable data class GsEffects(
    val blurEnabled: Boolean,      // SDK_INT >= TIRAMISU && !reduceEffects && !LocalInspectionMode.current
    val animationsEnabled: Boolean,// = !reduceEffects；为 false 时动画直接 snap
    val frostedTintAlpha: Float = 0.65f,
    val fallbackAlpha: Float = 0.95f,
)

@Composable fun GsThemeConfig.isDark(): Boolean // System → isSystemInDarkTheme()；Light → false；Dark → true

@Composable
fun GsTheme(config: GsThemeConfig = GsThemeConfig(), content: @Composable () -> Unit)

object GsTheme {
    val colors: GsColors @Composable @ReadOnlyComposable get() = LocalGsColors.current
    val shapes: GsShapes ...; val spacing: GsSpacing ...; val typography: GsTypography ...
    val effects: GsEffects ...; val isDark: Boolean ...
}
```

**`GsTheme` 内部实现（必须照此映射）**：

| 条件 | `ColorSchemeMode` | `keyColor` |
|---|---|---|
| `accentElement != null`（**不管 `monet` 开没开**） | Monet 对应档（mode 为 System/Light/Dark → `MonetSystem` / `MonetLight` / `MonetDark`） | `LightGsColors.element(accent).primary` |
| `monet == true` 且 accent 为空 | 同上 | `null`（用壁纸取色） |
| 其他 | `System` / `Light` / `Dark` | `null` |

实现步骤：
1. 用 `remember(mode, keyColor) { ThemeController(colorSchemeMode = mode, keyColor = keyColor) }` 创建 controller。
2. 调用 `MiuixTheme(controller = controller)`。
3. 在里面用 `CompositionLocalProvider` 注入 `LocalGsColors`（按 `isDark` 在 Light/Dark 两套里选）、Shapes、Spacing、Typography（`remember(MiuixTheme.textStyles)` 派生）、Effects、IsDark。

**系统栏**：`MainActivity` 里用 `LaunchedEffect(isDark)` 调用 `enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { isDark }, navigationBarStyle = 同样)`。这样 App 强制深色时，状态栏图标也能正确反色。

### 1.4 GsIcons（全部在 cheatsheet 已验证列表里，我也在 AAR 中逐个确认过）

```kotlin
object GsIcons {
    val TabToday: VariableSymbol = MiuixIcons.Symbol.DailySelection   // 今日
    val TabBox: VariableSymbol = MiuixIcons.Symbol.GridView            // 角色
    val TabWiki: VariableSymbol = MiuixIcons.Symbol.Book               // 图鉴
    val TabAssistant: VariableSymbol = MiuixIcons.Symbol.Ai            // 助手
    val TabProfile: VariableSymbol = MiuixIcons.Symbol.Profile         // 我的
    val Search = MiuixIcons.Symbol.Search;   val Filter = MiuixIcons.Symbol.Filter
    val Sort = MiuixIcons.Symbol.Sort1;      val Refresh = MiuixIcons.Symbol.Refresh
    val Back = MiuixIcons.Symbol.Back;       val Forward = MiuixIcons.Symbol.ChevronForward
    val Add = MiuixIcons.Symbol.Add;         val Close = MiuixIcons.Symbol.Close1
    val Favorite = MiuixIcons.Symbol.Starred; val Unfavorite = MiuixIcons.Symbol.Unstar
    val Info = MiuixIcons.Symbol.Info;       val ResinTimer = MiuixIcons.Symbol.Timer
    val Reminder = MiuixIcons.Symbol.Alarm;  val Bookmark = MiuixIcons.Symbol.Bookmark
    val Expedition = MiuixIcons.Symbol.Compass; val Settings = MiuixIcons.Symbol.Settings
    val Appearance = MiuixIcons.Symbol.SystemPersonalization          // 外观 / Catalog 入口
}
```

**渲染方式**：
- 普通图标：`Icon(painter = rememberSymbolPainter(symbol, weight = SymbolWeights.Regular), contentDescription = ..., modifier = ...)`。
- 导航栏图标：`remember(symbol) { symbol.toImageVector(weight = SymbolWeights.Medium) }`。

### 1.5 API 33+ 模糊封装（`effect/GsBlur.kt`）

```kotlin
@Stable class GsBackdrop internal constructor(internal val layer: Any?)

@Composable fun rememberGsBackdrop(): GsBackdrop
    // effects.blurEnabled 为 true → GsBackdrop(Api33Blur.rememberLayer())，否则 → remember { GsBackdrop(null) }
fun Modifier.gsBackdropSource(backdrop: GsBackdrop): Modifier
    // layer 不为空且 SDK_INT >= TIRAMISU → Api33Blur.source(this, layer)；为空 → 原样返回 this
@Composable fun Modifier.gsFrostedSurface(backdrop: GsBackdrop, shape: Shape): Modifier
    // 开启模糊（effects.blurEnabled && layer != null && SDK_INT >= TIRAMISU）：
    //           this.then(Api33Blur.frosted(Modifier, layer, shape))
    //           .background(MiuixTheme.colorScheme.surface.copy(alpha = effects.frostedTintAlpha), shape)
    // 降级：    this.background(MiuixTheme.colorScheme.surface.copy(alpha = effects.fallbackAlpha), shape)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object Api33Blur {            // 把 RuntimeShader / LayerBackdrop 相关的类加载完全隔离在这里
    @Composable fun rememberLayer(): Any = rememberLayerBackdrop()
    fun source(m: Modifier, l: Any): Modifier = m.layerBackdrop(l as LayerBackdrop)
    fun frosted(m: Modifier, l: Any, shape: Shape): Modifier =
        m.textureBlur(backdrop = l as LayerBackdrop, shape = shape, colors = BlurColors())
}
```

**规则**：
- `:feature:*` 和 `:core:ui` 只能调用这 3 个公开 API。
- 被模糊的源内容和带模糊效果的浮层必须是兄弟节点，浮层不能放在源内容里面。
- 在 `@Preview` 里一律走降级路径，用 `LocalInspectionMode` 判断。

---

## 2. `:core:ui` 组件契约（包 `com.mygenshin.core.ui`）

**每个组件都要有亮、暗两个 `@Preview`**，包在下面这个预览外壳里：
```kotlin
@Composable fun GsPreviewSurface(dark: Boolean = false, content: @Composable () -> Unit)
// = GsTheme(GsThemeConfig(mode = if (dark) Dark else Light)) {
//     Box(Modifier.background(MiuixTheme.colorScheme.surface).padding(12.dp)) { content() }
//   }
```

### `GsPage` 与 `GsActionIcon`

```kotlin
@Composable
fun GsPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp), // 来自外层 Scaffold 的 innerPadding
    content: LazyListScope.() -> Unit,
)
@Composable fun GsActionIcon(symbol: VariableSymbol, contentDescription: String, onClick: () -> Unit)
// = IconButton(onClick) { Icon(painter = rememberSymbolPainter(symbol, weight = SymbolWeights.Regular), contentDescription) }
```

**`GsPage` 内部**：
- **它不包含 Scaffold**，整个界面只有一个 Scaffold 承载 Overlay。
- `Column` 的结构：
  1. `TopAppBar(title = title, largeTitle = title, subtitle = subtitle, navigationIcon, actions, scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState()))`
  2. `LazyColumn(Modifier.fillMaxHeight().overScrollVertical().nestedScroll(scrollBehavior.nestedScrollConnection))`
- LazyColumn 的 `contentPadding`：top = `spacing.sm`，bottom = `contentPadding.calculateBottomPadding() + spacing.xl`，水平方向为 0。
- **验收**：大标题能折叠；最后一项能滚到导航栏上方；内容能从模糊导航栏下面透出来。

### `GsCard`

```kotlin
@Composable
fun GsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    insideMargin: PaddingValues = PaddingValues(GsTheme.spacing.cardInner),
    content: @Composable ColumnScope.() -> Unit,
)
```

- 外边距固定为 `padding(horizontal = pageHorizontal).padding(bottom = cardGap)`，先于调用方的 `modifier` 生效。
- `onClick == null` 时：`Card(modifier, cornerRadius = shapes.card, insideMargin, content)`。
- 否则：`Card(..., pressFeedbackType = PressFeedbackType.Sink, onClick = onClick)`。

### `GsSectionHeader`

```kotlin
@Composable fun GsSectionHeader(title: String, modifier: Modifier = Modifier, actionText: String? = null, onAction: (() -> Unit)? = null)
```

- 没有 action 时：直接用 `SmallTitle(text = title, modifier)`。
- 有 action 时：`Row(verticalAlignment = CenterVertically)`，左边 `SmallTitle(Modifier.weight(1f))`，右边是 `Text(actionText, style = footnote1, color = colorScheme.primary)`，加 `clickable`，`padding(end = 28.dp)`，和 SmallTitle 的起始缩进对称。

### `GsAvatar`

```kotlin
enum class GsAvatarSize(val size: Dp, val dot: Dp) { Small(40.dp, 12.dp), Medium(56.dp, 16.dp), Large(72.dp, 20.dp) }
@Composable
fun GsAvatar(
    name: String, rarity: Rarity,
    modifier: Modifier = Modifier,
    element: ElementType? = null,
    size: GsAvatarSize = GsAvatarSize.Medium,
    badgeText: String? = null,                        // "C6" / "Lv.90"；Small 尺寸不显示
    image: (@Composable BoxScope.() -> Unit)? = null, // Phase 0 传 null；Phase 1 接图片加载
    onClick: (() -> Unit)? = null,
)
```

结构是一个 `Box(size)`：
1. **内层**：`squircleClip(radius 按尺寸取 shapes.avatarSmall/Medium/Large)` + `background(colors.rarity(rarity).brush())`。
2. **占位文字**：没有 `image` 时，居中显示 `name.take(1)`，用 `onRarity` 色。Small 用 `body1`，其余用 `title3`，都加 SemiBold。
3. **角标**：底部铺满宽度，高 16dp，背景 `avatarScrim`，文字用 `typography.badge` + `onRarity`。
4. **元素点**：右上角向外偏移 `dot/4`，是一个 `CircleShape` 圆点，填充 `element.primary`，加 1.5dp `surfaceContainer` 描边，和卡片底色分隔开。

### `GsElementChip`

```kotlin
@Composable fun GsElementChip(element: ElementType, modifier: Modifier = Modifier, selected: Boolean = false, showLabel: Boolean = true, onClick: (() -> Unit)? = null)
```

- **`showLabel = true`**：
  - 高 28dp，左右内边距 10dp，背景 `squircleBackground(container, shapes.chip)`。
  - 内容是 8dp 的 primary 圆点、6dp 间距，再加 `element.displayName`（`footnote1`，`onContainer` 色）。
  - `selected` 时额外加 `squircleBorder(1.5.dp, primary, shapes.chip)`。
- **`showLabel = false`**：只显示一个 12dp 的 primary 圆点，用于紧凑场景。

### `GsResinRing`

```kotlin
@Composable fun GsResinRing(current: Int, modifier: Modifier = Modifier, max: Int = 200, size: Dp = 96.dp, strokeWidth: Dp = 8.dp, caption: String? = null)
```

- **用 foundation 的 `Canvas` 绘制**，不用 `CircularProgressIndicator`，原因是颜色参数未验证。
- 先画完整一圈 `resinTrack`，再画进度弧，颜色为 `colors.resin(gsResinStateOf(current, max))`。
  - 从 -90° 开始，扫过 `360 * (current / max).coerceIn(0f, 1f)`。
  - 线帽为 `StrokeCap.Round`。
- 进度用 `animateFloatAsState` 做动画；`animationsEnabled == false` 时直接 snap。
- 圆环中心：
  - 当前值：`size >= 88.dp` 时用 `numberDisplay`，否则用 `numberTitle`。
  - 下方显示 `"/$max"`，用 `numberCaption` + `onSurfaceVariantSummary`。
- `caption` 显示在圆环外部下方，用 `body2`。
- `max` 默认 200；Phase 1 改为取接口返回的 `max_resin`。

### `GsEmptyState`

```kotlin
@Composable fun GsEmptyState(title: String, modifier: Modifier = Modifier, description: String? = null, icon: VariableSymbol = GsIcons.Info, actionText: String? = null, onAction: (() -> Unit)? = null)
```

- 居中的 Column，上下内边距 `xl`，依次是：
  1. `Icon(rememberSymbolPainter(icon, weight = SymbolWeights.Light), modifier = size(48.dp))`
  2. 间距 `md`，`title4` 标题
  3. 间距 `xs`，`body2` 描述，颜色 `onSurfaceVariantSummary`，居中
  4. 间距 `lg`，`TextButton(text, onClick, colors = ButtonDefaults.textButtonColorsPrimary())`

### `GsTeamCard`（Phase 0 骨架）

```kotlin
@Immutable data class GsTeamMember(val name: String, val element: ElementType, val rarity: Rarity, val badgeText: String? = null)
@Composable fun GsTeamCard(title: String, members: List<GsTeamMember>, modifier: Modifier = Modifier, subtitle: String? = null, tags: List<String> = emptyList(), onClick: (() -> Unit)? = null)
```

- 先 `require(members.size <= 4)`，外层是 `GsCard(onClick)`。
- **头部 Row**：
  - 左边：标题（`main` + Medium），有副标题时下面加 `body2` 副标题。
  - 右边：按去重后的元素依次放 `GsElementChip(showLabel = false)`，间距 4dp。
- **成员行**：间距 `md`，`Row(Arrangement.SpaceBetween)`，固定 4 个槽位。
  - 有成员的槽位：`GsAvatar(Medium)`，下面是名字（`footnote1`，单行省略，宽 56dp，居中）。
  - 空槽位：56dp 的 `squircleBorder(1.dp, colorScheme.outline, shapes.avatarMedium)`，中间放 20dp 的 `GsIcons.Add`。
- **标签**：最多 3 个，间距 `sm`。每个都是 `squircleBackground(surfaceContainerHigh, shapes.tag)` + `padding(h = 8, v = 2)` + `footnote2`。

---

## 3. 5-Tab 外壳与 Catalog 页

### 3.1 导航栏结论：用 `NavigationBar`（贴底），不用 `FloatingNavigationBar`

1. **宽度**：5 个 Tab 在 360dp 屏上，贴底栏每项约 72dp。悬浮胶囊扣掉外边距和内边距后每项只有约 56–60dp，「图标 + 两个汉字」太挤，热区也会缩小。
2. **遮挡**：悬浮栏盖在内容上面，还带阴影，会和游戏素材卡片抢视觉，不符合「克制」的基调。
3. **材质**：贴底栏加 `textureBlur` 就是 HyperOS 风格的毛玻璃，降级时换成 95% 不透明的 surface 也很简单。
4. **其他**：不支持左右滑动切换 Tab，避免和图鉴 TabRow、横向列表的手势冲突。

```kotlin
// :app  MainShell
val backdrop = rememberGsBackdrop()
val vectors = remember { GsTab.entries.associateWith { it.symbol.toImageVector(weight = SymbolWeights.Medium) } }
Scaffold(
    bottomBar = {
        NavigationBar(
            modifier = Modifier.gsFrostedSurface(backdrop, RectangleShape),
            color = Color.Transparent,                  // 底色由 gsFrostedSurface 负责
            showDivider = true,
            mode = NavigationBarDisplayMode.IconAndText,
        ) {
            GsTab.entries.forEach { tab ->
                NavigationBarItem(selected = tab == current, onClick = { current = tab }, icon = vectors.getValue(tab), label = tab.label)
            }
        }
    },
) { inner ->
    Box(Modifier.fillMaxSize().gsBackdropSource(backdrop)) {   // 不加 padding，让内容透到栏下面
        stateHolder.SaveableStateProvider(current.name) { /* 按 current 显示对应的 XxxRoute(contentPadding = inner) */ }
    }
}
enum class GsTab(val label: String, val symbol: VariableSymbol) {
    Today("今日", GsIcons.TabToday), Box("角色", GsIcons.TabBox), Wiki("图鉴", GsIcons.TabWiki),
    Assistant("助手", GsIcons.TabAssistant), Profile("我的", GsIcons.TabProfile)
}
```

**整体结构**：
- **当前 Tab**：用 `rememberSaveable` 保存当前 Tab，再用 `rememberSaveableStateHolder()`，让每个 Tab 保留自己的滚动位置。
- **路由**：根节点是 `NavHost`，用类型安全路由（`@Serializable`）：
  - `MainDestination`（即 MainShell）
  - `CatalogDestination`：有自己的 `Scaffold`，没有底栏
- **主题状态**：`AppViewModel` 持有 `StateFlow<GsThemeConfig>`，Phase 0 只存在内存里，Phase 1 改用 DataStore。`MainActivity` 用 `GsTheme(config)` 包住 NavHost。
- **依赖**：`:app` 需要补 `implementation(libs.androidx.lifecycle.viewmodel.compose)`。

### 3.2 各 Tab 的占位内容

每个 Tab 都按 UDF 拆成三部分：
- `XxxRoute(contentPadding)`
- `XxxScreen(state, onAction, contentPadding)`
- `XxxViewModel`

| Tab | TopAppBar actions | 内容 |
|---|---|---|
| 今日 | Refresh | 分组「实时便笺」，下面一张 `GsCard`，内放 `GsEmptyState("尚未绑定米游社账号", "登录后查看树脂、委托与派遣", GsIcons.ResinTimer, "去登录")`。另有分组「今日可刷材料」「活动日历」，各配一张小卡片，写「Phase 1 接入」 |
| 角色 | Search、Filter | `GsEmptyState("角色盒子为空", "登录后自动同步你的角色", GsIcons.TabBox)` |
| 图鉴 | Search | `TabRow(tabs = listOf("角色","武器","圣遗物","材料"), ...)`，左右内边距 12dp；下面放 `GsEmptyState("图鉴数据准备中", icon = GsIcons.TabWiki)` |
| 助手 | 无 | `GsEmptyState("配队推荐与养成规划即将上线", icon = GsIcons.TabAssistant)` |
| 我的 | Settings | 见下方说明 |

**「我的」页的内容**（每组是一张 `GsCard`，`insideMargin = PaddingValues(0.dp)`，里面放 Preference）：
- **账号**：`ArrowPreference("账号管理", summary = "未登录")`
- **外观**：
  - `OverlayDropdownPreference(["跟随系统","浅色","深色"], title = "主题模式")`
  - `SwitchPreference("降低视觉特效", summary = "关闭实时模糊与动画")`
- **开发者**：`ArrowPreference("设计系统预览", summary = "Catalog")`，点击跳转 Catalog
- **关于**：`ArrowPreference("关于", summary = "0.1.0-alpha01")`

主题相关操作都通过 `onThemeConfigChange` 回传给 `AppViewModel`。

### 3.3 Catalog 页（`:feature:profile`）

```kotlin
data class CatalogUiState(val resinCurrent: Int = 148, val selectedElements: Set<ElementType> = setOf(ElementType.PYRO), val showSheet: Boolean = false, val showDialog: Boolean = false)
sealed interface CatalogAction {
    data class SetThemeMode(val mode: GsThemeMode) : CatalogAction; data class SetMonet(val on: Boolean) : CatalogAction
    data class SetAccent(val element: ElementType?) : CatalogAction; data class SetReduceEffects(val on: Boolean) : CatalogAction
    data class AdjustResin(val delta: Int) : CatalogAction; data class ToggleElement(val e: ElementType) : CatalogAction
    data object OpenSheet : CatalogAction; data object DismissSheet : CatalogAction
    data object OpenDialog : CatalogAction; data object DismissDialog : CatalogAction; data object Back : CatalogAction
}
@Composable fun CatalogScreen(themeConfig: GsThemeConfig, state: CatalogUiState, onAction: (CatalogAction) -> Unit)
@Composable fun CatalogRoute(themeConfig: GsThemeConfig, onThemeConfigChange: (GsThemeConfig) -> Unit, onBack: () -> Unit)
```

- **Route 分发 action**：主题类 action 转成 `onThemeConfigChange(config.copy(...))`，`Back` 调用 `onBack`，其余交给 `CatalogViewModel`。
- **页面结构**：`Scaffold { inner -> GsPage(title = "设计系统", navigationIcon = { GsActionIcon(GsIcons.Back, "返回") { onAction(Back) } }, contentPadding = inner) { ... } }`。

页面内各分组如下：
1. **主题**：
   - 下拉「主题模式」（3 项）。
   - 开关「Monet 动态取色」：选了元素强调色时，summary 显示「已被元素强调色覆盖」。
   - 下拉「元素强调色」，选项为 `["无","火","水","风","雷","草","冰","岩"]`。
   - 开关「降低视觉特效」：API < 33 时 summary 显示「当前设备不支持实时模糊（需 Android 13+）」。
2. **色板**：
   - 7 行元素色，每行放 primary、container 两个 24dp 色块（圆角 `shapes.swatch`），旁边显示 `"%08X".format(toArgb())`，用 `numberCaption`。
   - 4 条稀有度渐变色条。
   - 树脂的 3 个状态色块。
3. **元素徽章**：
   - 用 `FlowRow` 放 7 个 `GsElementChip`，点击切换 `selectedElements`。
   - 再放一行 `showLabel = false` 的紧凑圆点。
4. **头像**：
   - 一行 7 元素 5★（Medium，badge 为「C0」–「C6」）。
   - 一行 7 元素 4★（badge 为「Lv.90」）。
   - 一行 Small / Medium / Large 尺寸对比。
   - 一行 3★ / 1★ 稀有度兜底。
5. **树脂环**：
   - 静态的三个：60（正常）、172（即将回满）、200（已满）。
   - 下面一个可交互的 `GsResinRing(state.resinCurrent, caption = 状态文字)`，配 `Button` 的 「−20」「+20」，数值限制在 0..200。不要用 Slider，因为它的参数未验证。
6. **配队卡**：
   - 第一张 4 人满编：雷神、行秋、香菱、班尼特，标签「国家队」「雷九万班」。
   - 第二张 3 人 + 1 个空槽。
7. **空状态**：卡片里放一个 `GsEmptyState`，带 action。
8. **浮层**：
   - `Button`「打开 BottomSheet」：打开 `OverlayBottomSheet(show = state.showSheet, title = "筛选", onDismissRequest = { onAction(DismissSheet) })`，里面是元素 chip 多选，加一个 `TextButton("完成", ...)`。
   - `Button`「打开 Dialog」：打开 `OverlayDialog(show, title = "提示", summary = "确认执行此操作？", onDismissRequest)`，里面用 Row 放两个 `Box(Modifier.weight(1f)) { TextButton }`。
9. **模糊演示**：
   - 一个高 160dp 的 Box，用 `matchParentSize().gsBackdropSource(bd)` 加 7 个元素 primary 组成的 `Brush.linearGradient`。
   - 一个兄弟节点：220×72dp 的面板，`gsFrostedSurface(bd, RoundedCornerShape(shapes.card))`，文字显示「实时模糊」，或「半透明降级（API ${SDK_INT} / 已降低特效）」。
10. **排版**：
    - 逐行显示 `title1` … `footnote2` 的样例。
    - 对比 `"1111 / 8888"`：`numberBody` 一行，`body1` 一行，用来展示等宽数字的效果。

---

## 4. 验收清单

- `ANDROID_HOME=/home/tighnari/Android/Sdk ./gradlew :app:assembleDebug testDebugUnitTest --no-daemon` 能通过。
  - `gsResinStateOf` 的测试至少覆盖这些边界：0/200、159/200、160/200、199/200、200/200、250/200。
  - 另外测试 GsThemeConfig 到 `ColorSchemeMode` 的映射。
- 下面三条 `grep` 都应该没有输出：
  - `grep -rn "androidx.compose.material" core feature app`
  - `grep -rn "miuix.kmp.blur" --include=*.kt . | grep -v core/designsystem/.*/effect/GsBlur.kt`
  - `grep -rnE "Color\(0x" feature core/ui`
- 在 API 31 模拟器上能正常启动，导航栏为半透明，不崩溃。
- 在 API 33+ 上导航栏是实时模糊；打开「降低视觉特效」后，马上切换成半透明。
- 在 Catalog 里切换「浅色 / 深色 / Monet / 元素强调色」时：外壳颜色要变，元素色和稀有度色不变，状态栏图标正确反色。