# MyGenshin Engineering & Agent Guidelines

## 1. Project Overview
- **Target**: Android native Genshin Impact Assistant (CN / Miyoushe), pure client architecture (no self-hosted backend).
- **Platform**: `minSdk = 31`, `targetSdk = 36`, `compileSdk = 37.2` (required by `COUI-Kit 17.0.2` & Compose 1.13+).
- **Toolchain**: Gradle `9.7.1`, AGP `9.5.3` (built-in Kotlin — do **NOT** apply `org.jetbrains.kotlin.android`), Kotlin `2.5.0`, Jetpack Compose BOM `2026.12.00`, COUI-Kit `17.0.2` (`io.github.itoseo:coui` + `coui-icons`).
- **Navigation**: 5-Tab floating glass bottom navigation (`今日`, `角色`, `图鉴`, `助手`, `我的`).

## 2. Build & Verification Commands
Always pass `ANDROID_HOME` (worktrees do not contain gitignored `local.properties`):
```bash
ANDROID_HOME=/home/tighnari/Android/Sdk ./gradlew :app:assembleRelease --no-daemon
ANDROID_HOME=/home/tighnari/Android/Sdk ./gradlew testDebugUnitTest --no-daemon
```

## 3. Architecture & Module Rules
- `:core:model`: Pure Kotlin domain models & enums. No Android or Compose dependencies.
- `:core:designsystem`: Wraps `CouiTheme` into `GsTheme`, provides `GsTheme.colorScheme`, `GsTheme.textStyles`, `GsTheme.colors` (light/dark element & rarity tokens), `GsShapes` (`CouiShape`), `GsSpacing`, `GsIcons` (`CouiIcons` + vector glyphs), and API-guarded `GsBlur` (`CouiBackdrop` / `ProvideGsWindowBackdrop` / `gsFrostedSurface`).
- `:core:ui`: Shared reusable UI building blocks (`GsPage`, `GsCard`, `GsText`, `GsButton`, `GsTextButton`, `GsTextField`, `GsSwitch`, `GsSlider`, `GsBottomSheet`, `GsDialog`, `GsArrowPreference`, `GsSwitchPreference`, `GsDropdownPreference`, `GsAvatar`, `GsElementChip`, `GsResinRing`, `GsTeamCard`, etc.) built strictly on COUI-Kit + `:core:designsystem`.
- `:feature:*` (`today`, `box`, `wiki`, `assistant`, `profile`) & `:core:genui`:
  - Strictly UDF: `Screen(state, onAction)` (pure UI, `@Preview`-ready, no `ViewModel`) + `Route` (`collectAsStateWithLifecycle`) + `ViewModel` (`StateFlow<UiState>`).
  - **MUST NOT** import `androidx.compose.material3.*`, `androidx.compose.material.*`, or `top.yukonga.miuix.*`.
  - **MUST NOT** hardcode raw `Color(0x...)` in feature screens / `:core:ui` / `:core:genui`; always use `GsTheme.colorScheme` or `GsTheme.colors`.

## 4. COUI-Kit 17.0.2 Contract (ZERO HALLUCINATION RULE)
**Follow `.agents/skills/coui-kit/SKILL.md` and `.agents/skills/coui-kit/references/*.md`.**
Key guardrails:
- **API Gating (`minSdk = 31`)**:
  - **API 34+**: `NavigationBar`, `TopAppBarButton`, `FloatingToolbar`, `Fab`, `ChipTabRow`, `MessageInputBar`, `couiGlassPanel`, `couiShadow`, `CouiFloatingRenderer`, `Button(backdrop != null)`. Always check `Build.VERSION.SDK_INT >= 34` and handle renderer creation failure gracefully.
  - **API 33+**: `TopAppBarSurface` progressive blur, `ProgressBar`, `Dialog` / `BottomSheet` blurred glass material.
- **Backdrop Separation**:
  - Body source (`CouiBackdrop`): auto-provided by COUI `Scaffold` or attached via `.gsBackdropSource(...)` on opaque sibling containers. **Never self-sample.**
  - Window source (`ProvideGsWindowBackdrop` / `ProvideCouiMenuBackdrop`): mounted once at app root (`AppNavHost`) so `Menu`, `Dialog`, and `BottomSheet` blur the live window behind them.
- **Always-Composed Overlays**: Never wrap `GsBottomSheet`, `GsDialog`, COUI `BottomSheet`, or COUI `Dialog` in `if (visible)` — keep them composed so spring enter/exit animations work properly. Pass `scrollableContent = false` to `GsBottomSheet` when its body contains a `LazyColumn`.
- **Icons**: `com.itos.coui.icon.Icon` takes `modifier` as its **first** parameter; always use named arguments (`imageVector = ...`, `contentDescription = ...`, `tint = ...`).
