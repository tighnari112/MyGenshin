# Miuix `0.9.5-rc06` Verified API Cheat Sheet

Extracted directly from the `0.9.5-rc06` Maven Central sources JARs. Do **not** invent or guess any Miuix component names or parameters outside this reference.

---

## 1. Theme (`top.yukonga.miuix.kmp.theme`)

```kotlin
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

// ColorSchemeMode values: System, Light, Dark, MonetSystem, MonetLight, MonetDark
val controller = remember(mode, keyColor) {
    ThemeController(
        colorSchemeMode = mode,
        keyColor = keyColor, // Color? = null
    )
}
MiuixTheme(controller = controller) { /* content */ }

// Accessors:
MiuixTheme.colorScheme // primary, onPrimary, primaryContainer, onPrimaryContainer,
                       // secondary, secondaryContainer, tertiaryContainer, onTertiaryContainer,
                       // background, onBackground, onBackgroundVariant,
                       // surface, onSurface, surfaceVariant, onSurfaceSecondary,
                       // onSurfaceVariantSummary, onSurfaceVariantActions,
                       // surfaceContainer, onSurfaceContainer, onSurfaceContainerVariant,
                       // surfaceContainerHigh, onSurfaceContainerHigh,
                       // surfaceContainerHighest, onSurfaceContainerHighest,
                       // outline, dividerLine, error, onError, errorContainer, onErrorContainer
MiuixTheme.textStyles  // title1, title2, title3, title4, headline1, headline2,
                       // subtitle, main, body1, body2, paragraph, button, footnote1, footnote2
```

---

## 2. Layout & Navigation (`top.yukonga.miuix.kmp.basic`)

### `Scaffold`
```kotlin
import top.yukonga.miuix.kmp.basic.Scaffold

Scaffold(
    modifier = Modifier,
    topBar = { /* TopAppBar */ },
    bottomBar = { /* NavigationBar or FloatingNavigationBar */ },
    floatingActionButton = {},
    snackbarHost = {},
    containerColor = MiuixTheme.colorScheme.surface,
) { innerPadding ->
    // Apply innerPadding to content
}
```

### `TopAppBar` & `SmallTopAppBar` & `MiuixScrollBehavior`
```kotlin
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState

val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

TopAppBar(
    title = "今日",
    largeTitle = "今日",
    subtitle = "",
    expandable = true,
    color = MiuixTheme.colorScheme.surface,
    navigationIcon = {},
    actions = { /* RowScope */ },
    scrollBehavior = scrollBehavior,
)
// Connect scrollable list with:
// Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)

SmallTopAppBar(
    title = "详情",
    navigationIcon = {},
    actions = {},
    scrollBehavior = scrollBehavior,
)
```

### `NavigationBar` / `FloatingNavigationBar`
```kotlin
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem

// Standard docked bar:
NavigationBar(
    modifier = Modifier,
    color = MiuixTheme.colorScheme.surface,
    showDivider = true,
    mode = NavigationBarDisplayMode.IconAndText,
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = imageVector, // ImageVector!
        label = label,
    )
}

// Floating pill bar:
FloatingNavigationBar(
    modifier = Modifier,
    color = MiuixTheme.colorScheme.surfaceContainer,
) {
    FloatingNavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = imageVector, // ImageVector!
        label = label,
    )
}
```

---

## 3. Core Components (`top.yukonga.miuix.kmp.basic`)

- **`Card`**:
  ```kotlin
  import top.yukonga.miuix.kmp.basic.Card
  import top.yukonga.miuix.kmp.basic.CardDefaults
  import top.yukonga.miuix.kmp.utils.PressFeedbackType

  Card(
      modifier = Modifier,
      cornerRadius = CardDefaults.CornerRadius, // Dp
      insideMargin = CardDefaults.InsideMargin, // PaddingValues
      colors = CardDefaults.defaultColors(),
      pressFeedbackType = PressFeedbackType.None, // None, Sink, Tilt (only on clickable overload)
      onClick = null, // optional
  ) { /* ColumnScope */ }
  ```
- **`Surface`**:
  ```kotlin
  Surface(
      modifier = Modifier,
      shape = SurfaceDefaults.Shape,
      color = MiuixTheme.colorScheme.surface,
      contentColor = MiuixTheme.colorScheme.onSurface,
      border = null,
      shadowElevation = SurfaceDefaults.ShadowElevation,
  ) { }
  ```
- **`Text`**:
  ```kotlin
  Text(
      text = "Hello",
      modifier = Modifier,
      color = Color.Unspecified,
      fontWeight = null,
      maxLines = Int.MAX_VALUE,
      overflow = TextOverflow.Clip,
      style = MiuixTheme.textStyles.main,
  )
  ```
- **`SmallTitle`**:
  ```kotlin
  SmallTitle(
      text = "分组标题",
      modifier = Modifier,
      textColor = MiuixTheme.colorScheme.onBackgroundVariant,
  )
  ```
- **`BasicComponent`**:
  ```kotlin
  BasicComponent(
      title = "标题",
      summary = "副标题",
      startAction = { /* composable */ },
      endActions = { /* RowScope */ },
      bottomAction = { /* composable */ },
      onClick = { },
      enabled = true,
  )
  ```
- **`Button` / `TextButton` / `IconButton`**:
  ```kotlin
  Button(onClick = {}, enabled = true) { /* RowScope */ }
  TextButton(text = "确认", onClick = {}, colors = ButtonDefaults.textButtonColorsPrimary())
  IconButton(onClick = {}) { /* Icon */ }
  ```
- **`TabRow` / `TabRowWithContour`**:
  ```kotlin
  TabRow(
      tabs = listOf("角色", "武器", "圣遗物", "材料"),
      selectedTabIndex = index,
      onTabSelected = { index = it },
  )
  ```
- **`SearchBar` & `InputField`**:
  ```kotlin
  SearchBar(
      inputField = {
          InputField(
              query = query,
              onQueryChange = onQueryChange,
              onSearch = onSearch,
              expanded = expanded,
              onExpandedChange = onExpandedChange,
              label = "搜索角色、武器、别名",
          )
      },
      expanded = expanded,
      onExpandedChange = onExpandedChange,
  ) { /* search results */ }
  ```
- **`TextField`**:
  ```kotlin
  import top.yukonga.miuix.kmp.basic.TextField
  import top.yukonga.miuix.kmp.basic.TextFieldDefaults

  TextField(
      value = text,
      onValueChange = { text = it },
      modifier = Modifier.fillMaxWidth(),
      label = "请输入内容",
      useLabelAsPlaceholder = true,
      singleLine = false,
      minLines = 1,
      maxLines = 6,
      visualTransformation = VisualTransformation.None, // or PasswordVisualTransformation()
  )
  ```
- **`LinearProgressIndicator` / `CircularProgressIndicator` / `InfiniteProgressIndicator`**:
  ```kotlin
  LinearProgressIndicator(progress = 0.75f, modifier = Modifier.fillMaxWidth())
  CircularProgressIndicator(progress = 0.75f, size = 48.dp, strokeWidth = 4.dp)
  ```
- **`HorizontalDivider` / `VerticalDivider` / `Switch` / `Slider` / `Badge` / `BadgedBox`**.

---

## 4. Preferences (`top.yukonga.miuix.kmp.preference`)

```kotlin
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference

ArrowPreference(title = "账号管理", summary = "未登录", onClick = {})
SwitchPreference(checked = enabled, onCheckedChange = {}, title = "降低视觉特效", summary = "关闭实时模糊")
OverlayDropdownPreference(
    items = listOf("跟随系统", "浅色", "深色"),
    selectedIndex = index,
    title = "主题模式",
    onSelectedIndexChange = { index = it },
)
```

---

## 5. Overlays (`top.yukonga.miuix.kmp.overlay`)

> Requires being inside a Miuix `Scaffold` (which hosts `MiuixPopupHost`).

```kotlin
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.overlay.OverlayListPopup

OverlayBottomSheet(
    show = showSheet,
    title = "筛选",
    onDismissRequest = { showSheet = false },
) { /* content */ }

OverlayDialog(
    show = showDialog,
    title = "提示",
    summary = "确认执行此操作？",
    onDismissRequest = { showDialog = false },
) { /* buttons */ }
```

---

## 6. Squircle (`top.yukonga.miuix.kmp.squircle`)

> Note: `squircleClip`, `squircleBackground`, `squircleBorder`, `squircleSurface` are all **`@Composable` Modifier extensions** — only call them inside `@Composable` functions.

```kotlin
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface

Modifier.squircleClip(cornerRadius = 14.dp)
Modifier.squircleBackground(color = bgColor, cornerRadius = 14.dp)
Modifier.squircleBorder(width = 1.dp, color = borderColor, cornerRadius = 14.dp)
```

---

## 7. Overscroll (`top.yukonga.miuix.kmp.utils`)

```kotlin
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.overScrollHorizontal

Modifier.overScrollVertical()
```

---

## 8. Blur (`top.yukonga.miuix.kmp.blur`) — **API 33+ ONLY**

> **NEVER call directly in `:feature:*` modules.** Only use via `:core:designsystem` guarded wrapper (`Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU`).

```kotlin
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlendColorEntry

val backdrop: LayerBackdrop = rememberLayerBackdrop() // LayerBackdrop implements Backdrop
// Source content: Modifier.layerBackdrop(backdrop)
// Floating overlay: Modifier.textureBlur(backdrop = backdrop, shape = shape, colors = BlurColors())
```

---

## 9. Symbol Icons (`top.yukonga.miuix.kmp.icon.symbol.*` & `top.yukonga.miuix.kmp.symbol.*`)

```kotlin
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.DailySelection
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector

// As Painter (recommended for Icon):
Icon(
    painter = rememberSymbolPainter(MiuixIcons.Symbol.Ai, weight = SymbolWeights.Regular),
    contentDescription = "助手",
)

// As ImageVector (required by NavigationBarItem / FloatingNavigationBarItem):
val iconVector = remember { MiuixIcons.Symbol.Ai.toImageVector(weight = SymbolWeights.Medium) }
```

Verified existing symbols: `DailySelection`, `GridView`, `Book`, `Ai`, `Profile`, `Settings`, `Search`, `Filter`, `Sort1`, `Refresh`, `Back`, `ChevronForward`, `ChevronBackward`, `Add`, `Close1`, `Starred`, `Unstar`, `Info`, `Timer`, `Alarm`, `Bookmark`, `Compass`, `HomeScreen`, `Portrait`, `Messages`, `SystemPersonalization`.
